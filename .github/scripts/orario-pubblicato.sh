#!/usr/bin/env bash
# Mette nell'app l'orario ufficiale che il workflow «Orari ufficiali» aggiorna ogni settimana (ramo ci-risultati,
# cartella orari/), se è nel formato che il codice legge. Senza, Pianifica usa solo lefrecce: una build di prova esce lo
# stesso, con un avviso; una di «Rilascio» si ferma, anche se l'orario ha più di dieci giorni.
# Uso: orario-pubblicato.sh <file-di-destinazione>   (serve GH_TOKEN)
set -uo pipefail
DEST="$1"
ATTESO="$(grep -o 'FORMATO = "MTO[0-9]*"' shared/src/commonMain/kotlin/it/miotreno/core/orario/Orario.kt | grep -o 'MTO[0-9]*')"
manca() {
  if [ "${GITHUB_WORKFLOW:-}" = "Rilascio" ]; then echo "::error::$1"; exit 1; fi
  echo "::warning::$1"
}
mkdir -p "$(dirname "$DEST")"
if gh api -H "Accept: application/vnd.github.raw" "repos/$GITHUB_REPOSITORY/contents/orari/orario.bin?ref=ci-risultati" > "$DEST.tmp" 2>/dev/null \
   && [ "$(head -c 4 "$DEST.tmp")" = "$ATTESO" ]; then
  mv "$DEST.tmp" "$DEST"
  echo "Orario sul telefono: $(wc -c < "$DEST" | tr -d ' ') byte, formato $ATTESO"
  FATTO="$(gh api "repos/$GITHUB_REPOSITORY/commits?sha=ci-risultati&path=orari/orario.bin&per_page=1" -q '.[0].commit.committer.date' 2>/dev/null || true)"
  GIORNI="$(python3 -I -c 'import sys,datetime as d; print((d.datetime.now(d.timezone.utc)-d.datetime.fromisoformat(sys.argv[1].replace("Z","+00:00"))).days)' "$FATTO" 2>/dev/null || echo 99)"
  [ "$GIORNI" -le 10 ] || manca "L'orario sul telefono è di $GIORNI giorni fa: guarda il workflow «Orari ufficiali»"
else
  rm -f "$DEST.tmp" "$DEST"
  manca "Orario sul telefono non disponibile nel formato $ATTESO: lancia il workflow «Orari ufficiali»"
fi
