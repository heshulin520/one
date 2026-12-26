#!/usr/bin/env python3
"""Assemble the QQ/NetEase previous/next artwork test board."""
from pathlib import Path
from PIL import Image, ImageDraw

base = Path(r"C:\instrument-assistant-workspace\deliver")
rows = [
    ("QQ next 1  -  How It Goes", "上下曲测试-QQ-下一首侧封面全景.png"),
    ("QQ next 2  -  Whataya Want from Me", "上下曲测试-QQ-再下一首侧封面放大.png"),
    ("NetEase next 1  -  Hai Yu Ni", "上下曲测试-网易云-下一首侧封面放大.png"),
    ("NetEase next 2  -  Promise", "上下曲测试-网易云-再下一首侧封面放大.png"),
    ("NetEase previous  -  back to Hai Yu Ni", "上下曲测试-网易云-上一首侧封面放大.png"),
]
w, h, label_h, gap = 1200, 640, 34, 18
board = Image.new("RGB", (w + gap * 2, (h + label_h) * len(rows) + gap * 2), (8, 8, 12))
draw = ImageDraw.Draw(board)
draw.text((gap, 6), "Prev/next artwork - main cover & song info follow track changes",
          fill=(235, 235, 245))
for i, (label, name) in enumerate(rows):
    y = gap + label_h + i * (h + label_h)
    draw.text((gap, y - label_h + 8), label, fill=(160, 205, 255))
    board.paste(Image.open(str(base / name)).convert("RGB"), (gap, y))
out = base / "上下曲封面测试-QQ网易云对照.png"
board.save(out)
print(out, board.size)
