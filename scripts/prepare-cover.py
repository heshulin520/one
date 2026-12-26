"""Create licensed demo derivatives; never includes the reference theme artwork."""
from pathlib import Path
from PIL import Image

root = Path(__file__).resolve().parents[1]
source = Image.open(root / "design-evidence/sunset-source.jpg").convert("RGB")
# Crop the real photograph around the sunset, then grade shadows towards violet.
cover = source.crop((500, 800, 1680, 1980)).resize((512, 512), Image.Resampling.LANCZOS)
graded = []
for r, g, b in cover.getdata():
    shadow = max(0.0, 1.0 - g / 170)
    graded.append((r, min(255, int(g * 0.75)), min(255, int(b + 95 * shadow))))
cover.putdata(graded)
target = root / "InstrumentAssistant/app/src/main/assets"
target.mkdir(parents=True, exist_ok=True)
cover.save(target / "demo-cover.jpg", quality=94)
