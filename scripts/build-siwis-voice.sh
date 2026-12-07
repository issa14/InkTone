#!/usr/bin/env bash
# Fabrique l'archive sherpa-onnx de la voix française siwis medium (ADR-031),
# publiée dans la release GitHub `voix-fr-siwis-1` du dépôt.
# Reproductible : deux exécutions donnent la même archive, octet pour octet.
#
# Usage : scripts/build-siwis-voice.sh [dossier de travail]
# Dépendances : curl, tar (GNU), bzip2, python3 (bibliothèque standard seule).
set -euo pipefail

# Révision figée de rhasspy/piper-voices : siwis medium réentraînée depuis hifi_tts_92.
PIPER_REV=7e394cbe8861b97c4b4bccbae60f2ce57dcd916f
PIPER_BASE="https://huggingface.co/rhasspy/piper-voices/resolve/$PIPER_REV/fr/fr_FR/siwis/medium"
ONNX_SHA256=b1d946fd68d0347155fa59bce0a018924abbef3c1561181db45ca463d83963ef
JSON_SHA256=3b3efdbcdcae930c40d8255527170ec5c87bf05e510b67f53d75fd028df40f43
CARD_SHA256=f75d76ec577b5e7a49a7462883d31ef65383022387818a9a0b75bdaf90b9010c

# espeak-ng-data vient de l'archive kristin que l'app installe déjà (ADR-030).
ESPEAK_ARCHIVE_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-kristin-medium.tar.bz2"
ESPEAK_ARCHIVE_SHA256=c2206f572df2956c50b1ae3367eebce3853c663e890cba8048cd62b1e4dbe6c7

NAME=vits-piper-fr_FR-siwis-medium
ONNX=fr_FR-siwis-medium.onnx
# Date fixe des entrées de l'archive : celle de la révision PIPER_REV.
MTIME="2026-12-06 00:00:00Z"

SCRIPT_DIR=$(cd "$(dirname "$0")" && pwd)
WORK=${1:-$(mktemp -d)}
mkdir -p "$WORK/download" "$WORK/$NAME"
cd "$WORK"

fetch() { # url, fichier, sha256
    [[ -f "$2" ]] && echo "$3  $2" | sha256sum -c --quiet 2>/dev/null && return 0
    curl -sfL --retry 3 -o "$2" "$1"
    echo "$3  $2" | sha256sum -c --quiet || { echo "Empreinte inattendue : $2" >&2; exit 1; }
}

fetch "$PIPER_BASE/$ONNX" "download/$ONNX" "$ONNX_SHA256"
fetch "$PIPER_BASE/$ONNX.json" "download/$ONNX.json" "$JSON_SHA256"
fetch "$PIPER_BASE/MODEL_CARD" "download/MODEL_CARD" "$CARD_SHA256"
fetch "$ESPEAK_ARCHIVE_URL" "download/espeak.tar.bz2" "$ESPEAK_ARCHIVE_SHA256"

rm -rf "${NAME:?}"/* espeak-src
mkdir espeak-src
tar -xjf download/espeak.tar.bz2 -C espeak-src --strip-components=1 --wildcards '*/espeak-ng-data/*'
mv espeak-src/espeak-ng-data "$NAME/"
rm -rf espeak-src

python3 -I "$SCRIPT_DIR/siwis_sherpa_convert.py" "download/$ONNX" "download/$ONNX.json" "$NAME"
cp download/MODEL_CARD "$NAME/MODEL_CARD"
cat > "$NAME/LICENSE" <<'EOF'
Voix siwis medium (Piper VITS), convertie pour sherpa-onnx par InkTone.

Source : https://huggingface.co/rhasspy/piper-voices (fr/fr_FR/siwis/medium)
Données : SIWIS French Speech Synthesis Database, CC BY 4.0
  https://datashare.is.ed.ac.uk/handle/10283/2353
Base d'affinage : hifi_tts_92 (Hi-Fi TTS, lecteur 92), CC BY 4.0
Licence de cette archive : CC BY 4.0 — https://creativecommons.org/licenses/by/4.0/

Modifications : métadonnées sherpa-onnx ajoutées au modèle ; cinq groupes de
voyelles (aɪ aʊ eɪ oʊ ɔɪ) retirés de tokens.txt, que sherpa-onnx 1.13.4 refuse.
espeak-ng-data : copie de l'archive sherpa-onnx vits-piper-en_US-kristin-medium.
EOF

tar --sort=name --mtime="$MTIME" --owner=0 --group=0 --numeric-owner \
    --mode='u=rwX,go=rX' --format=gnu -cf - "$NAME" | bzip2 -9 > "$NAME.tar.bz2"

echo "Archive : $WORK/$NAME.tar.bz2"
echo "Taille  : $(stat -c %s "$NAME.tar.bz2")"
echo "SHA-256 : $(sha256sum "$NAME.tar.bz2" | cut -d' ' -f1)"
