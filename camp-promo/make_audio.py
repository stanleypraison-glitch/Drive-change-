"""Synthesize an original 40 s soundtrack locked to the promo's edit points.

120 BPM (1 bar = 2 s), D minor, i–VI–III–VII (Dm Bb F C).
  0–4   intro: pad swell, logo shimmers, riser          -> HIT at 4
  4–12  groove: kick / clap / hats / bass / arp
  12–18 verse: drums out, soft bell arp, riser + roll   -> HIT at 18
  18–34 groove, whooshes on every scene change          -> HIT at 34
  34–38 groove, 38 final hit, ring out to 40

Usage: python3 make_audio.py  -> assets/music.wav
"""
from pathlib import Path

import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, fftconvolve, sosfilt

SR = 48000
DUR = 40.0
N = int(SR * DUR)
BEAT = 0.5
rng = np.random.default_rng(2027)

# ------------------------------------------------------------------ helpers
def filt(x, kind, f, order=2):
    sos = butter(order, f, btype=kind, fs=SR, output="sos")
    return sosfilt(sos, x, axis=-1)


def tt(dur):
    return np.arange(int(dur * SR)) / SR


def saw(freq, t, phase=0.0):
    return 2 * ((freq * t + phase) % 1.0) - 1


def pan2(sig, pan):
    a = (pan + 1) * np.pi / 4
    return np.vstack([sig * np.cos(a), sig * np.sin(a)]) * np.sqrt(2)


class Bus:
    def __init__(self):
        self.x = np.zeros((2, N + SR * 4))

    def add(self, sig, t, gain=1.0, pan=0.0):
        if sig.ndim == 1:
            sig = pan2(sig, pan)
        i = int(round(t * SR))
        if i < 0:
            sig, i = sig[:, -i:], 0
        n = min(sig.shape[1], self.x.shape[1] - i)
        self.x[:, i:i + n] += gain * sig[:, :n]


NOTE = {"C2": 65.41, "D2": 73.42, "F2": 87.31, "Bb1": 58.27,
        "C3": 130.81, "D3": 146.83, "E3": 164.81, "F3": 174.61, "G3": 196.0, "A3": 220.0, "Bb2": 116.54, "Bb3": 233.08,
        "C4": 261.63, "D4": 293.66}
CHORDS = [  # (bass, pad voicing)
    ("D2", ["D3", "F3", "A3", "D4"]),
    ("Bb1", ["Bb2", "D3", "F3", "Bb3"]),
    ("F2", ["C3", "F3", "A3", "C4"]),
    ("C2", ["C3", "E3", "G3", "C4"]),
]


def chord_at(t):
    return CHORDS[int(t // 2) % 4]


def section(t):
    if t < 4: return "intro"
    if t < 12: return "groove"
    if t < 18: return "calm"
    if t < 38: return "groove"
    return "outro"


# ------------------------------------------------------------------ instruments
def kick(soft=False):
    t = tt(0.5)
    f = 46 + 120 * np.exp(-t * 28)
    ph = 2 * np.pi * np.cumsum(f) / SR
    body = np.sin(ph) * np.exp(-t * (9 if soft else 6.5))
    click = filt(rng.standard_normal(len(t)), "highpass", 2500) * np.exp(-t * 400) * (0.0 if soft else 0.35)
    out = np.tanh(1.6 * (body + click))
    return filt(out, "lowpass", 160) if soft else out


def clap():
    t = tt(0.4)
    n = filt(rng.standard_normal(len(t)), "bandpass", [900, 5200])
    env = np.zeros_like(t)
    for k, d in enumerate([0, 0.011, 0.022]):
        m = t >= d
        env[m] += np.exp(-(t[m] - d) * (90 if k < 2 else 16))
    tone = np.sin(2 * np.pi * 185 * t) * np.exp(-t * 30) * 0.4
    return (n * env + tone) * 0.8


def snare():
    t = tt(0.25)
    n = filt(rng.standard_normal(len(t)), "bandpass", [700, 6000]) * np.exp(-t * 22)
    return n + np.sin(2 * np.pi * 200 * t) * np.exp(-t * 35) * 0.5


def hat(open_=False):
    t = tt(0.25 if open_ else 0.08)
    return filt(rng.standard_normal(len(t)), "highpass", 7500, 4) * np.exp(-t * (18 if open_ else 70))


def bass_note(f, dur=0.24):
    t = tt(dur)
    env = np.minimum(t / 0.004, 1) * (0.55 + 0.45 * np.exp(-t * 9)) * np.minimum((dur - t) / 0.012, 1)
    s = 0.6 * saw(f, t) + 0.8 * np.sin(2 * np.pi * f * t)
    return filt(s, "lowpass", 420) * env


def pad_chord(notes, dur, cutoff):
    t = tt(dur + 1.6)
    env = np.minimum(t / 0.35, 1) * np.where(t < dur, 1, np.exp(-(t - dur) * 3.2))
    L = np.zeros_like(t)
    R = np.zeros_like(t)
    for n in notes:
        f = NOTE[n]
        for k, c in enumerate([-11, -5, 0, 5, 11]):
            v = saw(f * 2 ** (c / 1200), t, rng.random())
            (L if k % 2 == 0 else R)[:] += v
            if k == 2:
                R[:] += v
    st = np.vstack([L, R]) / (len(notes) * 4)
    return filt(st, "lowpass", cutoff) * env


def pluck(f, bright=3200):
    t = tt(0.35)
    s = 0.6 * saw(f, t) + 0.4 * np.sign(np.sin(2 * np.pi * f * t))
    return filt(s, "lowpass", bright) * np.exp(-t * 13) * np.minimum(t / 0.002, 1)


def bell(f, dur=2.2):
    t = tt(dur)
    s = np.sin(2 * np.pi * f * t) + 0.35 * np.sin(2 * np.pi * 2.0 * f * t) * np.exp(-t * 2) \
        + 0.15 * np.sin(2 * np.pi * 3.01 * f * t) * np.exp(-t * 4)
    return s * np.exp(-t * 2.6) * np.minimum(t / 0.003, 1)


def impact(big=True):
    t = tt(4.0)
    f = 26 + 70 * np.exp(-t * 2.2)
    sub = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * (1.2 if big else 2.4))
    thump = kick() * 0.8
    noise = filt(rng.standard_normal(len(t)), "lowpass", 5000) * np.exp(-t * 3.5) * 0.45
    s = 1.1 * sub + noise
    s[:len(thump)] += thump
    return np.tanh(1.3 * s)


def riser(dur):
    t = tt(dur)
    k = t / dur
    n = rng.standard_normal(len(t))
    dark, bright = filt(n, "lowpass", 900), filt(n, "highpass", 2500)
    s = (dark * (1 - k) + bright * k) * k ** 2.2
    tone = np.sin(2 * np.pi * np.cumsum(180 + 900 * k ** 2) / SR) * k ** 3 * 0.25
    return s * 0.6 + tone


def whoosh(dur=0.7):
    t = tt(dur)
    k = t / dur
    env = np.sin(np.pi * k) ** 2
    n = rng.standard_normal(len(t))
    s = filt(n, "bandpass", [400, 1800]) * (1 - k) + filt(n, "bandpass", [1500, 6000]) * k
    st = np.vstack([s * (1 - k), s * k]) * env * 1.4
    return st


# ------------------------------------------------------------------ arrange
drums, bass, pad, arp, fx, verb_send = Bus(), Bus(), Bus(), Bus(), Bus(), Bus()
kick_times = []

for b in range(int(DUR / 2)):
    t0 = b * 2.0
    sec = section(t0)
    root, notes = chord_at(t0)
    cutoff = {"intro": 1300, "groove": 2400, "calm": 1100, "outro": 1800}[sec]
    p = pad_chord(notes, 2.0, cutoff)
    pg = {"intro": 1.0, "groove": 0.9, "calm": 0.7, "outro": 1.1}[sec]
    pad.add(p, t0, pg)
    verb_send.add(p, t0, pg * 0.6)

    for s16 in range(16):
        t = t0 + s16 * BEAT / 4
        sec = section(t)
        beat_pos = s16 % 4
        if sec == "groove":
            if beat_pos == 0:
                drums.add(kick(), t, 0.55)
                kick_times.append(t)
            if s16 in (4, 12):
                drums.add(clap(), t, 0.32, 0.05)
                verb_send.add(clap(), t, 0.35)
            if beat_pos == 2:
                drums.add(hat(open_=(s16 == 14)), t, 0.22, 0.3)
            if beat_pos in (1, 3):
                drums.add(hat(), t, 0.08, -0.3)
            if s16 % 2 == 0:
                bass.add(bass_note(NOTE[root] * (2 if s16 % 4 == 2 else 1)), t, 0.5)
            notes4 = [NOTE[n] * 2 for n in notes]
            pat = [0, 2, 1, 3, 2, 1, 3, 2]
            arp.add(pluck(notes4[pat[s16 % 8]]), t, 0.5, (-0.35 if s16 % 2 else 0.35))
        elif sec == "calm" and s16 % 2 == 0:
            notes4 = [NOTE[n] * 2 for n in notes]
            pat = [0, 1, 2, 3, 2, 1, 2, 3]
            bl = bell(notes4[pat[(s16 // 2) % 8]])
            arp.add(bl, t, 0.09, (-0.4 if (s16 // 2) % 2 else 0.4))
            verb_send.add(bl, t, 0.08)
            if s16 == 0:
                bass.add(bass_note(NOTE[root], 1.9), t, 0.4)
        elif sec == "intro" and t >= 2.0 and beat_pos == 0:
            drums.add(kick(soft=True), t, 0.6)

# intro sparkle on the logos and title card
for t, f in [(0.35, 1174.66), (0.55, 880.0), (2.1, 1174.66)]:
    b = bell(f)
    fx.add(b, t, 0.10, 0.2)
    verb_send.add(b, t, 0.16)

# big hits
for t, big in [(4.0, True), (18.0, True), (34.0, True), (38.0, True), (7.95, False)]:
    im = impact(big)
    fx.add(im, t, 0.95 if big else 0.55)
    verb_send.add(im, t, 0.4 if big else 0.25)
    kick_times.append(t)

# risers into the hits
for t_end, d in [(4.0, 2.4), (18.0, 2.0), (34.0, 1.2)]:
    r = riser(d)
    fx.add(r, t_end - d, 0.28)
    verb_send.add(r, t_end - d, 0.2)

# snare roll into the dates
for i in range(16):
    t = 17.0 + i * (1 / 16)
    drums.add(snare(), t, 0.12 + 0.35 * (i / 15) ** 1.5, 0.05)

# whooshes on scene changes
for t in [3.55, 7.55, 11.55, 17.5, 21.55, 25.55, 29.55, 33.55]:
    w = whoosh(0.8)
    fx.add(w, t - 0.4, 0.35)
    verb_send.add(w, t - 0.4, 0.15)

# final ringing chord
fin = pad_chord(["D3", "A3", "D4", "F3"], 1.2, 2200)
pad.add(fin, 38.0, 0.6)
for f in (587.33, 880.0, 1174.66):
    b = bell(f, 3.0)
    fx.add(b, 38.0, 0.07)
    verb_send.add(b, 38.0, 0.1)

# ------------------------------------------------------------------ mix
M = N + SR * 4
tm = np.arange(M) / SR
duck = np.ones(M)
for k in kick_times:
    i = int(k * SR)
    seg = tm[i:] - k
    duck[i:] = np.minimum(duck[i:], 1 - 0.65 * np.exp(-seg / 0.11))

ir_t = tt(2.6)
ir = np.vstack([filt(rng.standard_normal(len(ir_t)), "lowpass", 5500) * np.exp(-ir_t / 0.42) for _ in range(2)])
ir[:, :int(0.018 * SR)] = 0
ir /= np.sqrt((ir ** 2).sum(axis=1, keepdims=True))
wet = np.vstack([fftconvolve(verb_send.x[c], ir[c])[:M] for c in range(2)])

mix = (drums.x + bass.x * duck + pad.x * (0.55 + 0.45 * duck) + arp.x * (0.6 + 0.4 * duck) + fx.x + 0.5 * wet)
mix = mix[:, :N]
mix = filt(mix, "highpass", 28)

# fade the tail, gentle saturation, normalise
fade = np.ones(N)
f0 = int(39.2 * SR)
fade[f0:] = np.linspace(1, 0, N - f0) ** 2
mix *= fade
mix /= np.abs(mix).max()
mix = np.tanh(1.8 * mix) / np.tanh(1.8)
mix *= 10 ** (-1.0 / 20)

out = Path(__file__).parent / "assets" / "music.wav"
wavfile.write(out, SR, (mix.T * 32767).astype(np.int16))


def rms_db(x, a, b):
    s = x[:, int(a * SR):int(b * SR)]
    return 20 * np.log10(np.sqrt((s ** 2).mean()) + 1e-9)


print("wrote", out)
for name, bus in [("drums", drums.x), ("bass", bass.x), ("pad", pad.x), ("arp", arp.x), ("fx", fx.x)]:
    print(f"  {name:6s} groove RMS {rms_db(bus, 20, 30):6.1f} dB   calm RMS {rms_db(bus, 13, 16):6.1f} dB")
print(f"  master groove {rms_db(mix, 20, 30):.1f} dBFS  calm {rms_db(mix, 13, 16):.1f} dBFS  peak {20*np.log10(np.abs(mix).max()):.1f}")
