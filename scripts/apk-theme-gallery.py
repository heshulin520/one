"""Read decoded APK images and create local analysis evidence, not app assets."""
from pathlib import Path
from PIL import Image, ImageOps, ImageDraw, ImageFont

root = Path(__file__).resolve().parents[1]
out = root / "apk-analysis/xiaoba-v3-0-10-25"
images = out / "jadx/resources/res/drawable-nodpi"
font = ImageFont.truetype("C:/Windows/Fonts/bahnschrift.ttf", 21)
names = ["thumb", "style_dial", "style_ring", "style_core", "style_corner", "style_embrace"]
gallery = Image.new("RGB", (1024, 720), "#121218")
draw = ImageDraw.Draw(gallery)
for index, name in enumerate(names):
    path = images / f"carplay_{name}.webp"
    picture = Image.open(path).convert("RGB")
    x, y = (index % 2) * 512 + 16, (index // 2) * 240 + 14
    draw.text((x, y), f"carplay_{name} / {picture.width} x {picture.height}", font=font, fill="#eddfeb")
    fitted = ImageOps.contain(picture, (480, 190), Image.Resampling.LANCZOS)
    gallery.paste(fitted, (x + (480 - fitted.width) // 2, y + 34))
gallery.save(out / "carplay-gallery.png")
Image.open(images / "carplay_thumb.webp").save(out / "carplay-thumb.png")
reference = Image.open(
    "C:/Users/heshulin/AppData/Local/Temp/codex-clipboard-7c53b097-351d-4b31-a07b-98bd1930c53a.png"
).convert("RGB")
comparison = Image.new("RGB", (960, 630), "#121218")
draw = ImageDraw.Draw(comparison)
draw.text((16, 12), "User photo (tilted, low resolution)", font=font, fill="white")
reference.thumbnail((480, 250), Image.Resampling.LANCZOS)
comparison.paste(reference, (240, 48))
draw.text((16, 320), "APK resource: carplay_thumb.webp (720 x 270)", font=font, fill="white")
comparison.paste(Image.open(out / "carplay-thumb.png").convert("RGB"), (120, 356))
comparison.save(out / "reference-match.png")
