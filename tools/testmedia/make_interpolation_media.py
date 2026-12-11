#!/usr/bin/env python3
"""Erzeugt die Testmedien für die KI-Frame-Interpolation (app/src/androidTest/assets/media):

- motion_30.mp4: 640×360, 30 fps, 2 s. Texturierter Hintergrund mit Kameraschwenk, eine gemusterte
  Scheibe (schnell, diagonal), ein drehender Balken (Arm) und zwei sich kreuzende Quadrate.
  Ab 1,5 s ein Szenenwechsel (andere Szene). Gerendert aus derselben Szene wie die Referenz.
- motion_gt_<k>.jpg: Referenzbilder derselben Szene bei 120 fps (Bild k = k/120 s) – genau die
  Zeitpunkte, die bei 25 % Tempo in einem 30-fps-Projekt zwischen zwei Quellbildern liegen.
- sync_30.mp4: 320×180, 30 fps, 2 s, schwarz mit weißem Blitz ab 0,5 s und 1,5 s (je drei Bilder,
  damit er auch bei 400 % nicht übersprungen wird) und einem 1-kHz-Ton (40 ms) genau dann – für Tempo- und Synchronitätsprüfungen im Export.

Benötigt numpy, Pillow und ffmpeg.
"""
import math
import os
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "../../app/src/androidTest/assets/media")
W, H = 640, 360
rng = np.random.default_rng(7)
BGW = W + 160
yy, xx = np.mgrid[0:H, 0:BGW]
bg = np.stack([
    120 + 55 * np.sin(xx / 13.0) + 25 * np.cos(yy / 9.0),
    110 + 45 * np.sin((xx + 2 * yy) / 21.0),
    95 + 60 * np.cos(xx / 27.0 - yy / 17.0),
], -1) + rng.normal(0, 6, (H, BGW, 3))
bg = np.clip(bg, 0, 255)
yy2, xx2 = np.mgrid[0:H, 0:W]
bg2 = np.stack([200 - 0.2 * xx2, 60 + 0.4 * yy2, 120 + 60 * np.sin(xx2 / 7.0)], -1)
oy, ox = np.mgrid[0:90, 0:90]
disk = np.stack([210 + 40 * np.sin(ox / 3.0), 70 + 60 * np.cos(oy / 4.0), 30 + 0 * ox], -1)
disk_mask = (ox - 45) ** 2 + (oy - 45) ** 2 < 43 ** 2


def scene(t):
    """Bild zur Zeit t (Sekunden), Gleitkomma-Positionen mit Kantenglättung über 4× Überabtastung."""
    if t >= 1.5:
        f = bg2.copy()
        x = 100 + 120 * (t - 1.5)
        f[150:230, int(x):int(x) + 80] = [240, 240, 240]
        return f.astype(np.uint8)
    pan = 40 * t
    p0 = int(math.floor(pan)); fr = pan - p0
    f = (1 - fr) * bg[:, p0:p0 + W] + fr * bg[:, p0 + 1:p0 + 1 + W]
    # Scheibe: 180 px/s nach rechts, 60 px/s nach unten
    cx, cy = 60 + 180 * t, 60 + 60 * t
    ix, iy = int(round(cx)), int(round(cy))
    reg = f[iy:iy + 90, ix:ix + 90]
    reg[disk_mask] = disk[disk_mask]
    # Arm: Balken um (480, 250), 90°/s
    ang = math.radians(20 + 90 * t)
    d = (xx2 - 480) * math.cos(ang) + (yy2 - 250) * math.sin(ang)
    n = -(xx2 - 480) * math.sin(ang) + (yy2 - 250) * math.cos(ang)
    arm = (d > 0) & (d < 110) & (np.abs(n) < 7)
    f[arm] = [250, 250, 80]
    # Zwei Quadrate kreuzen sich (gegenläufig waagerecht)
    for sx, col in ((200 + 150 * t, (40, 220, 240)), (420 - 150 * t, (240, 40, 200))):
        a = int(round(sx)); f[280:320, a:a + 40] = col
    return np.clip(f, 0, 255).astype(np.uint8)


def encode(frames_dir, fps, out, extra=()):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(fps), "-i", os.path.join(frames_dir, "%04d.png"), *extra,
                    "-c:v", "libx264", "-preset", "slow", "-crf", "12", "-pix_fmt", "yuv420p", "-g", "15", "-movflags", "+faststart", out], check=True)


with tempfile.TemporaryDirectory() as tmp:
    for i in range(60):
        Image.fromarray(scene(i / 30.0)).save(os.path.join(tmp, "%04d.png" % i))
    encode(tmp, 30, os.path.join(OUT, "motion_30.mp4"))
for k in (5, 6, 7, 61, 62, 63, 129, 130, 131):
    Image.fromarray(scene(k / 120.0)).save(os.path.join(OUT, "motion_gt_%d.jpg" % k), quality=96)

with tempfile.TemporaryDirectory() as tmp:
    for i in range(60):
        v = 255 if i in (15, 16, 17, 45, 46, 47) else 0
        Image.fromarray(np.full((180, 320, 3), v, np.uint8)).save(os.path.join(tmp, "%04d.png" % i))
    tone = os.path.join(tmp, "beep.wav")
    sr = 48000
    s = np.zeros(2 * sr)
    for at in (0.5, 1.5):
        a = int(at * sr)
        s[a:a + int(0.04 * sr)] = 0.6 * np.sin(2 * np.pi * 1000 * np.arange(int(0.04 * sr)) / sr)
    import wave
    with wave.open(tone, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((s * 32767).astype("<i2").tobytes())
    encode(tmp, 30, os.path.join(OUT, "sync_30.mp4"), extra=("-i", tone, "-c:a", "aac", "-b:a", "128k", "-shortest", "-map", "0:v", "-map", "1:a"))
print("ok")
