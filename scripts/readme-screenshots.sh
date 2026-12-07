#!/usr/bin/env bash
# Makes the README's screenshots again: runs ReadmeScreenshots, which draws the app's screens against a made-up forum,
# then shrinks each PNG to a palette of 256 colours into docs/images/readme/. Needs Python 3 with Pillow.
set -euo pipefail
cd "$(dirname "$0")/.."

rm -rf hipda/build/readme-screenshots
./gradlew :hipda:testDebugUnitTest --tests '*ReadmeScreenshots*' -Dreadme.screenshots=true --rerun

python3 - <<'EOF'
from pathlib import Path
from PIL import Image, features

# libimagequant keeps the smileys' colours; Pillow's own median cut is the fallback.
method = Image.Quantize.LIBIMAGEQUANT if features.check("libimagequant") else Image.Quantize.MEDIANCUT
out = Path("docs/images/readme")
out.mkdir(parents=True, exist_ok=True)
for png in sorted(Path("hipda/build/readme-screenshots").glob("*.png")):
    image = Image.open(png).convert("RGB")
    image.quantize(colors=256, method=method, dither=Image.Dither.FLOYDSTEINBERG).save(out / png.name, optimize=True)
    print(f"{out / png.name}: {image.size[0]}x{image.size[1]}, {(out / png.name).stat().st_size // 1024} KB")
EOF
