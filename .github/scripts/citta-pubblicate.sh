#!/usr/bin/env bash
# Mette nell'app gli orari di metro, tram e bus che il workflow «Orari delle città» prepara ogni settimana (ramo
# orari-citta), se sono nel formato che il codice legge. Senza, «Porta a porta» va solo a piedi e con le mappe.
# Uso: citta-pubblicate.sh <cartella-di-destinazione>
set -uo pipefail
DEST="$1"
ATTESO="$(grep -o 'FORMATO = "MTU[0-9]*"' shared/src/commonMain/kotlin/it/miotreno/core/citta/ReteUrbana.kt | grep -o 'MTU[0-9]*')"
TMP="$(mktemp -d)"
mkdir -p "$DEST"
if git fetch -q --depth 1 origin orari-citta && git archive FETCH_HEAD | tar x -C "$TMP" \
   && [ "$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["formato"])' "$TMP/indice.json")" = "$ATTESO" ]; then
  cp "$TMP"/*.bin "$TMP/indice.json" "$DEST"/
  echo "Orari delle città: $(ls "$DEST"/*.bin | wc -l | tr -d ' ') pacchetti, formato $ATTESO"
else
  echo "::warning::Orari delle città non disponibili nel formato $ATTESO: lancia il workflow «Orari delle città»"
fi
