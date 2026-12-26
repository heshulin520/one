#!/usr/bin/env python3
"""Assemble the three-player cover/lyrics evidence board from BlueStacks captures."""
from pathlib import Path
from PIL import Image, ImageDraw

base = Path(r"C:\instrument-assistant-workspace\deliver")
players = [
    ("QQ音乐车机版", "Amber Haze Deep House",
     "三播放器测试-QQ音乐-封面放大.png", "三播放器测试-QQ音乐-歌词放大.png"),
    ("网易云音乐", "他只是经过",
     "三播放器测试-网易云-封面放大.png", "三播放器测试-网易云-歌词放大.png"),
    ("椒盐音乐", "海边来信 -> 旧唱片（播放中切歌）",
     "三播放器测试-椒盐-封面放大.png", "三播放器测试-椒盐-歌词放大.png"),
]
w, h, gap = 690, 840, 24
board = Image.new("RGB", (w * 3 + gap * 4, h * 2 + 120), (9, 9, 13))
draw = ImageDraw.Draw(board)
draw.text((gap, 12), "Instrument assistant - QQ / NetEase / Salt player (BlueStacks)",
          fill=(230, 230, 245))
for i, (name, song, cover, lyrics) in enumerate(players):
    x = gap + i * (w + gap)
    draw.text((x, 40), name + " - " + song, fill=(170, 200, 255))
    draw.text((x, 62), "cover mode", fill=(150, 150, 170))
    board.paste(Image.open(str(base / cover)).convert("RGB"), (x, 80))
    draw.text((x, 940), "lyrics mode", fill=(150, 150, 170))
    board.paste(Image.open(str(base / lyrics)).convert("RGB"), (x, 960))
out = base / "三播放器联动对照-QQ网易云椒盐.png"
board.save(out)
print(out, board.size)
