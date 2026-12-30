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
# Un file del ramo ci-risultati, fino a tre volte: un intoppo di rete non deve lasciare l'app senza orario.
prendi() {
  for attesa in 5 15 0; do
    gh api -H "Accept: application/vnd.github.raw" "repos/$GITHUB_REPOSITORY/contents/$1?ref=ci-risultati" > "$2" 2>/dev/null && return 0
    sleep "$attesa"
  done
  return 1
}
mkdir -p "$(dirname "$DEST")"
if prendi orari/orario.bin "$DEST.tmp" \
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

# Accanto all'orario, le linee vere con le gallerie e i panorami (workflow «Linee e panorami»). Senza, «Dal finestrino» non si vede: un avviso basta.
LINEE="$(dirname "$DEST")/linee.bin"
LINEE_ATTESE="$(grep -o 'FORMATO = "MTL[0-9]*"' shared/src/commonMain/kotlin/it/miotreno/core/linee/Linee.kt | grep -o 'MTL[0-9]*')"
if prendi linee/linee.bin "$LINEE.tmp" \
   && [ "$(head -c 4 "$LINEE.tmp")" = "$LINEE_ATTESE" ]; then
  mv "$LINEE.tmp" "$LINEE"
  echo "Linee e panorami: $(wc -c < "$LINEE" | tr -d ' ') byte, formato $LINEE_ATTESE"
else
  rm -f "$LINEE.tmp" "$LINEE"
  echo "::warning::Linee e panorami non disponibili nel formato $LINEE_ATTESE: lancia il workflow «Linee e panorami»"
fi
