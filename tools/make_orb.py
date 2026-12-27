"""Makes the see-through orb (res/raw/orb.webp) from Jarvis.mp4.    python tools/make_orb.py <in.mp4> <out.webp>"""
import sys
import cv2
import numpy as np
from PIL import Image

SIZE, BLEND = 560, 20  # pixels; frames over which the end melts into the start, as the clip does not loop
GOLD = np.array([0.35, 0.68, 1], np.float32)  # blue, green, red
CENTRE, HALF = (972, 530), 440  # the orb in the 1920x1080 picture


def orb(frame):
    x, y = CENTRE
    part = frame[y - HALF:y + HALF, x - HALF:x + HALF].astype(np.float32) / 255
    b, g, r = cv2.split(part)
    # Gold has more green than blue; everything in the building behind it has less.
    gold = np.clip((g - 0.8 * b - 0.03) * 3.2, 0, 1) * np.clip((r - 0.12) * 2.5, 0, 1)
    yy, xx = np.mgrid[-1:1:2j * HALF, -1:1:2j * HALF]
    gold *= np.clip((1 - np.hypot(xx, yy)) / 0.1, 0, 1)
    light = part * gold[..., None]
    light += cv2.GaussianBlur(light, (0, 0), 9) * 0.55  # its glow, which the cut-out loses
    light = cv2.resize(np.clip(light, 0, 1), (SIZE, SIZE), interpolation=cv2.INTER_AREA)
    return light


def main(source, target):
    video, frames = cv2.VideoCapture(source), []
    while True:
        ok, frame = video.read()
        if not ok:
            break
        frames.append(orb(frame))
    frames = frames[:-1]  # the last one belongs to the next shot
    keep = len(frames) - BLEND
    looped = []
    for i in range(keep):
        f = frames[i]
        if i < BLEND:
            t = (i + 1) / (BLEND + 1)
            t = t * t * (3 - 2 * t)
            f = f * t + frames[keep + i] * (1 - t)
        looped.append(f)
    pictures = []
    for f in looped:
        alpha = f.max(axis=2, keepdims=True)
        alpha = np.where(alpha < 0.03, 0, alpha)
        # The detail is all in the transparency; the colour is smooth, so it packs small and leaves no dark specks.
        colour = cv2.GaussianBlur(f + GOLD * 0.002, (0, 0), 1.6)
        colour /= colour.max(axis=2, keepdims=True)
        rgba = np.concatenate([colour[..., ::-1], alpha], axis=2)
        pictures.append(Image.fromarray((np.clip(rgba, 0, 1) * 255 + 0.5).astype(np.uint8)))
    pictures[0].save(target, save_all=True, append_images=pictures[1:], duration=33, loop=0, quality=70, alpha_quality=95, method=2,
                     kmin=0, kmax=1)  # whole frames only, as differences between them leave a green tint
    return pictures


if __name__ == "__main__":
    main(*sys.argv[1:3])
