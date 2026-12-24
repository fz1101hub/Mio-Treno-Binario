#!/usr/bin/env bash
# Mette nell'app l'orario ufficiale che il workflow «Orari ufficiali» aggiorna ogni settimana (ramo ci-risultati,
# cartella orari/), se è nel formato che il codice legge. Senza, Pianifica usa solo lefrecce.
# Uso: orario-pubblicato.sh <file-di-destinazione>   (serve GH_TOKEN)
set -uo pipefail
DEST="$1"
ATTESO="$(grep -o 'FORMATO = "MTO[0-9]*"' shared/src/commonMain/kotlin/it/miotreno/core/orario/Orario.kt | grep -o 'MTO[0-9]*')"
mkdir -p "$(dirname "$DEST")"
if gh api -H "Accept: application/vnd.github.raw" "repos/$GITHUB_REPOSITORY/contents/orari/orario.bin?ref=ci-risultati" > "$DEST.tmp" 2>/dev/null \
   && [ "$(head -c 4 "$DEST.tmp")" = "$ATTESO" ]; then
  mv "$DEST.tmp" "$DEST"
  echo "Orario sul telefono: $(wc -c < "$DEST" | tr -d ' ') byte, formato $ATTESO"
else
  rm -f "$DEST.tmp" "$DEST"
  echo "::warning::Orario sul telefono non disponibile nel formato $ATTESO: lancia il workflow «Orari ufficiali»"
fi
