#!/usr/bin/env bash
# Mette gli orari dove li cercano le app installate: un ramo solo per i dati, con una cartella per formato.
# Uso: pubblica-dati.sh <ramo> <formato> <cartella-con-i-file>   (serve GH_TOKEN)
# Se un giorno il formato cambia, la cartella di quello vecchio resta: chi non ha aggiornato l'app continua a trovarlo.
# Il ramo ha un commit solo, sostituito ogni volta, così il repository non cresce.
set -euo pipefail
RAMO="$1"; FORMATO="$2"; SORGENTE="$(cd "$3" && pwd)"
[[ "$RAMO" =~ ^dati-[a-z]+$ && "$FORMATO" =~ ^MT[A-Z][0-9]+$ ]] || { echo "::error::ramo o formato non valido"; exit 1; }
URL="https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git"
LAVORO="$(mktemp -d)"
cd "$LAVORO"
git init -q -b "$RAMO"
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
# Solo «2» vuol dire che il ramo non c'è: con un altro errore ci si ferma, o le cartelle degli altri formati andrebbero perse.
STATO=0; git ls-remote --exit-code --heads "$URL" "$RAMO" > /dev/null 2>&1 || STATO=$?
if [ "$STATO" = 0 ]; then
  git fetch -q --depth 1 "$URL" "$RAMO"
  git archive FETCH_HEAD | tar x
elif [ "$STATO" != 2 ]; then
  echo "::error::il ramo $RAMO non si legge (errore $STATO): non pubblico"; exit 1
fi
rm -rf "./$FORMATO"
mkdir -p "$FORMATO"
cp -R "$SORGENTE"/. "$FORMATO"/
cp "$GITHUB_WORKSPACE/LICENZE-DATI.md" .
cat > LEGGIMI.md <<TESTO
# Dati di Mio Treno

Orari pubblicati dalle aziende di trasporto, ridotti per l'app Mio Treno. Le fonti e le licenze sono in LICENZE-DATI.md.
Una cartella per formato: ogni versione dell'app legge la sua.
TESTO
git add -A
git commit -qm "Dati $FORMATO, $(date -u '+%Y-%m-%d')"
git push -qf "$URL" "$RAMO"
echo "Dati $FORMATO sul ramo $RAMO: $(du -sh "$FORMATO" | cut -f1)"
