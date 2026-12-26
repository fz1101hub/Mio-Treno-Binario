#!/usr/bin/env bash
# GitHub spegne i lavori a orario di un repository dove nessuno scrive da 60 giorni: riaccenderli azzera il conto.
# Uso: tieni-acceso.sh <file del workflow>…   (serve GH_TOKEN con «actions: write»)
for f in "$@"; do
  gh api -X PUT "repos/$GITHUB_REPOSITORY/actions/workflows/$f/enable" --silent && echo "$f resta acceso" || echo "::warning::$f: non riesco a tenerlo acceso"
done
