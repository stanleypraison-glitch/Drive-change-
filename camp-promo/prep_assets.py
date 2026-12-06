"""Cut reusable, transparent elements out of the camp poster.

Usage: python3 prep_assets.py   (reads assets/poster.jpg, writes assets/*.png)
"""
from pathlib import Path

import cv2
import numpy as np
import qrcode
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage

A = Path(__file__).parent / "assets"
poster = Image.open(A / "poster.jpg").convert("RGB")
P = np.asarray(poster).astype(np.float32)


def save_rgba(rgb, alpha, name, scale=1.0):
    img = Image.fromarray(np.dstack([rgb.astype(np.uint8), (np.clip(alpha, 0, 1) * 255).astype(np.uint8)]), "RGBA")
    if scale != 1.0:
        img = img.resize((round(img.width * scale), round(img.height * scale)), Image.LANCZOS)
    img.save(A / name)
    print(name, img.size)


# ---------------------------------------------------------------- background
# Procedural stage backdrop in the poster's colours: crimson haze, a warm glow
# behind the centre and a softly blurred crowd with raised hands at the bottom.
BW, BH = 2112, 1188
yy, xx = np.mgrid[0:BH, 0:BW].astype(np.float32)
top, mid, bot = np.array([62, 4, 14.]), np.array([118, 12, 20.]), np.array([34, 2, 6.])
v = (yy / BH)[..., None]
base = np.where(v < .55, top + (mid - top) * (v / .55), mid + (bot - mid) * ((v - .55) / .45))
glow = np.exp(-(((xx - BW / 2) / 820) ** 2 + ((yy - BH * .42) / 430) ** 2))[..., None]
base = base + glow * np.array([95, 34, 6.])
for gx, gy, gr, col in [(300, 260, 380, (70, 20, 0)), (1820, 300, 420, (80, 26, 4)), (1060, 120, 300, (60, 30, 10))]:
    g = np.exp(-(((xx - gx) / gr) ** 2 + ((yy - gy) / gr) ** 2))[..., None]
    base = base + g * np.array(col, float)
img = Image.fromarray(np.clip(base, 0, 255).astype(np.uint8))

rs = np.random.default_rng(14)


def crowd(n, y0, scale, blur, color, alpha):
    m = Image.new("L", (BW, BH), 0)
    d = ImageDraw.Draw(m)
    xs = np.sort(rs.uniform(-60, BW + 60, n))
    for x in xs:
        s_ = scale * rs.uniform(.85, 1.15)
        hy = y0 + rs.uniform(-25, 25) * scale
        hr = 30 * s_
        d.ellipse([x - hr, hy - hr * 1.15, x + hr, hy + hr * 1.15], fill=255)
        d.ellipse([x - 78 * s_, hy + hr * .9, x + 78 * s_, hy + 260 * s_], fill=255)
        d.rectangle([x - 78 * s_, min(hy + 120 * s_, BH - 1), x + 78 * s_, BH], fill=255)
        for side in (-1, 1):
            if rs.random() < .45:
                sx, sy = x + side * 60 * s_, hy + 80 * s_
                ang = np.deg2rad(rs.uniform(4, 22)) * side
                L = rs.uniform(150, 200) * s_
                ex, ey = sx + np.sin(ang) * L * .45 + side * 10 * s_, sy - np.cos(ang) * L * .45
                hx, hy2 = sx + np.sin(ang) * L, sy - np.cos(ang) * L
                w = int(34 * s_)
                d.line([sx, sy, ex, ey, hx, hy2], fill=255, width=w, joint="curve")
                d.ellipse([hx - 21 * s_, hy2 - 36 * s_, hx + 21 * s_, hy2 + 10 * s_], fill=255)
    m = m.filter(ImageFilter.GaussianBlur(blur))
    a = (np.asarray(m, np.float32) / 255 * alpha)[..., None]
    return a, np.array(color, float)


out = np.asarray(img, np.float32)
for n, y0, sc, bl, col, al in [(22, 960, .9, 16, (60, 4, 9), .7), (15, 1040, 1.3, 11, (18, 1, 3), .95)]:
    a, c = crowd(n, y0, sc, bl, col, al)
    out = out * (1 - a) + c * a
bg = Image.fromarray(np.clip(out, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))
bg.save(A / "bg.jpg", quality=92)
print("bg.jpg", bg.size)

# ---------------------------------------------------------------- title
# The gold 3D Tamil title, with a soft feathered edge so it melts into the
# (similar) red background of the video.
x0, y0, x1, y1 = 55, 128, 1027, 472
rgb = P[y0:y1, x0:x1]
h, w = rgb.shape[:2]
yy, xx = np.mgrid[0:h, 0:w]
fx, fy = 70.0, 34.0
edge = np.minimum.reduce([xx / fx, (w - 1 - xx) / fx, yy / fy, (h - 1 - yy) / fy])
gold = (np.clip((rgb[..., 1] - 110) / 60, 0, 1) * np.clip((rgb[..., 0] - 180) / 40, 0, 1)
        * np.clip((rgb[..., 1] - rgb[..., 2] - 60) / 40, 0, 1))
# letters + their 3D extrusion: grow the gold mask, mostly downward (the
# extrusion direction), then soften. The red backdrop is dropped.
ker = np.zeros((41, 25), np.uint8)
cv2.ellipse(ker, (12, 26), (12, 15), 0, 0, 360, 1, -1)
cv2.ellipse(ker, (12, 20), (9, 9), 0, 0, 360, 1, -1)
solid = cv2.dilate((gold > 0.35).astype(np.uint8), ker)
solid = ndimage.binary_fill_holes(solid).astype(np.float32)
alpha = np.maximum(cv2.GaussianBlur(solid, (0, 0), 2.2), gold) * np.clip(edge * 2, 0, 1)
# hide the corner of the AG logo that pokes into the top-left of this crop
alpha *= 1 - np.clip((150 - xx) / 30, 0, 1) * np.clip((48 - yy) / 12, 0, 1)
save_rgba(rgb, alpha, "title.png", scale=1.5)
# mask of just the gold letters, used to confine the light sweep
save_rgba(np.full_like(rgb, 255), gold * np.clip(edge * 3, 0, 1), "title_gold.png", scale=1.5)

# ---------------------------------------------------------------- runner
x0, y0, x1, y1 = 960, 80, 1420, 518
rgb = P[y0:y1, x0:x1]
r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
soft = np.clip((g - 150) / 45, 0, 1) * np.clip((b - 80) / 50, 0, 1) * np.clip((r - 190) / 30, 0, 1)
lab, n = ndimage.label(soft > 0.5)
sizes = ndimage.sum(np.ones_like(lab), lab, range(1, n + 1))
keep = lab == (1 + int(np.argmax(sizes)))
keep = ndimage.binary_dilation(keep, iterations=3)
alpha = soft * keep
cream = np.median(rgb[alpha > 0.95], axis=0)
flat = np.ones_like(rgb) * cream
save_rgba(flat, alpha, "runner.png", scale=2.0)
print("runner colour", cream)


# ---------------------------------------------------------------- logos
def logo(box, name, scale):
    x0, y0, x1, y1 = box
    rgb = P[y0:y1, x0:x1]
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    lum = 0.3 * r + 0.59 * g + 0.11 * b
    reddish = (r > g + 35) & (r > b + 35) & (lum < 150)
    lab, _ = ndimage.label(reddish)
    border = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
    bgmask = np.isin(lab, list(border))
    fg = ndimage.binary_fill_holes(~bgmask)
    fg = ndimage.binary_opening(fg, iterations=1)
    lab2, n2 = ndimage.label(fg)
    sizes = ndimage.sum(np.ones_like(lab2), lab2, range(1, n2 + 1))
    fg = np.isin(lab2, 1 + np.flatnonzero(sizes > 0.02 * fg.size))
    a = cv2.GaussianBlur(fg.astype(np.float32), (0, 0), 0.8)
    save_rgba(rgb, a, name, scale)


logo((44, 30, 190, 172), "logo_ag.png", 2.0)
logo((1372, 28, 1566, 166), "logo_ca.png", 2.0)

# ---------------------------------------------------------------- QR
# Decoded from the poster and redrawn sharp (same link as the printed code).
data = cv2.QRCodeDetector().detectAndDecode(cv2.imread(str(A / "poster.jpg"))[660:805, 1430:1575])[0]
assert data, "could not decode the poster QR"
qr = qrcode.QRCode(border=1, box_size=16, error_correction=qrcode.constants.ERROR_CORRECT_M)
qr.add_data(data)
qr.make(fit=True)
qr.make_image(fill_color="#1b0a06", back_color="white").save(A / "qr.png")
print("qr.png ->", data)
