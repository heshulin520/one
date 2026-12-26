#!/usr/bin/env python3
"""Build the v0.6.115 rounded-crest visual evidence and package the release APK."""
from pathlib import Path
from PIL import Image, ImageDraw
import hashlib
import shutil

base = Path(r"C:\instrument-assistant-workspace")
deliver = base / "deliver"
shots = base / "InstrumentAssistant/embrace-study/build/study-screenshots"
box = (560, 385, 880, 452)
scale = 5
size = ((box[2] - box[0]) * scale, (box[3] - box[1]) * scale)


def crop_zoom(path):
    return Image.open(path).convert("RGB").crop(box).resize(size, Image.LANCZOS)


new = crop_zoom(shots / "music-spectrum-playing.png")
new.save(deliver / "频谱-圆润尖顶v0.6.115.png")

old = crop_zoom(deliver / "频谱-尖顶渐细v0.6.114.png")
board = Image.new("RGB", (size[0] * 2 + 28, size[1] + 46), (8, 8, 12))
board.paste(old, (0, 38))
board.paste(new, (size[0] + 28, 38))
d = ImageDraw.Draw(board)
d.text((8, 12), "v0.6.114  sharp needle tip", fill=(210, 210, 230))
d.text((size[0] + 36, 12), "v0.6.115  soft rounded cap", fill=(210, 210, 230))
board.save(deliver / "频谱-尖顶到圆角对照v0.6.115.png")

levels = ["loud .95", "quiet .12", "loud .85", "quiet .10", "loud .98"]
frames = [crop_zoom(shots / f"music-spectrum-pulse-{i}.png") for i in range(5)]
strip = Image.new("RGB", (size[0] * 5 + 4 * 16, size[1] + 30), (8, 8, 12))
for i, frame in enumerate(frames):
    x = i * (size[0] + 16)
    strip.paste(frame, (x, 26))
    ImageDraw.Draw(strip).text((x + 6, 8), levels[i], fill=(210, 210, 230))
strip.save(deliver / "频谱-律动序列-圆角版v0.6.115.png")

src = base / "InstrumentAssistant/embrace-study/build/outputs/apk/debug/embrace-study-debug.apk"
dst = deliver / "仪表助手-v0.6.115-圆润尖顶频谱.apk"
shutil.copy2(src, dst)
print("APK:", dst, dst.stat().st_size)
print("SHA-256:", hashlib.sha256(dst.read_bytes()).hexdigest())
