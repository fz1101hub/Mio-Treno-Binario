#!/usr/bin/env bash
# Copia i file di una cartella sul ramo ci-risultati, in una sottocartella.
# Uso: pubblica-esito.sh <cartella-sorgente> <sottocartella-destinazione>
# Serve a leggere gli esiti della CI con un semplice git fetch.
set -euo pipefail

SORGENTE="$1"
DEST="$2"
RAMO="ci-risultati"
LAVORO="$(mktemp -d)"

git config --global user.name "github-actions[bot]"
git config --global user.email "41898282+github-actions[bot]@users.noreply.github.com"

URL="$(git config --get remote.origin.url)"

for tentativo in 1 2 3 4 5; do
  rm -rf "$LAVORO/ris"
  if git ls-remote --exit-code --heads origin "$RAMO" >/dev/null 2>&1; then
    git clone --quiet --depth 1 --branch "$RAMO" "$URL" "$LAVORO/ris"
  else
    git init --quiet "$LAVORO/ris"
    git -C "$LAVORO/ris" checkout --quiet --orphan "$RAMO"
    git -C "$LAVORO/ris" remote add origin "$URL"
  fi
  # usa le stesse credenziali di actions/checkout
  HEADER="$(git config --get-all http.https://github.com/.extraheader || true)"
  if [ -n "$HEADER" ]; then
    git -C "$LAVORO/ris" config http.https://github.com/.extraheader "$HEADER"
  fi
  rm -rf "$LAVORO/ris/$DEST"
  mkdir -p "$LAVORO/ris/$DEST"
  cp -R "$SORGENTE"/. "$LAVORO/ris/$DEST"/
  if [ "${GITHUB_WORKFLOW:-}" = "Rilascio" ]; then
    # Il ramo è pubblico: xcodebuild scrive il nome di chi firma, il Team ID e gli identificativi della chiave.
    find "$LAVORO/ris/$DEST" -type f -name '*.txt' -exec sed -i.originale -E \
      -e 's/(DEVELOPMENT_TEAM|DevelopmentTeam|teamID|TeamIdentifier)("?[ =:]+"?)[A-Z0-9]{10}/\1\2***/g' \
      -e 's/((Apple|iPhone|Mac) (Development|Distribution|Developer|Installer)): [^"]*/\1: ***/g' \
      -e 's/(-authenticationKey(ID|IssuerID|Path)) *[^ ]+/\1 ***/g' \
      -e 's/\(([A-Z0-9]{10})\)/(***)/g' {} +
    find "$LAVORO/ris/$DEST" -type f -name '*.originale' -delete
  fi
  {
    echo "commit: ${GITHUB_SHA:-?}"
    echo "workflow: ${GITHUB_WORKFLOW:-?} / job: ${GITHUB_JOB:-?}"
    echo "run: ${GITHUB_SERVER_URL:-}/${GITHUB_REPOSITORY:-}/actions/runs/${GITHUB_RUN_ID:-}"
    echo "data: $(date -u '+%Y-%m-%d %H:%M:%S UTC')"
  } > "$LAVORO/ris/$DEST/_info.txt"
  git -C "$LAVORO/ris" add -A
  if git -C "$LAVORO/ris" diff --cached --quiet; then
    echo "Niente da pubblicare"
    exit 0
  fi
  git -C "$LAVORO/ris" commit --quiet -m "Esito: $DEST (${GITHUB_SHA:0:7})"
  if git -C "$LAVORO/ris" push --quiet origin "HEAD:$RAMO"; then
    echo "Esito pubblicato su $RAMO/$DEST"
    exit 0
  fi
  echo "Push rifiutato, riprovo ($tentativo)"
  sleep $((tentativo * 3))
done
echo "Impossibile pubblicare l'esito" >&2
exit 1
