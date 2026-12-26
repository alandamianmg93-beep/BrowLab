#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="$ROOT/app/src/main/assets/face_landmarker.task"
URL="https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task"
EXPECTED="64184e229b263107bc2b804c6625db1341ff2bb731874b0bcc2fe6544e0bc9ff"

mkdir -p "$(dirname "$DEST")"
if [ ! -s "$DEST" ]; then
  echo "Descargando modelo oficial de Face Landmarker..."
  if command -v curl >/dev/null 2>&1; then
    curl -fL --retry 3 "$URL" -o "$DEST"
  elif command -v wget >/dev/null 2>&1; then
    wget -O "$DEST" "$URL"
  else
    echo "Necesitas curl o wget." >&2
    exit 1
  fi
fi

ACTUAL="$(sha256sum "$DEST" | awk '{print $1}')"
if [ "$ACTUAL" != "$EXPECTED" ]; then
  rm -f "$DEST"
  echo "ERROR: el SHA-256 del modelo no coincide. Se eliminó el archivo incompleto." >&2
  exit 1
fi

echo "Modelo verificado: $DEST"
ls -lh "$DEST"
