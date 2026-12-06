#!/usr/bin/env bash
# Rebuild the promo video from scratch:  ./build.sh
# Needs: python3 (numpy, scipy, pillow, opencv-python-headless, qrcode), node + playwright, ffmpeg
set -euo pipefail
cd "$(dirname "$0")"
FRAMES="${FRAMES_DIR:-$(mktemp -d)}"
python3 prep_assets.py          # cut logos / title / runner / QR out of assets/poster.jpg
python3 make_audio.py           # synthesize assets/music.wav
OUT="$FRAMES" node render.js frames 30 4
mkdir -p output
ffmpeg -v error -y -framerate 30 -i "$FRAMES/frames/f_%05d.jpg" -i assets/music.wav \
  -c:v libx264 -preset slow -crf 19 -maxrate 4500k -bufsize 9000k -pix_fmt yuv420p -profile:v high -level 4.1 \
  -movflags +faststart -af "volume=-1.5dB" -c:a aac -b:a 192k -ar 48000 -shortest output/CA_Camp_2027_Promo.mp4
rm -rf "$FRAMES"
echo "done -> output/CA_Camp_2027_Promo.mp4"
