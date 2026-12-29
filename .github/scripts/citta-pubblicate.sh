#!/usr/bin/env bash
# Mette nell'app l'elenco delle città con metro, tram e bus che il workflow «Orari delle città» prepara ogni settimana (ramo
# orari-citta), se è nel formato che il codice legge. Gli orari no: ogni telefono scarica le città che usa, quando servono. Senza
# l'elenco «Porta a porta» va solo a piedi e con le mappe: una build di prova esce lo stesso, con un avviso; una di «Rilascio» si
# ferma, anche se l'elenco ha più di dieci giorni.
# Uso: citta-pubblicate.sh <cartella-di-destinazione> [cartella per i pacchetti, se servono a una prova]
set -uo pipefail
DEST="$1"
ATTESO="$(grep -o 'FORMATO = "MTU[0-9]*"' shared/src/commonMain/kotlin/it/miotreno/core/citta/ReteUrbana.kt | grep -o 'MTU[0-9]*')"
manca() {
  if [ "${GITHUB_WORKFLOW:-}" = "Rilascio" ]; then echo "::error::$1"; exit 1; fi
  echo "::warning::$1"
}
TMP="$(mktemp -d)"
mkdir -p "$DEST"
if git fetch -q --depth 1 origin orari-citta && git archive FETCH_HEAD | tar x -C "$TMP" \
   && [ "$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["formato"])' "$TMP/indice.json")" = "$ATTESO" ]; then
  # Qui non si cancella niente: su iPhone la cartella è la stessa di orario.bin e linee.bin.
  cp "$TMP/indice.json" "$DEST"/
  if [ -n "${2:-}" ]; then mkdir -p "$2" && cp "$TMP"/*.bin "$2"/; fi
  echo "Elenco delle città: $(ls "$TMP"/*.bin | wc -l | tr -d ' ') pacchetti da scaricare, formato $ATTESO"
  GIORNI=$(( ($(date +%s) - $(git log -1 --format=%ct FETCH_HEAD)) / 86400 ))
  [ "$GIORNI" -le 10 ] || manca "Gli orari delle città sono di $GIORNI giorni fa: guarda il workflow «Orari delle città»"
else
  manca "Orari delle città non disponibili nel formato $ATTESO: lancia il workflow «Orari delle città»"
fi
