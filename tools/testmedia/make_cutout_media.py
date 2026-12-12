#!/usr/bin/env python3
"""Erzeugt die Testmedien für das automatische Ausschneiden (app/src/androidTest/assets/media).

- cutout_person.mp4 (640×360, 15 fps, 3 s): eine echte Person (tools/testmedia/cutout_person.png,
  aus bus.jpg der Ultralytics-Beispiele, freigestellt) mit bekannter Bewegung über einem bewegten,
  strukturierten Hintergrund: langsames Gehen, schnelle Bewegung mit Drehung, Größen- und
  Perspektivwechsel, Helligkeitsverlauf (dunkel → hell), ein Mast verdeckt die Person zeitweise.
  Rechts steht eine zweite, umgefärbte Person (gleiche Klasse, anderes Aussehen) – die Auswahl darf
  nicht wechseln. Grundwahrheit exakt: Die Person wird mit ihrer Alpha-Maske eingesetzt.
  cutout_person.csv je Bild: Homographie Referenzbild → Bild (9 Werte), Mast x0, x1 (Pixel).
  cutout_person_alpha.png: Alpha der Referenz (Grundwahrheit, Größe wie cutout_person.png).
- cutout_people.mp4 (640×480, 10 fps, 48 Bilder): Bilder 0–47 aus vtest.avi (OpenCV-Beispiel,
  Fußgänger, Verdeckung durch ein Schild, ähnlich gekleidete Personen). cutout_people.csv: Rahmen
  (x0, y0, x1, y1, Pixel; leer = verdeckt) der verfolgten Person aus der Referenzrechnung des
  Prototyps (tools/ai-models, Python, gleiche Modelle und Logik) – Regressionsvergleich.

Benötigt numpy, opencv-python, ffmpeg; vtest.avi als Argument 2 (Release ai-models-1).
"""
import csv
import math
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "../../app/src/androidTest/assets/media")
VTEST = sys.argv[2] if len(sys.argv) > 2 else None
sys.path.insert(0, HERE)
from make_motion_media import landscape  # noqa: E402


def encode(frames, name, fps):
    with tempfile.TemporaryDirectory() as d:
        for i, f in enumerate(frames):
            cv2.imwrite(os.path.join(d, f"f{i:04d}.png"), f)
        subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error", "-framerate", str(fps), "-i", os.path.join(d, "f%04d.png"),
            "-c:v", "libx264", "-preset", "slow", "-crf", "18", "-pix_fmt", "yuv420p", "-g", str(fps), "-movflags", "+faststart",
            os.path.join(OUT, name),
        ], check=True)


def lerp(a, b, t):
    return a + (b - a) * t


def person_video():
    W, H, FPS, N = 640, 360, 15, 45
    ref = cv2.imread(os.path.join(HERE, "cutout_person.png"), cv2.IMREAD_UNCHANGED)
    rh, rw = ref.shape[:2]
    alpha = ref[:, :, 3]
    cv2.imwrite(os.path.join(OUT, "cutout_person_alpha.png"), alpha)
    rgb = ref[:, :, :3]
    # Zweite Person: gespiegelt, Mantel blau getönt
    other = cv2.flip(rgb, 1).astype(np.float32)
    other = np.clip(other * np.array([1.25, 0.8, 0.6]), 0, 255).astype(np.uint8)
    other_a = cv2.flip(alpha, 1)
    bg = landscape(1400, 600)
    rows = []
    frames = []
    for k in range(N):
        t = k / (N - 1)
        # Hintergrund schwenkt (komplex, bewegt)
        ox = int(20 + 9 * k)
        frame = bg[100:100 + H, ox:ox + W].copy().astype(np.float32)
        # Bewegung der Person: Mitte unten (Füße) cx, Höhe h, Drehung, Perspektive
        if k < 15:  # langsames Gehen
            cx, h, rot, persp = lerp(150, 230, k / 15), 0.62 * H, 0.0, 0.0
        elif k < 25:  # schnell, mit Drehung
            u = (k - 15) / 10
            cx, h, rot, persp = lerp(230, 430, u), 0.62 * H, 9 * math.sin(u * math.pi), 0.0
        else:  # größer werden, Perspektive (Drehung um die Hochachse)
            u = (k - 25) / 19
            cx, h, rot, persp = lerp(430, 300, u), lerp(0.62, 0.95, u) * H, 0.0, 0.35 * math.sin(u * math.pi)
        foot = H - 8
        s = h / rh
        w2 = rw * s / 2
        # Ecken (oben links, oben rechts, unten rechts, unten links) mit Perspektive: eine Seite kürzer
        top = foot - h
        shrink = persp * h * 0.18
        dst = np.array([[-w2, top - foot + shrink], [w2, top - foot - shrink * 0.2], [w2, -shrink * 0.2 * 0], [-w2, 0]], np.float32)
        dst[:, 0] *= 1 - abs(persp) * 0.35 * np.array([0, 1, 1, 0])  # rechte Seite schmaler
        a = math.radians(rot)
        R = np.array([[math.cos(a), -math.sin(a)], [math.sin(a), math.cos(a)]], np.float32)
        dst = dst @ R.T + np.array([cx, foot], np.float32)
        src = np.array([[0, 0], [rw, 0], [rw, rh], [0, rh]], np.float32)
        Hm = cv2.getPerspectiveTransform(src, dst)
        # Andere Person rechts (statisch, leicht wippend)
        so = 0.55 * H / rh
        Ho = np.array([[so, 0, 560 - rw * so / 2], [0, so, H - 10 - rh * so + 3 * math.sin(k / 3)], [0, 0, 1]], np.float64)
        for img, al, M in ((other, other_a, Ho), (rgb, alpha, Hm)):
            warped = cv2.warpPerspective(img, M, (W, H), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT)
            wa = cv2.warpPerspective(al, M, (W, H), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_CONSTANT).astype(np.float32)[:, :, None] / 255
            frame = frame * (1 - wa) + warped.astype(np.float32) * wa
        # Mast vorn (verdeckt die Person in Bild 28–38)
        px = int(lerp(700, -60, (k - 24) / 18)) if k >= 24 else 9999
        p0, p1 = px, px + 26
        if p0 < W and p1 > 0:
            frame[:, max(0, p0):min(W, p1)] = np.array([60, 62, 66], np.float32) + 10 * np.linspace(-1, 1, max(1, min(W, p1) - max(0, p0)))[None, :, None]
        # Licht: dunkel → hell
        light = lerp(0.55, 1.3, t)
        frame = np.clip(frame * light, 0, 255).astype(np.uint8)
        frames.append(frame)
        rows.append([f"{v:.6f}" for v in Hm.flatten()] + [p0, p1])
    encode(frames, "cutout_person.mp4", FPS)
    with open(os.path.join(OUT, "cutout_person.csv"), "w", newline="") as f:
        csv.writer(f).writerows(rows)
    cv2.imwrite("/tmp/cutout_person_preview.jpg", np.hstack([frames[0], frames[20], frames[33]]))


def people_video():
    if not VTEST:
        print("vtest.avi fehlt – cutout_people.mp4 nicht erzeugt")
        return
    cap = cv2.VideoCapture(VTEST)
    frames = []
    for _ in range(48):
        ok, f = cap.read()
        if not ok:
            break
        frames.append(cv2.resize(f, (640, 480), interpolation=cv2.INTER_AREA))
    encode(frames, "cutout_people.mp4", 10)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    person_video()
    people_video()
