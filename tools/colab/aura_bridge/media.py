"""Image and video-frame mask preparation helpers used by Aura bridge routes."""
import os
import cv2
import numpy as np
from fastapi import HTTPException
from PIL import Image

def build_tracked_text_masks(capture, mask_array, anchor_index, first_index, last_index, width, height, mask_dir):
    """Propagate the user-reviewed glyph mask through the selected frames with dense optical flow.

    Flow is calculated at up to 960 px on the long edge to bound GPU/CPU memory. Each frame gets
    its own mask PNG, so the inpainting pass removes the moving text body rather than reusing a
    fixed screen-space rectangle. Fast cuts, occlusion and severe blur can still defeat optical flow.
    """
    flow_scale = min(1.0, 960.0 / max(width, height))
    flow_size = (max(32, int(width * flow_scale)), max(32, int(height * flow_scale)))
    tracked = cv2.resize(mask_array, flow_size, interpolation=cv2.INTER_NEAREST)
    tracked = ((tracked > 127).astype(np.uint8) * 255)
    grid_x, grid_y = np.meshgrid(np.arange(flow_size[0], dtype=np.float32), np.arange(flow_size[1], dtype=np.float32))
    anchor_index = max(first_index, min(last_index - 1, anchor_index))

    def save_mask(index, value):
        path = os.path.join(mask_dir, f'{index:09d}.png')
        if not cv2.imwrite(path, value):
            raise HTTPException(500, 'Could not save a tracked text mask')

    capture.set(cv2.CAP_PROP_POS_FRAMES, anchor_index)
    ok, anchor_frame = capture.read()
    if not ok:
        raise HTTPException(400, 'Could not decode the selected tracking frame')
    previous_gray = cv2.cvtColor(cv2.resize(anchor_frame, flow_size), cv2.COLOR_BGR2GRAY)
    save_mask(anchor_index, tracked)

    # Track forward from the anchor.
    for index in range(anchor_index + 1, last_index):
        ok, frame = capture.read()
        if not ok:
            break
        current_gray = cv2.cvtColor(cv2.resize(frame, flow_size), cv2.COLOR_BGR2GRAY)
        flow = cv2.calcOpticalFlowFarneback(previous_gray, current_gray, None, 0.5, 3, 17, 3, 5, 1.1, 0)
        tracked = cv2.remap(tracked, grid_x - flow[..., 0], grid_y - flow[..., 1], cv2.INTER_NEAREST, borderMode=cv2.BORDER_CONSTANT, borderValue=0)
        tracked = cv2.morphologyEx(tracked, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
        save_mask(index, tracked)
        previous_gray = current_gray

    # Track backward independently from the same anchor mask.
    tracked = cv2.resize(mask_array, flow_size, interpolation=cv2.INTER_NEAREST)
    tracked = ((tracked > 127).astype(np.uint8) * 255)
    capture.set(cv2.CAP_PROP_POS_FRAMES, anchor_index)
    ok, current_frame = capture.read()
    if not ok:
        raise HTTPException(400, 'Could not decode the selected tracking frame')
    current_gray = cv2.cvtColor(cv2.resize(current_frame, flow_size), cv2.COLOR_BGR2GRAY)
    for index in range(anchor_index - 1, first_index - 1, -1):
        capture.set(cv2.CAP_PROP_POS_FRAMES, index)
        ok, previous_frame = capture.read()
        if not ok:
            break
        previous_gray = cv2.cvtColor(cv2.resize(previous_frame, flow_size), cv2.COLOR_BGR2GRAY)
        flow = cv2.calcOpticalFlowFarneback(current_gray, previous_gray, None, 0.5, 3, 17, 3, 5, 1.1, 0)
        tracked = cv2.remap(tracked, grid_x - flow[..., 0], grid_y - flow[..., 1], cv2.INTER_NEAREST, borderMode=cv2.BORDER_CONSTANT, borderValue=0)
        tracked = cv2.morphologyEx(tracked, cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
        save_mask(index, tracked)
        current_gray = previous_gray



def prepare_inpaint_region(image, mask, max_dimension=1024, padding=64):
    """Crop to the reviewed mask plus context so the untouched full-resolution frame is preserved."""
    if image.size != mask.size:
        raise ValueError('Image and mask dimensions must match')
    if max_dimension < 64 or padding < 0:
        raise ValueError('Inpainting crop limits are invalid')
    bounds = mask.getbbox()
    if bounds is None:
        raise ValueError('The reviewed mask is empty')
    left, top, right, bottom = bounds
    pad_x = max(padding, int((right - left) * 0.2))
    pad_y = max(padding, int((bottom - top) * 0.2))
    crop_bounds = (
        max(0, left - pad_x),
        max(0, top - pad_y),
        min(image.width, right + pad_x),
        min(image.height, bottom + pad_y),
    )
    crop_image = image.crop(crop_bounds)
    crop_mask = mask.crop(crop_bounds)
    scale = min(1.0, max_dimension / max(crop_image.size))
    target_size = (
        max(64, int(crop_image.width * scale) // 8 * 8),
        max(64, int(crop_image.height * scale) // 8 * 8),
    )
    return (
        crop_image.resize(target_size, Image.Resampling.LANCZOS),
        crop_mask.resize(target_size, Image.Resampling.NEAREST),
        crop_bounds,
    )


def restore_inpaint_region(image, mask, generated, crop_bounds):
    """Composite only masked pixels from the generated crop onto the original full-size frame."""
    left, top, right, bottom = crop_bounds
    original_crop = image.crop(crop_bounds)
    crop_mask = mask.crop(crop_bounds)
    generated_crop = generated.convert('RGB').resize(original_crop.size, Image.Resampling.LANCZOS)
    restored_crop = Image.composite(generated_crop, original_crop.convert('RGB'), crop_mask)
    output = image.copy()
    output.paste(restored_crop, (left, top))
    return output

