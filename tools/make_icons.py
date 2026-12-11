"""Regenerates the Android launcher icon set from docs/icon.png.

Usage:
    python tools/make_icons.py [source.png]

The source is a square PNG (1024 px or larger works best). It is resized into the
legacy mipmap densities and into the 108 dp adaptive-icon foreground; the adaptive
icon background is the white @color/ic_launcher_background declared in colors.xml.
"""

import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
DEFAULT_SOURCE = os.path.join(ROOT, "docs", "icon.png")

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def main() -> None:
    source = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_SOURCE
    image = Image.open(source).convert("RGBA")
    print(f"source: {source} {image.size}")

    for density, size in LEGACY.items():
        folder = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(folder, exist_ok=True)
        image.resize((size, size), Image.LANCZOS).save(
            os.path.join(folder, "ic_launcher.png"), optimize=True
        )

    drawable = os.path.join(RES, "drawable-nodpi")
    os.makedirs(drawable, exist_ok=True)
    image.resize((432, 432), Image.LANCZOS).save(
        os.path.join(drawable, "ic_launcher_foreground.png"), optimize=True
    )
    print("icons regenerated")


if __name__ == "__main__":
    main()
