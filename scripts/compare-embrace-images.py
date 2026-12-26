"""Label an APK thumbnail and a study render without claiming pixel parity."""

import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parent.parent
ANALYSIS = ROOT / "apk-analysis/xiaoba-v3-0-10-25"
OUTPUT = ANALYSIS / "theme-recovery/comparison"
SOURCES = (
    (
        ANALYSIS / "jadx/resources/res/drawable-nodpi/carplay_style_embrace.webp",
        "Original APK thumbnail",
    ),
    (
        ROOT / "InstrumentAssistant/embrace-study/build/study-screenshots/embrace-cover.png",
        "Recovered study / Robolectric Canvas",
    ),
)


def main():
    OUTPUT.mkdir(parents=True, exist_ok=True)
    sheet = Image.new("RGB", (1008, 872), "#16191e")
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 19)
    small = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 16)
    records = []
    for index, (path, label) in enumerate(SOURCES):
        with Image.open(path) as source:
            size = source.size
            if size[0] * 720 != size[1] * 1920:
                raise ValueError(f"Unexpected reference aspect ratio: {path}")
            image = source.convert("RGB").resize((960, 360), Image.Resampling.LANCZOS)
        top = 18 + index * 400
        draw.text((24, top), f"{label} ({size[0]} x {size[1]})", font=font, fill="white")
        sheet.paste(image, (24, top + 30))
        records.append(
            {
                "source": str(path.relative_to(ROOT)).replace("\\", "/"),
                "label": label,
                "size": list(size),
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            }
        )
    draw.text(
        (24, 822),
        "Different artwork, text and capture sources. Original APK was NOT run.",
        font=small,
        fill="#d3d7df",
    )
    draw.text(
        (24, 845),
        "Resizing is for visual inspection only; no pixel-fidelity percentage is inferred.",
        font=small,
        fill="#d3d7df",
    )
    sheet.save(OUTPUT / "embrace-comparison.png")
    evidence = {
        "scope": "Static original-code/thumbnail versus recovered study render",
        "original_apk_executed": False,
        "runtime_side_by_side": False,
        "production_code_changed": False,
        "pixel_parity_metric": None,
        "images": records,
    }
    (OUTPUT / "image-evidence.json").write_text(
        json.dumps(evidence, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(evidence, indent=2))


if __name__ == "__main__":
    main()
