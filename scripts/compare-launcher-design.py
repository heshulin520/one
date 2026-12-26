"""Create aspect-preserving source/emulator comparison sheets for native QA."""

import argparse
from pathlib import Path

from PIL import Image, ImageDraw


def sheet(source, implementation, destination, source_label, implementation_label):
    width = 1440
    images = []
    for image, label in ((source, source_label), (implementation, implementation_label)):
        height = round(image.height * width / image.width)
        resized = image.resize((width, height), Image.Resampling.LANCZOS)
        block = Image.new("RGB", (width, height + 40), "#15202d")
        ImageDraw.Draw(block).text((16, 12), label, fill="white")
        block.paste(resized, (0, 40))
        images.append(block)
    result = Image.new("RGB", (width, sum(image.height for image in images) + 12), "#dae3ec")
    offset = 0
    for image in images:
        result.paste(image, (0, offset))
        offset += image.height + 12
    result.save(destination)


def main():
    root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser()
    parser.add_argument("--implementation-dir", type=Path,
                        default=root / "InstrumentAssistant/car-launcher/build/runtime-screenshots")
    parser.add_argument("--output-dir", type=Path, default=root / "design-evidence/launcher-v2")
    parser.add_argument("--suffix", default="")
    args = parser.parse_args()
    args.output_dir.mkdir(parents=True, exist_ok=True)
    for name, actual in (("home", "day"), ("apps", "apps"), ("map-music", "navigation")):
        source = Image.open(root / f"design-evidence/launcher-v2/official-{name}.webp").convert("RGB")
        implementation = Image.open(args.implementation_dir / f"launcher-{actual}.png").convert("RGB")
        source_label = f"Official reference: {source.width} x {source.height}; independent wallpaper/content below"
        implementation_label = f"Native emulator: {implementation.width} x {implementation.height}; aspect ratios preserved"
        output = args.output_dir / f"compare-{name}{args.suffix}.png"
        sheet(source, implementation, output, source_label, implementation_label)
        print(f"{output}: source={source.size}, implementation={implementation.size}")
        if name == "home":
            source_crop = source.crop((0, round(source.height * 0.675), source.width, source.height))
            # Native cards + Dock occupy a fixed dp band at these 160 dpi viewports.
            bottom_band = round(implementation.width * 390 / 1920)
            implementation_crop = implementation.crop(
                (0, max(0, implementation.height - bottom_band), implementation.width, implementation.height))
            sheet(source_crop, implementation_crop, args.output_dir / f"compare-controls{args.suffix}.png",
                  "Reference bottom cards and Dock", "Native bottom cards and Dock")


if __name__ == "__main__":
    main()
