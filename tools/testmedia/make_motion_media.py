#!/usr/bin/env python3
"""Erzeugt die Testmedien für Stabilisierung und Motion Tracking (app/src/androidTest/assets/media).

Alle Videos 640×360, 30 fps, H.264, mit bekannter Bewegung (Grundwahrheit als CSV daneben):

- shake_light.mp4 / shake_strong.mp4 (3 s): Handkamera über einer strukturierten Landschaft –
  langsamer Schwenk plus leichtes bzw. starkes Zittern (Verschiebung und Drehung).
- stab_moves.mp4 (3 s): gewollte Bewegungen ohne Zittern – seitliche Fahrt, Rollbewegung, Anflug (Zoom).
  CSV je Bild: Lage der Kamera P_k (Bild 0 → Bild k) als Ähnlichkeit in normierten Koordinaten
  (Ursprung Bildmitte, Einheit = Bildhöhe, y nach unten): tx, ty, Winkel (Bogenmaß), Skalierung.
- drone_facade.mp4 (4 s): Drohnenflug seitlich an einer Hotelfassade vorbei (Gieren −20° → +20°,
  Annäherung, Rollen) – echte Perspektive. Davor fährt ein Auto (Lage, Größe, Drehung ändern sich),
  ganz vorne zieht ein Turm durchs Bild (verdeckt Fassade und Auto zeitweise).
  CSV je Bild: Homographie Fassadentextur → Bild (9 Werte), Auto-Viereck (8 Werte), Turm x0, x1.
  Fassadentextur 1200×800 Pixel.

Benötigt numpy, opencv-python und ffmpeg.
"""
import math
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), "../../app/src/androidTest/assets/media")
W, H, FPS = 640, 360, 30
rng = np.random.default_rng(11)


def landscape(w=2600, h=1700):
    """Strukturierte Landschaft: Farbverläufe, Flecken, Häuser, Bäume, Rauschen."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    img = np.stack([
        110 + 40 * np.sin(xx / 57.0) + 30 * np.cos(yy / 41.0),
        120 + 35 * np.sin((xx + yy) / 83.0),
        90 + 45 * np.cos(xx / 37.0 - yy / 61.0),
    ], -1)
    for _ in range(2600):
        x, y = rng.integers(0, w), rng.integers(0, h)
        s = int(rng.integers(6, 60))
        c = rng.integers(20, 235, 3).tolist()
        if rng.random() < 0.5:
            cv2.rectangle(img, (int(x), int(y)), (int(x + s), int(y + s * rng.uniform(0.4, 1.6))), c, -1)
        else:
            cv2.circle(img, (int(x), int(y)), s // 2, c, -1)
    img += rng.normal(0, 5, img.shape)
    return np.clip(cv2.GaussianBlur(img, (3, 3), 0.8), 0, 255).astype(np.uint8)


def facade(w=1200, h=800):
    """Hotelfassade: Putz mit Struktur, Fensterraster mit Rahmen, Schriftband, Balkone."""
    img = np.zeros((h, w, 3), np.float32)
    img[:] = (178, 192, 205)
    img += rng.normal(0, 9, img.shape)
    for gy in range(0, h, 16):
        cv2.line(img, (0, gy), (w, gy), (150, 165, 180), 1)
    for row in range(6):
        for col in range(9):
            x0 = 60 + col * 125
            y0 = 120 + row * 110
            tint = rng.integers(40, 110)
            cv2.rectangle(img, (x0 - 6, y0 - 6), (x0 + 76, y0 + 76), (235, 235, 230), -1)
            cv2.rectangle(img, (x0, y0), (x0 + 70, y0 + 70), (int(tint) + 40, int(tint) + 20, int(tint)), -1)
            cv2.line(img, (x0 + 35, y0), (x0 + 35, y0 + 70), (220, 220, 215), 3)
            cv2.line(img, (x0, y0 + 30), (x0 + 70, y0 + 30), (220, 220, 215), 3)
            # Vorhänge (zufällig) für eindeutige Fenster
            if rng.random() < 0.6:
                cv2.rectangle(img, (x0 + 4, y0 + 34), (x0 + int(rng.integers(12, 30)), y0 + 66), rng.integers(80, 230, 3).tolist(), -1)
    cv2.rectangle(img, (0, 30), (w, 95), (40, 50, 120), -1)
    img = np.clip(img, 0, 255).astype(np.uint8)
    cv2.putText(img, "GRAND HOTEL", (330, 82), cv2.FONT_HERSHEY_DUPLEX, 1.9, (230, 210, 120), 4, cv2.LINE_AA)
    return img


def car():
    c = np.zeros((48, 96, 3), np.uint8)
    c[:] = (40, 40, 200)
    cv2.rectangle(c, (18, 6), (78, 22), (200, 220, 240), -1)
    cv2.rectangle(c, (8, 26), (40, 40), (60, 60, 230), -1)
    cv2.circle(c, (22, 44), 6, (20, 20, 20), -1)
    cv2.circle(c, (74, 44), 6, (20, 20, 20), -1)
    cv2.putText(c, "TX", (48, 40), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (250, 250, 250), 1, cv2.LINE_AA)
    c = c.astype(np.int16) + rng.normal(0, 6, c.shape).astype(np.int16)
    return np.clip(c, 0, 255).astype(np.uint8)


def norm_to_px():
    return np.array([[H, 0, W / 2], [0, H, H / 2], [0, 0, 1]], np.float64)


def similarity(tx, ty, a, s):
    c, sn = math.cos(a) * s, math.sin(a) * s
    return np.array([[c, -sn, tx], [sn, c, ty], [0, 0, 1]], np.float64)


def encode(frames, name):
    with tempfile.TemporaryDirectory() as d:
        for i, f in enumerate(frames):
            cv2.imwrite(os.path.join(d, f"f{i:04d}.png"), f)
        subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", os.path.join(d, "f%04d.png"),
            "-c:v", "libx264", "-preset", "slow", "-crf", "20", "-pix_fmt", "yuv420p", "-g", "30", "-movflags", "+faststart",
            os.path.join(OUT, name),
        ], check=True)


def shake_video(name, frames, path):
    """path(k) → (tx, ty, a, s) der Kamera (Bild 0 → Bild k, normiert)."""
    land = landscape()
    c = norm_to_px()
    ci = np.linalg.inv(c)
    # Ausschnitt: Mitte der Landschaft
    base = np.array([[1, 0, -(land.shape[1] / 2 - W / 2)], [0, 1, -(land.shape[0] / 2 - H / 2)], [0, 0, 1]], np.float64)
    out, rows = [], []
    for k in range(frames):
        tx, ty, a, s = path(k)
        m = c @ similarity(tx, ty, a, s) @ ci @ base
        out.append(cv2.warpAffine(land, m[:2], (W, H), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT))
        rows.append(f"{k},{tx:.7f},{ty:.7f},{a:.7f},{s:.7f}")
    encode(out, name + ".mp4")
    with open(os.path.join(OUT, name + ".csv"), "w") as f:
        f.write("frame,tx,ty,angle,scale\n" + "\n".join(rows) + "\n")


def jitter(k, amp, seed):
    t = k / FPS
    r = np.random.default_rng(seed)
    ph = r.uniform(0, 2 * math.pi, 4)
    fr = [5.1, 7.3, 9.7, 3.9]
    return amp * (0.45 * math.sin(2 * math.pi * fr[0] * t + ph[0]) + 0.3 * math.sin(2 * math.pi * fr[1] * t + ph[1])
                  + 0.15 * math.sin(2 * math.pi * fr[2] * t + ph[2]) + 0.1 * math.sin(2 * math.pi * fr[3] * t + ph[3]))


def camera(yaw, pitch, roll, tx, ty, dist, fw=1200, fh=800):
    f = 520.0
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    cr, sr = math.cos(roll), math.sin(roll)
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    rx = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]])
    rz = np.array([[cr, -sr, 0], [sr, cr, 0], [0, 0, 1]])
    r = rz @ rx @ ry
    k = np.array([[f, 0, W / 2], [0, f, H / 2], [0, 0, 1]])
    plane = np.array([[r[0, 0], r[0, 1], tx], [r[1, 0], r[1, 1], ty], [r[2, 0], r[2, 1], dist]])
    center = np.array([[1 / 1000, 0, -fw / 2000], [0, 1 / 1000, -fh / 2000], [0, 0, 1]])
    hm = k @ plane @ center
    return hm / hm[2, 2]


def drone_video():
    fac = facade()
    cr = car()
    frames = 120
    out, rows = [], []
    yy, xx = np.mgrid[0:H, 0:W]
    sky = np.stack([235 - 0.15 * yy, 200 - 0.1 * yy, 150 + 0 * yy], -1).astype(np.uint8)
    tower_tex = np.zeros((H, 46, 3), np.uint8)
    tower_tex[:] = (70, 90, 110)
    for y in range(0, H, 14):
        cv2.rectangle(tower_tex, (4, y), (42, y + 8), (30, 40, 50), -1)
    for k in range(frames):
        t = k / (frames - 1)
        hm = camera(math.radians(-20 + 40 * t), math.radians(4 * math.sin(math.pi * t)), math.radians(2.5 * math.sin(2 * math.pi * t)),
                    0.12 - 0.3 * t, 0.02 * t, 1.25 - 0.25 * t)
        img = sky.copy()
        warped = cv2.warpPerspective(fac, hm, (W, H), flags=cv2.INTER_LINEAR)
        mask = cv2.warpPerspective(np.full(fac.shape[:2], 255, np.uint8), hm, (W, H), flags=cv2.INTER_LINEAR)
        a = (mask.astype(np.float32) / 255)[..., None]
        img = (img * (1 - a) + warped * a).astype(np.uint8)
        # Auto: Lage, Größe, Drehung ändern sich
        cx, cy = 110 + 380 * t, 305 - 25 * t
        s = 1.0 + 0.45 * t
        ang = math.radians(10 * t)
        car_m = np.array([[1, 0, cx], [0, 1, cy], [0, 0, 1]]) @ similarity(0, 0, ang, s) @ np.array([[1, 0, -48], [0, 1, -24], [0, 0, 1]])
        cw = cv2.warpAffine(cr, car_m[:2], (W, H), flags=cv2.INTER_LINEAR)
        cm = cv2.warpAffine(np.full(cr.shape[:2], 255, np.uint8), car_m[:2], (W, H), flags=cv2.INTER_LINEAR)
        a = (cm.astype(np.float32) / 255)[..., None]
        img = (img * (1 - a) + cw * a).astype(np.uint8)
        car_quad = (car_m @ np.array([[0, 96, 96, 0], [0, 0, 48, 48], [1, 1, 1, 1]], np.float64))[:2].T.reshape(-1)
        # Turm vorne (Parallaxe: schneller als die Fassade), ab Bild 40
        tx0 = tx1 = -1.0
        if k >= 40:
            x = 600 - (k - 40) * 6.5
            tx0, tx1 = x, x + 46
            xi = int(round(x))
            lo, hi = max(0, xi), min(W, xi + 46)
            if hi > lo:
                img[60:, lo:hi] = tower_tex[60:, lo - xi:hi - xi]
        out.append(img)
        rows.append(",".join([str(k)] + [f"{v:.8g}" for v in hm.reshape(-1)] + [f"{v:.4f}" for v in car_quad] + [f"{tx0:.2f}", f"{tx1:.2f}"]))
    encode(out, "drone_facade.mp4")
    with open(os.path.join(OUT, "drone_facade.csv"), "w") as f:
        f.write("frame," + ",".join(f"h{i}" for i in range(9)) + "," + ",".join(f"c{i}" for i in range(8)) + ",tower_x0,tower_x1\n")
        f.write("\n".join(rows) + "\n")


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    shake_video("shake_light", 90, lambda k: (0.06 * k / FPS + jitter(k, 0.012, 1), jitter(k, 0.009, 2), math.radians(jitter(k, 0.6, 3)), 1.0))
    shake_video("shake_strong", 90, lambda k: (0.04 * k / FPS + jitter(k, 0.05, 4), jitter(k, 0.04, 5), math.radians(jitter(k, 2.2, 6)), 1.0))

    def moves(k):
        t = k / FPS
        # Fahrt 0–1 s, Rollen 1–2 s, Anflug 2–3 s (jeweils weich ein- und ausgeblendet)
        travel = 0.3 * min(t, 1.0)
        roll = math.radians(12) * min(max(t - 1.0, 0.0), 1.0)
        zoom = 1.0 + 0.15 * min(max(t - 2.0, 0.0), 1.0)
        return (-travel, 0.0, roll, zoom)
    shake_video("stab_moves", 90, moves)
    drone_video()
    print("fertig")
