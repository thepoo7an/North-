#!/usr/bin/env bash
# Builds the store artwork from the checked-in sources. Needs ImageMagick (magick or convert).
# Run from the repository root; output goes to release-art/ (git-ignored).
set -euo pipefail
cd "$(dirname "$0")/.."
IM=$(command -v magick || command -v convert)
OUT=release-art
mkdir -p "$OUT"

# 1. The ring, drawn from geometry so it stays crisp at any size.
# The ring, rendered from geometry (see tools/make-ring.py) so CI and local builds agree.
python3 tools/make-ring.py /tmp/north_ring.png 1024 384 68

# 2. Play Store icon: ring centred on the icon's own background.
"$IM" -size 1024x1024 xc:'#0A0A0B' /tmp/north_ring.png -compose Over -composite \
  -resize 512x512 -background '#0A0A0B' -alpha remove "$OUT/play-icon-512.png"

# 3. Feature graphic: ring on the left, a film-graded photo card on the right.
FEATURE_SRC=${FEATURE_SRC:-art/north/sample-photo.png}
"$IM" -size 1024x500 xc:'#0A0A0B' -alpha set /tmp/north_base.png
"$IM" "$FEATURE_SRC" -resize 760x500^ -gravity center -extent 760x500 +repage /tmp/north_photo.png
"$IM" -size 760x500 xc:black -fill white -draw "roundrectangle 0,0 759,499 40,40" /tmp/north_mask.png
"$IM" /tmp/north_photo.png /tmp/north_mask.png -alpha off -compose CopyOpacity -composite PNG32:/tmp/north_card.png
"$IM" /tmp/north_base.png /tmp/north_card.png -geometry +243+0 -compose Over -composite PNG32:/tmp/north_feature_a.png
"$IM" /tmp/north_feature_a.png \( /tmp/north_ring.png -resize 250x250 +repage \) \
  -geometry +56+125 -compose Over -composite \
  -background '#0A0A0B' -alpha remove "$OUT/play-feature-1024x500.png"

ls -l "$OUT"
