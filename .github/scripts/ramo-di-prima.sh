#!/usr/bin/env bash
# Prende l'ultimo commit di un ramo di dati, in FETCH_HEAD. Uso: ramo-di-prima.sh <ramo>
# Esce con 0 se c'è, con 1 se il ramo non esiste ancora. Se esiste ma non si riesce a leggerlo esce con 1 e lascia il file
# $RUNNER_TEMP/ramo-non-letto: chi chiama si ferma, invece di credere che prima non ci fosse niente.
set -uo pipefail
RAMO="$1"
SEGNO="${RUNNER_TEMP:?}/ramo-non-letto"
rm -f "$SEGNO"
for attesa in 5 20 0; do
  git fetch -q --depth 1 origin "$RAMO" && exit 0
  STATO=0; git ls-remote --exit-code --heads origin "$RAMO" > /dev/null 2>&1 || STATO=$?
  [ "$STATO" = 2 ] && exit 1
  sleep "$attesa"
done
touch "$SEGNO"
exit 1
