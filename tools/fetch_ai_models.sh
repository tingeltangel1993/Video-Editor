#!/usr/bin/env bash
# Lädt die KI-Modelle der Freistellung (YOLO11n-seg, MobileSAM Encoder/Decoder, ONNX fp32) aus dem
# Release ai-models-1 dieses Repos (erzeugt von .github/workflows/ai-models.yml aus den offiziellen
# Gewichten) und prüft jede Datei gegen die hier fest eingetragene SHA-256-Prüfsumme.
# Aufruf: tools/fetch_ai_models.sh [Zielordner]   (braucht gh mit GH_TOKEN)
set -euo pipefail
DEST="${1:-engine/android/src/main/assets/cutout}"
TAG="ai-models-1"
REPO="${GITHUB_REPOSITORY:-tingeltangel1993/Video-Editor}"
mkdir -p "$DEST"
declare -A SUMS=(
  [yolo11n-seg.onnx]=7551f01e850887e939da45d87c342f8b7e17877d77fedecfbf1a8708c0f96da8
  [sam_encoder.onnx]=02231215a144d3a45ddd1abaa5f3012c6e11eefd371d938dc133a345d28acc0e
  [sam_decoder.onnx]=a8aa3f6a2a622629fa5764af6f114915f113cb7e3f0d18da273f63033ccd1d2b
)
for f in "${!SUMS[@]}"; do
  if [ -f "$DEST/$f" ] && echo "${SUMS[$f]}  $DEST/$f" | sha256sum -c --status; then
    echo "$f vorhanden"
    continue
  fi
  gh release download "$TAG" -R "$REPO" -p "$f" -D "$DEST" --clobber
  echo "${SUMS[$f]}  $DEST/$f" | sha256sum -c
done
ls -la "$DEST"
