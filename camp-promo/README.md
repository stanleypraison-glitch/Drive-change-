# மத்திய வாலிபர் முகாம் 2027 — promo video

`output/CA_Camp_2027_Promo.mp4` — 40 s, 1920×1080, 30 fps, H.264 + AAC, ~14 MB (fits WhatsApp's 16 MB limit).

| Time | Scene |
|---|---|
| 0–4 s | AG + CA logos, "Tamil Pradesh Assemblies of God presents CENTRAL CA CAMP" |
| 4–8 s | Gold title slams in — மத்திய வாலிபர் முகாம் 2027 · ஜனவரி 14–15 · மதுரை |
| 8–12 s | Runner sprints in — இலக்கை நோக்கி / Pressing towards the goal |
| 12–18 s | பிலிப்பியர் 3:14 (Tamil + English) |
| 18–22 s | ஜனவரி 14 (வியாழன்) · 15 (வெள்ளி) |
| 22–26 s | A.G. கேம்ப் சைட், நாகத்தீர்த்த விலக்கு, மதுரை |
| 26–30 s | பதிவு கட்டணம் — டிசம்பர் ₹400 · இன்றே பதிவு செய்யுங்கள்! |
| 30–34 s | Camp leadership |
| 34–40 s | End card: title, date, venue, 97914 96988, QR |

## How it is made
- `promo.html` — the whole animation (HTML/CSS + a canvas for light beams, embers, speed lines). Open it in a browser to preview it live.
- `prep_assets.py` — cuts the logos, gold title and runner out of `assets/poster.jpg`, redraws the QR sharp (same link), draws the stage background.
- `make_audio.py` — synthesizes the original soundtrack (120 BPM, hits locked to the edit).
- `render.js` — seeks the page frame by frame in headless Chromium.
- `build.sh` — runs everything and encodes the MP4.

## Fonts
- Gold title: the poster's own artwork (cut out by `prep_assets.py`).
- Tamil details (dates, theme, venue, fee, end card): **Tamil009** — the poster's heavy condensed face.
- Bible verse: **Tamil010**.
- English / numbers: Oswald, Bebas Neue, Montserrat (Google Fonts, in `fonts/`).

`Tamil009.ttf` and `Tamil010.ttf` are not committed (this repo is public and they are licensed fonts).
Copy them into `fonts/` before running `./build.sh`; without them the page falls back to Anek Tamil.

To change text, edit `promo.html` and run `./build.sh` (~2 minutes).
