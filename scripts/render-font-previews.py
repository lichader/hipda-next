#!/usr/bin/env python3
"""Renders the font library's previews: a sample sentence in each font, as the 自定义字体 page shows it.

Each preview is the text's shape only, white on transparent, which the page tints with the theme's text colour. It is
a picture, not a cut-down font, so no modified copy of a font is shipped. Run it by hand after adding a font or
changing the sample, with Pillow installed (`pip install Pillow`):

    python3 scripts/render-font-previews.py <dir>

<dir> holds the fonts' files under the names below. Download each from the address in
hipda/src/main/kotlin/com/lichader/hipdanext/data/fonts/FontCatalogue.kt; 朱雀仿宋's comes in a ZIP, so take
ZhuqueFangsong-Regular.ttf out of it. The previews are written to hipda/src/main/res/drawable-nodpi/.
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

# Forum-like Chinese with digits and Latin letters.
SAMPLE = "楼主好人！2 楼补充 3 个 tips"

# Each font's file and its preview's drawable name.
FONTS = {
    "LXGWWenKaiLite-Regular.ttf": "font_preview_lxgw_wenkai_lite",
    "SourceHanSerifCN-Regular.otf": "font_preview_source_han_serif",
    "ZhuqueFangsong-Regular.ttf": "font_preview_zhuque_fangsong",
}

# 72 px is 24 dp, the height the page draws a preview at, on a 3x screen; every preview has its baseline in one place.
HEIGHT = 72
SIZE = 52
BASELINE = 56
PADDING = 2

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "hipda", "src", "main", "res", "drawable-nodpi")


def render(font_path, out_path):
    font = ImageFont.truetype(font_path, SIZE)
    left, _, right, _ = font.getbbox(SAMPLE, anchor="ls")
    width = right - min(left, 0) + 2 * PADDING
    mask = Image.new("L", (width, HEIGHT), 0)
    ImageDraw.Draw(mask).text((PADDING - min(left, 0), BASELINE), SAMPLE, font=font, fill=255, anchor="ls")
    image = Image.new("RGBA", mask.size, (255, 255, 255, 0))
    image.putalpha(mask)
    image.save(out_path, "WEBP", lossless=True, quality=100, method=6)
    print(f"{os.path.relpath(out_path)}: {width}x{HEIGHT}, {os.path.getsize(out_path)} bytes")


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    for file, drawable in FONTS.items():
        render(os.path.join(sys.argv[1], file), os.path.join(OUT, drawable + ".webp"))


if __name__ == "__main__":
    main()
