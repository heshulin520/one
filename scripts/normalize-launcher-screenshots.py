"""Remove a measured emulator capture border without changing the aspect ratio."""

import argparse
import json
from pathlib import Path

from PIL import Image


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input-dir", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--crop", type=int, nargs=4, required=True)
    parser.add_argument("--size", type=int, nargs=2, required=True)
    args = parser.parse_args()
    if args.input_dir.resolve() == args.output_dir.resolve():
        parser.error("Keep raw screenshots in a separate directory.")
    args.output_dir.mkdir(parents=True, exist_ok=True)
    records = []
    for source in sorted(args.input_dir.glob("*.png")):
        with Image.open(source) as image:
            left, top, right, bottom = args.crop
            if not (0 <= left < right <= image.width and 0 <= top < bottom <= image.height):
                raise ValueError(f"Invalid crop for {source.name}: {args.crop}")
            crop_size = (right - left, bottom - top)
            target_size = tuple(args.size)
            if crop_size[0] * target_size[1] != crop_size[1] * target_size[0]:
                raise ValueError("Normalization must preserve the captured aspect ratio.")
            normalized = image.crop(args.crop).resize(target_size, Image.Resampling.LANCZOS)
            destination = args.output_dir / source.name.replace("-raw", "")
            normalized.save(destination)
            records.append({
                "source": str(source.resolve()),
                "raw_pixels": image.size,
                "active_crop": args.crop,
                "active_pixels": crop_size,
                "normalized_pixels": target_size,
                "output": str(destination.resolve()),
                "note": "Resampled screenshot, not a native-resolution device capture.",
            })
            print(f"{source.name}: {image.size} -> {crop_size} -> {target_size}")
    if not records:
        raise ValueError("No PNG screenshots found.")
    (args.output_dir / "normalization.json").write_text(
        json.dumps(records, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
