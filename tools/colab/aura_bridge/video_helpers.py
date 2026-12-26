"""Pure FFmpeg command/filter and video geometry helpers."""
import math

def build_speed_ramp_filter(start_ms, end_ms, duration_ms, speed_start, speed_end, segment_count=8, has_audio=True):
    """Build a bounded piecewise-linear speed ramp, preserving surrounding media."""
    if not (0 <= start_ms < end_ms <= duration_ms) or duration_ms <= 0:
        raise ValueError('Speed ramp range must fit inside the source duration')
    if not (math.isfinite(speed_start) and math.isfinite(speed_end)):
        raise ValueError('Speed values must be finite')
    if not (0.5 <= speed_start <= 2.0 and 0.5 <= speed_end <= 2.0):
        raise ValueError('Speed values must be between 0.5x and 2.0x')
    if not isinstance(segment_count, int) or not (2 <= segment_count <= 32):
        raise ValueError('Speed ramp must use between 2 and 32 segments')

    def seconds(value):
        return ('%.6f' % value).rstrip('0').rstrip('.')

    pieces = []
    if start_ms > 0:
        pieces.append((0.0, start_ms / 1000.0, 1.0))
    ramp_start = start_ms / 1000.0
    ramp_end = end_ms / 1000.0
    ramp_duration = ramp_end - ramp_start
    for index in range(segment_count):
        begin = ramp_start + ramp_duration * index / segment_count
        finish = ramp_start + ramp_duration * (index + 1) / segment_count
        midpoint = (index + 0.5) / segment_count
        speed = speed_start + (speed_end - speed_start) * midpoint
        pieces.append((begin, finish, speed))
    if end_ms < duration_ms:
        pieces.append((end_ms / 1000.0, duration_ms / 1000.0, 1.0))

    count = len(pieces)
    video_inputs = ''.join('[vin%d]' % index for index in range(count))
    filters = ['[0:v]split=%d%s' % (count, video_inputs)]
    audio_inputs = ''.join('[ain%d]' % index for index in range(count))
    if has_audio:
        filters.append('[0:a]asplit=%d%s' % (count, audio_inputs))
    video_labels = []
    audio_labels = []
    for index, (begin, finish, speed) in enumerate(pieces):
        speed_text = seconds(speed)
        filters.append(
            '[vin%d]trim=start=%s:end=%s,setpts=(PTS-STARTPTS)/%s[v%d]' %
            (index, seconds(begin), seconds(finish), speed_text, index)
        )
        video_labels.append('[v%d]' % index)
        if has_audio:
            filters.append(
                '[ain%d]atrim=start=%s:end=%s,asetpts=PTS-STARTPTS,atempo=%s[a%d]' %
                (index, seconds(begin), seconds(finish), speed_text, index)
            )
            audio_labels.append('[a%d]' % index)
    if has_audio:
        filters.append('%sconcat=n=%d:v=1:a=1[outv][outa]' % (''.join(
            value for pair in zip(video_labels, audio_labels) for value in pair
        ), count))
        return ';'.join(filters), '[outv]', '[outa]'
    filters.append('%sconcat=n=%d:v=1:a=0[outv]' % (''.join(video_labels), count))
    return ';'.join(filters), '[outv]', None


def build_audio_replace_command(video_path, audio_path, output_path):
    """Replace the full source soundtrack, looping the chosen track only as needed."""
    return [
        'ffmpeg', '-hide_banner', '-y', '-i', video_path,
        '-stream_loop', '-1', '-i', audio_path,
        '-map', '0:v:0', '-map', '1:a:0',
        '-c:v', 'copy', '-c:a', 'aac', '-b:a', '192k',
        '-shortest', '-movflags', '+faststart', output_path,
    ]


def display_dimensions_for_ffmpeg(stream):
    """Return FFmpeg's auto-rotated display width/height for a probed video stream."""
    try:
        width = int(stream['width'])
        height = int(stream['height'])
    except (KeyError, TypeError, ValueError):
        raise ValueError('Video frame dimensions could not be read')
    if width <= 0 or height <= 0:
        raise ValueError('Video frame dimensions must be positive')
    rotation = 0.0
    has_display_matrix_rotation = False
    for side_data in stream.get('side_data_list', []):
        if 'rotation' in side_data:
            try:
                rotation = float(side_data['rotation'])
            except (TypeError, ValueError):
                raise ValueError('Video display-matrix rotation is invalid')
            if not math.isfinite(rotation):
                raise ValueError('Video display-matrix rotation is invalid')
            has_display_matrix_rotation = True
            break
    # Some FFmpeg builds expose the legacy rotate tag instead of side_data_list.
    if not has_display_matrix_rotation:
        legacy_rotation = stream.get('tags', {}).get('rotate')
        if legacy_rotation is not None:
            try:
                rotation = float(legacy_rotation)
            except (TypeError, ValueError):
                raise ValueError('Video rotation tag is invalid')
            if not math.isfinite(rotation):
                raise ValueError('Video rotation tag is invalid')
    if abs(int(round(rotation))) % 180 == 90:
        return height, width
    return width, height



def build_pip_overlay_command(
    video_path, overlay_path, output_path, start_ms, end_ms, duration_ms,
    position, size_fraction, base_width, base_height, overlay_width, overlay_height,
):
    """Compose a bounded secondary video in a selected corner and time range."""
    valid_positions = {
        'top_left': (24, 24),
        'top_right': (base_width - 24, 24),
        'bottom_left': (24, base_height - 24),
        'bottom_right': (base_width - 24, base_height - 24),
    }
    if duration_ms <= 0 or not (0 <= start_ms < end_ms <= duration_ms):
        raise ValueError('Picture-in-picture range must fit inside the base video')
    if position not in valid_positions:
        raise ValueError('Choose one of the four supported picture-in-picture corners')
    if not math.isfinite(size_fraction) or not (0.15 <= size_fraction <= 0.45):
        raise ValueError('Picture-in-picture size must be between 15% and 45%')
    if min(base_width, base_height, overlay_width, overlay_height) <= 0:
        raise ValueError('Picture-in-picture video dimensions could not be read')
    max_width = max(2, int(base_width * size_fraction) // 2 * 2)
    max_height = max(2, int(base_height * size_fraction) // 2 * 2)
    scale = min(max_width / overlay_width, max_height / overlay_height)
    width = max(2, int(overlay_width * scale) // 2 * 2)
    height = max(2, int(overlay_height * scale) // 2 * 2)
    if width + 48 > base_width or height + 48 > base_height:
        raise ValueError('Base video is too small for a picture-in-picture overlay')
    if position == 'top_left':
        x, y = 24, 24
    elif position == 'top_right':
        x, y = base_width - width - 24, 24
    elif position == 'bottom_left':
        x, y = 24, base_height - height - 24
    else:
        x, y = base_width - width - 24, base_height - height - 24

    def seconds(value):
        return ('%.3f' % (value / 1000.0)).rstrip('0').rstrip('.')

    graph = (
        '[1:v]scale=%d:%d:flags=lanczos,setsar=1[pip];'
        "[0:v][pip]overlay=%d:%d:eof_action=repeat:shortest=1:enable='between(t,%s,%s)'[vout]"
    ) % (width, height, x, y, seconds(start_ms), seconds(end_ms))
    return [
        'ffmpeg', '-hide_banner', '-y', '-i', video_path,
        '-stream_loop', '-1', '-i', overlay_path,
        '-filter_complex', graph, '-map', '[vout]', '-map', '0:a?',
        '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '20',
        '-c:a', 'copy', '-shortest', '-movflags', '+faststart', output_path,
    ]


@app.post('/v1/video/edit')
