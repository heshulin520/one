"""Resize the separately licensed Commons panorama without changing its aspect."""

from pathlib import Path
from PIL import Image

root = Path(__file__).resolve().parent.parent
image = Image.open(root / "design-evidence/launcher-v2/oia-dusk-source.jpg").convert("RGB")
image.thumbnail((2560, 2560), Image.Resampling.LANCZOS)
target = root / "InstrumentAssistant/car-launcher/src/main/assets/wallpaper-oia.jpg"
image.save(target, quality=90, optimize=True)
print(f"Prepared wallpaper: {image.size}")
