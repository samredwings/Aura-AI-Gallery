"""FastAPI routes for Aura AI Gallery's user-owned Colab runtime."""
import io, json, os, secrets, subprocess, threading, time, hmac, tempfile, shutil, math, sys
import cv2, numpy as np
from typing import Optional
from fastapi import FastAPI, File, Form, Header, HTTPException, UploadFile
from fastapi.responses import JSONResponse, StreamingResponse, FileResponse
from PIL import Image, ImageDraw, ImageFont
import torch, uvicorn
from diffusers import AutoPipelineForInpainting
from starlette.background import BackgroundTask
from .media import build_tracked_text_masks, prepare_inpaint_region, restore_inpaint_region
from .video_helpers import (
    build_speed_ramp_filter, build_audio_replace_command,
    display_dimensions_for_ffmpeg, build_pip_overlay_command,
)

MODEL_ID = 'diffusers/stable-diffusion-xl-1.0-inpainting-0.1'
BRIDGE_TOKEN = secrets.token_urlsafe(32)
app = FastAPI(title='Aura Colab GPU Bridge', docs_url=None, redoc_url=None)
pipe = None
pipe_lock = threading.Lock()
model_state = {'status': 'not_started', 'error': None}

def require_token(authorization: Optional[str]):
    supplied = (authorization or '').removeprefix('Bearer ').strip()
    if not hmac.compare_digest(supplied, BRIDGE_TOKEN):
        raise HTTPException(status_code=401, detail='Invalid Aura bridge token')

# Authenticate before Starlette/FastAPI parses or spools multipart UploadFile bodies.
# Require Content-Length so chunked uploads cannot bypass the request-size cap.
MAX_IMAGE_REQUEST_BYTES = 32 * 1024 * 1024
MAX_VIDEO_REQUEST_BYTES = 192 * 1024 * 1024
UPLOAD_REQUEST_LIMITS = {
    '/v1/edit': MAX_IMAGE_REQUEST_BYTES,
    '/v1/video/edit': MAX_VIDEO_REQUEST_BYTES,
}

@app.middleware('http')
async def authenticate_and_limit_uploads(request, call_next):
    request_limit = UPLOAD_REQUEST_LIMITS.get(request.url.path) if request.method == 'POST' else None
    if request_limit is not None:
        try:
            require_token(request.headers.get('authorization'))
        except HTTPException as error:
            return JSONResponse({'detail': error.detail}, status_code=error.status_code)
        content_length = request.headers.get('content-length')
        if content_length is None:
            return JSONResponse({'detail': 'Content-Length is required for authenticated media uploads'}, status_code=411)
        try:
            request_bytes = int(content_length)
        except ValueError:
            return JSONResponse({'detail': 'Invalid Content-Length'}, status_code=400)
        if request_bytes < 0:
            return JSONResponse({'detail': 'Invalid Content-Length'}, status_code=400)
        if request_bytes > request_limit:
            return JSONResponse({'detail': 'Upload request exceeds the configured request-size limit'}, status_code=413)
    return await call_next(request)

def load_pipeline():
    global pipe
    if pipe is None:
        with pipe_lock:
            if pipe is None:
                pipe = AutoPipelineForInpainting.from_pretrained(
                    MODEL_ID, torch_dtype=torch.float16, variant='fp16', use_safetensors=True
                )
                pipe.enable_vae_slicing()
                pipe.enable_vae_tiling()
                pipe.enable_attention_slicing()
                pipe.enable_model_cpu_offload()
    return pipe

@app.get('/health')
def health(authorization: Optional[str] = Header(default=None)):
    require_token(authorization)
    return {'status':'ok', 'model':MODEL_ID, 'model_loaded':pipe is not None, 'model_status':model_state['status'], 'model_error':model_state['error'], 'gpu':torch.cuda.get_device_name(0)}

@app.post('/v1/edit')
def edit(
    authorization: Optional[str] = Header(default=None),
    image: UploadFile = File(...),
    mask: UploadFile = File(...),
    prompt: str = Form(...),
    negative_prompt: str = Form(default=''),
    steps: int = Form(default=24),
    guidance_scale: float = Form(default=7.0),
    strength: float = Form(default=0.98),
    seed: int = Form(default=-1),
):
    require_token(authorization)
    if not prompt.strip() or len(prompt) > 2000:
        raise HTTPException(400, 'Prompt must contain 1–2000 characters')
    if steps < 10 or steps > 35 or not (1.0 <= guidance_scale <= 15.0) or not (0.1 <= strength <= 1.0):
        raise HTTPException(400, 'Editing settings are outside the supported range')
    image_bytes = image.file.read(15 * 1024 * 1024 + 1)
    mask_bytes = mask.file.read(15 * 1024 * 1024 + 1)
    if len(image_bytes) > 15 * 1024 * 1024 or len(mask_bytes) > 15 * 1024 * 1024:
        raise HTTPException(413, 'Image and mask must each be 15 MB or smaller')
    try:
        # Read dimensions from image headers before pixel decompression so oversized inputs are
        # rejected without allocating their full decoded bitmap.
        with Image.open(io.BytesIO(image_bytes)) as image_source, Image.open(io.BytesIO(mask_bytes)) as mask_source:
            image_size = image_source.size
            mask_size = mask_source.size
            for width, height in (image_size, mask_size):
                if (width > 4096 or height > 4096 or width * height > 16_777_216):
                    raise HTTPException(413, 'Image or mask dimensions exceed Aura limits')
            if image_size != mask_size:
                raise HTTPException(400, 'Image and mask dimensions must match')
            init_image = image_source.convert('RGB')
            mask_image = mask_source.convert('L')
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(400, 'Could not read the image or mask')
    try:
        model_image, model_mask, crop_bounds = prepare_inpaint_region(init_image, mask_image)
    except ValueError as error:
        raise HTTPException(400, str(error))
    generator = torch.Generator(device='cuda').manual_seed(seed if seed >= 0 else secrets.randbelow(2**31))
    try:
        active_pipe = load_pipeline()
        with pipe_lock, torch.inference_mode():
            generated_crop = active_pipe(
                prompt=prompt.strip(), negative_prompt=negative_prompt[:1000],
                image=model_image, mask_image=model_mask, num_inference_steps=steps,
                guidance_scale=guidance_scale, strength=strength, generator=generator,
            ).images[0]
        result = restore_inpaint_region(init_image, mask_image, generated_crop, crop_bounds)
        output = io.BytesIO()
        # Keep the reviewed source pixels lossless; never JPEG-reencode untouched regions.
        result.save(output, format='PNG', optimize=True)
        if output.tell() > 40 * 1024 * 1024:
            raise HTTPException(413, 'Lossless result exceeds the 40 MiB response limit; use a smaller source image')
        output.seek(0)
        return StreamingResponse(output, media_type='image/png', headers={'Cache-Control':'no-store'})
    except torch.cuda.OutOfMemoryError:
        torch.cuda.empty_cache()
        raise HTTPException(503, 'GPU ran out of memory. Restart the Colab runtime or use a smaller image.')


# Optional BSD-3-Clause Real-ESRGAN x2 model. If it cannot load, upscale is reported as unavailable.
VIDEO_UPSCALER = None
VIDEO_UPSCALER_ERROR = None
try:
    # BasicSR 1.4.2 expects a torchvision module path removed in newer releases.
    import torchvision.transforms.functional as _tv_functional
    sys.modules.setdefault('torchvision.transforms.functional_tensor', _tv_functional)
    from realesrgan import RealESRGANer
    from basicsr.archs.rrdbnet_arch import RRDBNet
    UPSCALE_MODEL_PATH = '/content/RealESRGAN_x2plus.pth'
    if not os.path.isfile(UPSCALE_MODEL_PATH):
        subprocess.run([
            'wget', '-q', '-O', UPSCALE_MODEL_PATH,
            'https://github.com/xinntao/Real-ESRGAN/releases/download/v0.2.1/RealESRGAN_x2plus.pth'
        ], check=True, timeout=180)
    upscale_arch = RRDBNet(num_in_ch=3, num_out_ch=3, num_feat=64, num_block=23, num_grow_ch=32, scale=2)
    VIDEO_UPSCALER = RealESRGANer(
        scale=2, model_path=UPSCALE_MODEL_PATH, model=upscale_arch,
        tile=256, tile_pad=12, pre_pad=0, half=True
    )
except Exception as upscale_error:
    VIDEO_UPSCALER_ERROR = 'Optional Real-ESRGAN initialization failed.'
def edit_video(
    authorization: Optional[str] = Header(default=None),
    video: UploadFile = File(...),
    operation: str = Form(...),
    start_ms: int = Form(default=0),
    end_ms: int = Form(default=0),
    anchor_ms: int = Form(default=0),
    replacement_text: str = Form(default=''),
    mask: Optional[UploadFile] = File(default=None),
    speed_start: float = Form(default=0.75),
    speed_end: float = Form(default=1.75),
    audio_track: Optional[UploadFile] = File(default=None),
    overlay_clip: Optional[UploadFile] = File(default=None),
    overlay_position: str = Form(default='bottom_right'),
    overlay_size: float = Form(default=0.3),
):
    """Process a selected video range. Uploads and temporary files are removed after response."""
    require_token(authorization)
    allowed = {'text_remove', 'text_replace', 'light_fix', 'restore', 'enhance', 'upscale', 'speed_ramp', 'audio_replace', 'pip_overlay'}
    if operation not in allowed:
        raise HTTPException(400, 'Unsupported video operation')
    if start_ms < 0 or end_ms <= start_ms or anchor_ms < 0 or len(replacement_text) > 160:
        raise HTTPException(400, 'Invalid range, tracking anchor or replacement text')
    if operation in {'text_remove', 'text_replace'} and not (start_ms <= anchor_ms < end_ms):
        raise HTTPException(400, 'Choose the tracking frame inside the selected edit range')
    if operation == 'text_replace' and not replacement_text.strip():
        raise HTTPException(400, 'Replacement text is required')
    if operation == 'speed_ramp' and (not math.isfinite(speed_start) or not math.isfinite(speed_end) or not (0.5 <= speed_start <= 2.0) or not (0.5 <= speed_end <= 2.0)):
        raise HTTPException(400, 'Speed ramp start and end must be between 0.5x and 2.0x')
    if operation == 'audio_replace' and audio_track is None:
        raise HTTPException(400, 'Choose an audio track to replace the source soundtrack')
    if operation == 'pip_overlay' and overlay_clip is None:
        raise HTTPException(400, 'Choose a video clip for the picture-in-picture overlay')
    if operation == 'pip_overlay' and (
        not math.isfinite(overlay_size) or not (0.15 <= overlay_size <= 0.45)
        or overlay_position not in {'top_left', 'top_right', 'bottom_left', 'bottom_right'}
    ):
        raise HTTPException(400, 'Choose a supported picture-in-picture corner and a size from 15% to 45%')
    if operation in {'text_remove', 'text_replace'} and mask is None:
        raise HTTPException(400, 'A reviewed text-body mask is required')
    video_bytes = video.file.read(120 * 1024 * 1024 + 1)
    if not video_bytes or len(video_bytes) > 120 * 1024 * 1024:
        raise HTTPException(413, 'Video must be between 1 byte and 120 MiB')
    audio_bytes = None
    if operation == 'audio_replace':
        audio_bytes = audio_track.file.read(30 * 1024 * 1024 + 1)
        if not audio_bytes or len(audio_bytes) > 30 * 1024 * 1024:
            raise HTTPException(413, 'Replacement audio must be between 1 byte and 30 MiB')
    overlay_bytes = None
    if operation == 'pip_overlay':
        overlay_bytes = overlay_clip.file.read(60 * 1024 * 1024 + 1)
        if not overlay_bytes or len(overlay_bytes) > 60 * 1024 * 1024:
            raise HTTPException(413, 'Picture-in-picture source must be between 1 byte and 60 MiB')
    mask_bytes = None
    mask_dimensions = None
    if mask is not None:
        mask_bytes = mask.file.read(15 * 1024 * 1024 + 1)
        if not mask_bytes or len(mask_bytes) > 15 * 1024 * 1024:
            raise HTTPException(413, 'Text mask must be between 1 byte and 15 MiB')
        try:
            # Inspect PNG metadata before decompression to bound decoded memory use.
            with Image.open(io.BytesIO(mask_bytes)) as mask_source:
                if mask_source.format != 'PNG':
                    raise HTTPException(400, 'Text mask must be a PNG image')
                mask_dimensions = mask_source.size
                mask_width, mask_height = mask_dimensions
                if (mask_width <= 0 or mask_height <= 0 or mask_width > 2560
                        or mask_height > 2560 or mask_width * mask_height > 4_194_304):
                    raise HTTPException(413, 'Text mask dimensions exceed the 2560 px / 4.2 MP limit')
        except HTTPException:
            raise
        except Exception:
            raise HTTPException(400, 'Text mask is not a readable PNG image')

    work_dir = tempfile.mkdtemp(prefix='aura-video-')
    input_path = os.path.join(work_dir, 'input.mp4')
    silent_path = os.path.join(work_dir, 'processed-silent.mp4')
    mask_dir = os.path.join(work_dir, 'tracked-masks')
    output_path = os.path.join(work_dir, 'processed.mp4')
    audio_path = os.path.join(work_dir, 'replacement-audio')
    overlay_path = os.path.join(work_dir, 'pip-overlay')
    capture = None
    writer = None
    mask_image = None

    try:
        os.makedirs(mask_dir, exist_ok=True)

        with open(input_path, 'wb') as sink:
            sink.write(video_bytes)
        del video_bytes
        if audio_bytes is not None:
            with open(audio_path, 'wb') as sink:
                sink.write(audio_bytes)
            del audio_bytes
        if overlay_bytes is not None:
            with open(overlay_path, 'wb') as sink:
                sink.write(overlay_bytes)
            del overlay_bytes
        capture = cv2.VideoCapture(input_path)
        if not capture.isOpened():
            raise HTTPException(400, 'Could not decode the video. Use MP4/H.264 if possible.')
        fps = float(capture.get(cv2.CAP_PROP_FPS) or 0)
        frame_count = int(capture.get(cv2.CAP_PROP_FRAME_COUNT) or 0)
        width = int(capture.get(cv2.CAP_PROP_FRAME_WIDTH) or 0)
        height = int(capture.get(cv2.CAP_PROP_FRAME_HEIGHT) or 0)
        if fps <= 0 or frame_count <= 0 or width <= 0 or height <= 0:
            capture.release()
            raise HTTPException(400, 'Video duration or dimensions could not be read')
        if width > 2560 or height > 2560 or width * height > 4_194_304:
            capture.release()
            raise HTTPException(413, 'Video must be at most 2560 px per edge and 4.2 MP per frame')
        if mask_dimensions is not None and mask_dimensions != (width, height):
            capture.release()
            raise HTTPException(400, 'Text mask dimensions must exactly match the source video frame dimensions')
        mask_image = None
        if mask_bytes is not None:
            try:
                with Image.open(io.BytesIO(mask_bytes)) as mask_source:
                    mask_image = mask_source.convert('L')
            except Exception:
                capture.release()
                raise HTTPException(400, 'Text mask could not be decoded')
            finally:
                del mask_bytes
        duration_ms = int(frame_count * 1000.0 / fps)
        if duration_ms > 10 * 60 * 1000 or end_ms > duration_ms:
            capture.release()
            raise HTTPException(413, 'Video edits are limited to 10 minutes')
        if operation == 'pip_overlay':
            capture.release()
            base_probe = subprocess.run(
                ['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height:stream_side_data=rotation:stream_tags=rotate', '-of', 'json', input_path],
                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30,
            )
            overlay_probe = subprocess.run(
                ['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height:stream_side_data=rotation:stream_tags=rotate', '-of', 'json', overlay_path],
                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30,
            )
            if base_probe.returncode != 0 or overlay_probe.returncode != 0:
                raise HTTPException(400, 'The base or picture-in-picture video could not be decoded')
            try:
                base_streams = json.loads(base_probe.stdout.decode('utf-8')).get('streams', [])
                overlay_streams = json.loads(overlay_probe.stdout.decode('utf-8')).get('streams', [])
                if not base_streams or not overlay_streams:
                    raise ValueError('Missing video stream')
                pip_base_width, pip_base_height = display_dimensions_for_ffmpeg(base_streams[0])
                overlay_width, overlay_height = display_dimensions_for_ffmpeg(overlay_streams[0])
            except Exception:
                raise HTTPException(400, 'The base or picture-in-picture video has invalid frame geometry')
            try:
                pip_command = build_pip_overlay_command(
                    input_path, overlay_path, output_path, start_ms, end_ms, duration_ms,
                    overlay_position, overlay_size, pip_base_width, pip_base_height, overlay_width, overlay_height,
                )
            except ValueError as error:
                raise HTTPException(400, str(error))
            pip_result = subprocess.run(
                pip_command, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=600,
            )
            if pip_result.returncode != 0 or not os.path.isfile(output_path) or os.path.getsize(output_path) == 0:
                pip_error = (pip_result.stderr or b'').decode('utf-8', errors='replace')[-1000:]
                raise HTTPException(500, 'Picture-in-picture export failed. Check the selected media and retry.')
            if os.path.getsize(output_path) > 500 * 1024 * 1024:
                raise HTTPException(413, 'Processed video exceeds the 500 MiB response limit')
            return FileResponse(
                output_path, media_type='video/mp4', filename='aura-picture-in-picture.mp4',
                background=BackgroundTask(shutil.rmtree, work_dir, ignore_errors=True),
            )
        if operation == 'audio_replace':
            capture.release()
            audio_probe = subprocess.run(
                ['ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=codec_type', '-of', 'csv=p=0', audio_path],
                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30,
            )
            if audio_probe.returncode != 0 or not (audio_probe.stdout or b'').strip():
                raise HTTPException(400, 'The selected file does not contain a readable audio track')
            audio_command = build_audio_replace_command(input_path, audio_path, output_path)
            audio_result = subprocess.run(
                audio_command, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=600,
            )
            if audio_result.returncode != 0 or not os.path.isfile(output_path) or os.path.getsize(output_path) == 0:
                audio_error = (audio_result.stderr or b'').decode('utf-8', errors='replace')[-1000:]
                raise HTTPException(500, 'Audio replacement export failed. Check the selected audio and video files and retry.')
            if os.path.getsize(output_path) > 500 * 1024 * 1024:
                raise HTTPException(413, 'Processed video exceeds the 500 MiB response limit')
            return FileResponse(
                output_path, media_type='video/mp4', filename='aura-audio-replaced.mp4',
                background=BackgroundTask(shutil.rmtree, work_dir, ignore_errors=True),
            )
        if operation == 'speed_ramp':
            capture.release()
            audio_probe = subprocess.run(
                ['ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=index', '-of', 'csv=p=0', input_path],
                stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30,
            )
            if audio_probe.returncode != 0:
                raise HTTPException(500, 'Could not inspect the source audio track')
            has_audio = bool((audio_probe.stdout or b'').strip())
            try:
                filter_graph, video_map, audio_map = build_speed_ramp_filter(
                    start_ms, end_ms, duration_ms, speed_start, speed_end,
                    segment_count=8, has_audio=has_audio,
                )
            except ValueError as error:
                raise HTTPException(400, str(error))
            command = [
                'ffmpeg', '-hide_banner', '-y', '-i', input_path,
                '-filter_complex', filter_graph, '-map', video_map,
            ]
            if audio_map is not None:
                command += ['-map', audio_map, '-c:a', 'aac', '-b:a', '160k']
            else:
                command += ['-an']
            command += ['-fps_mode', 'vfr', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '20', '-movflags', '+faststart', output_path]
            speed_result = subprocess.run(
                command, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=600,
            )
            if speed_result.returncode != 0 or not os.path.isfile(output_path) or os.path.getsize(output_path) == 0:
                speed_error = (speed_result.stderr or b'').decode('utf-8', errors='replace')[-1000:]
                raise HTTPException(500, 'Speed ramp export failed. Check the selected video range and retry.')
            if os.path.getsize(output_path) > 500 * 1024 * 1024:
                raise HTTPException(413, 'Processed video exceeds the 500 MiB response limit')
            return FileResponse(
                output_path, media_type='video/mp4', filename='aura-speed-ramp.mp4',
                background=BackgroundTask(shutil.rmtree, work_dir, ignore_errors=True),
            )
        first_index = max(0, int(math.floor(start_ms * fps / 1000.0)))
        last_index = min(frame_count, int(math.ceil(end_ms * fps / 1000.0)))
        selected_frames = max(0, last_index - first_index)
        if selected_frames == 0:
            capture.release()
            raise HTTPException(400, 'Selected range contains no frames')
        anchor_index = max(first_index, min(last_index - 1, int(round(anchor_ms * fps / 1000.0))))
        if operation in {'text_remove', 'text_replace'} and selected_frames > 120:
            capture.release()
            raise HTTPException(413, 'AI text reconstruction is limited to 120 frames per request')
        # A fixed output frame size is required for MP4. Upscale applies to every frame.
        if operation == 'upscale' and (VIDEO_UPSCALER is None or frame_count > 300):
            capture.release()
            raise HTTPException(503, '2x upscaling is unavailable in this runtime. Check the optional Real-ESRGAN setup and the 300-frame limit.')
        out_size = (width * 2, height * 2) if operation == 'upscale' else (width, height)
        writer = cv2.VideoWriter(silent_path, cv2.VideoWriter_fourcc(*'mp4v'), fps, out_size)
        if not writer.isOpened():
            capture.release()
            raise HTTPException(500, 'Could not initialize MP4 encoder')

        mask_array = None
        mask_box = None
        if mask_image is not None:
            mask_array = np.array(mask_image, dtype=np.uint8)
            mask_box = cv2.boundingRect((mask_array > 0).astype(np.uint8))
            if mask_box[2] <= 0 or mask_box[3] <= 0:
                capture.release()
                writer.release()
                raise HTTPException(400, 'Selected text-body mask is empty')

        if mask_array is not None:
            build_tracked_text_masks(capture, mask_array, anchor_index, first_index, last_index, width, height, mask_dir)
            capture.set(cv2.CAP_PROP_POS_FRAMES, 0)

        frame_index = 0
        try:
            while True:
                ok, frame_bgr = capture.read()
                if not ok:
                    break
                in_range = first_index <= frame_index < last_index
                if operation == 'upscale':
                    # The whole clip must share one output resolution.
                    frame_bgr, _ = VIDEO_UPSCALER.enhance(frame_bgr, outscale=2)
                elif in_range and operation in {'text_remove', 'text_replace'}:
                    tracked_path = os.path.join(mask_dir, f'{frame_index:09d}.png')
                    tracked_mask = cv2.imread(tracked_path, cv2.IMREAD_GRAYSCALE)
                    if tracked_mask is None:
                        raise HTTPException(500, 'Text tracking failed for a frame; shorten the range or choose a clearer anchor frame')
                    current_mask = cv2.resize(tracked_mask, (width, height), interpolation=cv2.INTER_NEAREST)
                    current_mask = cv2.dilate(current_mask, np.ones((3, 3), np.uint8), iterations=1)
                    frame_image = Image.fromarray(cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2RGB))
                    mask_pil = Image.fromarray(current_mask, mode='L')
                    scale = min(1.0, 768.0 / max(width, height))
                    target = (
                        max(64, int(round(width * scale / 8.0)) * 8),
                        max(64, int(round(height * scale / 8.0)) * 8),
                    )
                    if target != (width, height):
                        frame_image = frame_image.resize(target, Image.Resampling.LANCZOS)
                        mask_pil = mask_pil.resize(target, Image.Resampling.NEAREST)
                    active_pipe = load_pipeline()
                    with pipe_lock, torch.inference_mode():
                        result = active_pipe(
                            prompt='Seamlessly reconstruct the natural scene behind the selected lettering. Preserve scene details and camera view. Never add text, letters, logos or watermarks.',
                            negative_prompt='text, lettering, watermark, logo, blurry patch, smudges, artifacts',
                            image=frame_image, mask_image=mask_pil,
                            num_inference_steps=14, guidance_scale=5.5, strength=0.98,
                            generator=torch.Generator(device='cuda').manual_seed((frame_index + 1907) % (2**31 - 1)),
                        ).images[0]
                    if result.size != (width, height):
                        result = result.resize((width, height), Image.Resampling.LANCZOS)
                    if operation == 'text_replace':
                        x, y, box_w, box_h = cv2.boundingRect((current_mask > 0).astype(np.uint8))
                        box_w = max(1, min(width - x, box_w))
                        box_h = max(1, min(height - y, box_h))
                        draw = ImageDraw.Draw(result)
                        font_size = max(10, int(box_h * 0.72))
                        font_path = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
                        try:
                            font = ImageFont.truetype(font_path, font_size)
                            while font_size > 10 and draw.textbbox((0, 0), replacement_text, font=font)[2] > box_w * 0.96:
                                font_size -= 1
                                font = ImageFont.truetype(font_path, font_size)
                        except Exception:
                            font = ImageFont.load_default()
                        bounds = draw.textbbox((0, 0), replacement_text, font=font)
                        text_w, text_h = bounds[2] - bounds[0], bounds[3] - bounds[1]
                        tx = x + max(0, (box_w - text_w) // 2)
                        ty = y + max(0, (box_h - text_h) // 2)
                        draw.text((tx, ty), replacement_text, font=font, fill=(245, 245, 245),
                                  stroke_width=max(1, font_size // 16), stroke_fill=(20, 20, 20))
                    frame_bgr = cv2.cvtColor(np.array(result), cv2.COLOR_RGB2BGR)
                elif in_range and operation == 'light_fix':
                    lab = cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2LAB)
                    light, a_channel, b_channel = cv2.split(lab)
                    light = cv2.createCLAHE(clipLimit=2.0, tileGridSize=(8, 8)).apply(light)
                    frame_bgr = cv2.cvtColor(cv2.merge((light, a_channel, b_channel)), cv2.COLOR_LAB2BGR)
                elif in_range and operation == 'restore':
                    if VIDEO_UPSCALER is not None:
                        restored, _ = VIDEO_UPSCALER.enhance(frame_bgr, outscale=2)
                        frame_bgr = cv2.resize(restored, (width, height), interpolation=cv2.INTER_AREA)
                    else:
                        denoised = cv2.bilateralFilter(frame_bgr, d=5, sigmaColor=32, sigmaSpace=32)
                        frame_bgr = cv2.addWeighted(frame_bgr, 1.28, denoised, -0.28, 0)
                elif in_range and operation == 'enhance':
                    if VIDEO_UPSCALER is not None:
                        enhanced, _ = VIDEO_UPSCALER.enhance(frame_bgr, outscale=2)
                        frame_bgr = cv2.resize(enhanced, (width, height), interpolation=cv2.INTER_AREA)
                    lab = cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2LAB)
                    light, a_channel, b_channel = cv2.split(lab)
                    light = cv2.createCLAHE(clipLimit=1.7, tileGridSize=(8, 8)).apply(light)
                    enhanced = cv2.cvtColor(cv2.merge((light, a_channel, b_channel)), cv2.COLOR_LAB2BGR)
                    blurred = cv2.GaussianBlur(enhanced, (0, 0), 1.0)
                    frame_bgr = cv2.addWeighted(enhanced, 1.22, blurred, -0.22, 0)
                writer.write(frame_bgr)
                frame_index += 1
        finally:
            capture.release()
            writer.release()

        if not os.path.isfile(silent_path) or os.path.getsize(silent_path) == 0:
            raise HTTPException(500, 'No video frames were processed')
        mux = subprocess.run([
            'ffmpeg', '-y', '-i', silent_path, '-i', input_path,
            '-map', '0:v:0', '-map', '1:a?', '-c:v', 'libx264', '-preset', 'veryfast',
            '-crf', '20', '-c:a', 'aac', '-b:a', '128k', output_path,
        ], stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=600)
        if mux.returncode != 0 or not os.path.isfile(output_path) or os.path.getsize(output_path) == 0:
            mux_error = (mux.stderr or b'').decode('utf-8', errors='replace')[-1200:]
            raise HTTPException(500, 'Could not mux processed video with its source audio. The edit was stopped without returning a silent replacement.')
        response_path = output_path
        if os.path.getsize(response_path) > 500 * 1024 * 1024:
            raise HTTPException(413, 'Processed video exceeds the 500 MiB response limit')
        return FileResponse(
            response_path, media_type='video/mp4', filename='aura-edited.mp4',
            background=BackgroundTask(shutil.rmtree, work_dir, ignore_errors=True),
        )
    except HTTPException:
        shutil.rmtree(work_dir, ignore_errors=True)
        raise
    except torch.cuda.OutOfMemoryError:

        torch.cuda.empty_cache()

        shutil.rmtree(work_dir, ignore_errors=True)

        raise HTTPException(503, 'Colab GPU ran out of memory. Use a shorter clip.')

    except Exception:

        shutil.rmtree(work_dir, ignore_errors=True)

        raise HTTPException(500, 'Video processing failed. Check the selected media and retry. Temporary files were removed.')

    finally:

        # Cover tracker/decode failures before the existing frame-loop finally clause.
        if capture is not None:
            try:
                capture.release()
            except Exception:
                pass

        if writer is not None:
            try:
                writer.release()
            except Exception:
                pass

        if mask_image is not None:
            try:
                mask_image.close()
            except Exception:
                pass
# Stop the previous invocation before reusing the local port or loading another model.
