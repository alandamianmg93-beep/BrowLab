#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

PROJECT="$HOME/storage/shared/Download/BrowLab"
BACKUP="$PROJECT/00_BACKUP"
mkdir -p "$BACKUP"

# Preserve the initial Termux/device state before installing any packages.
{
  echo "=== BROWLAB TERMUX INITIAL STATE ==="
  date
  echo
  echo "=== DEVICE ==="
  uname -a
  getprop ro.product.model 2>/dev/null || true
  getprop ro.build.version.release 2>/dev/null || true
  getprop ro.build.version.sdk 2>/dev/null || true
  echo
  echo "=== TERMUX ==="
  termux-info 2>&1 || true
  echo
  echo "=== INSTALLED PACKAGES BEFORE SETUP ==="
  pkg list-installed 2>&1 || true
} > "$BACKUP/initial_state.txt"

test -s "$BACKUP/initial_state.txt"
echo "Copia inicial creada: $BACKUP/initial_state.txt"

pkg update -y
pkg install -y git curl unzip zip coreutils

mkdir -p "$PROJECT/00_BACKUP"
test -s "$PROJECT/app/src/main/java/com/browlab/app/MainActivity.java"
test -s "$PROJECT/app/src/main/java/com/browlab/app/BrowOverlayView.java"

echo
echo "BrowLab preparado en: $PROJECT"
echo "Siguiente paso: lee README_ES.md para publicar el proyecto y obtener el APK desde GitHub Actions."
