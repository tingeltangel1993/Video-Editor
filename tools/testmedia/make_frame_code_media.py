#!/usr/bin/env python3
"""
Testvideo mit eingebrannter Bildnummer für die bildgenaue Prüfung der Vorschau.

frame_code.mp4: 1920 × 1080, 30 fps, 8 s (240 Bilder), H.264 (Schlüsselbild jede Sekunde wie bei
Handyaufnahmen). Jedes Bild trägt seinen Index als 10-Bit-Code in zwei Blockreihen am oberen Rand:
Reihe 1 (0 … 15 % der Höhe) Bit gesetzt = weiß, Reihe 2 (15 … 30 %) invertiert. Gelesen wird je Bit
„Reihe 1 heller als Reihe 2“ – damit bleibt der Code auch durch Farbkorrektur, LUT, Glow und
Skalierung eindeutig lesbar. Darunter steht die Nummer zusätzlich als Text (für Bildschirmfotos).

Benötigt numpy, opencv-python und ffmpeg.
"""
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np

W, H, FPS, FRAMES, BITS = 1920, 1080, 30, 240, 10


def frame(index: int) -> np.ndarray:
    img = np.full((H, W, 3), (48, 36, 28), np.uint8)
    row = int(H * 0.15)
    block = W // BITS
    for b in range(BITS):
        on = (index >> (BITS - 1 - b)) & 1
        x0, x1 = b * block, (b + 1) * block
        img[0:row, x0:x1] = 235 if on else 16
        img[row:2 * row, x0:x1] = 16 if on else 235
        # schmale Trennfuge, damit Blockgrenzen im Bildschirmfoto erkennbar sind
        img[0:2 * row, x1 - 4:x1] = 128
    cv2.putText(img, f"Bild {index}", (int(W * 0.30), int(H * 0.80)), cv2.FONT_HERSHEY_SIMPLEX, 6.0, (255, 255, 255), 14, cv2.LINE_AA)
    return img


def main(out_dir: str) -> None:
    with tempfile.TemporaryDirectory() as d:
        for i in range(FRAMES):
            cv2.imwrite(os.path.join(d, f"f{i:04d}.png"), frame(i))
        subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", os.path.join(d, "f%04d.png"),
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-profile:v", "high", "-crf", "30", "-preset", "veryfast",
            "-g", str(FPS), "-keyint_min", str(FPS), "-sc_threshold", "0", "-bf", "0",
            "-movflags", "+faststart", os.path.join(out_dir, "frame_code.mp4"),
        ], check=True)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "app/src/androidTest/assets/media")
