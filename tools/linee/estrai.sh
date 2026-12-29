#!/usr/bin/env bash
# Prende da chi li pubblica i dati per linee.bin e ne tiene solo quello che serve: i binari e i laghi di OpenStreetMap (estratto di Geofabrik), i
# luoghi da vedere di Wikidata. Uso: estrai.sh <cartella-di-lavoro> <cartella-di-uscita>
set -euo pipefail
LAVORO="$1"
USCITA="$2"
QUI="$(cd "$(dirname "$0")" && pwd)"
AGENTE='MioTreno-linee/1.0 (app open source Mio Treno; https://github.com/fz1101hub/Mio-Treno-Binario)'
mkdir -p "$LAVORO" "$USCITA"

curl -fsSL --retry 3 --max-time 1500 -A "$AGENTE" -o "$LAVORO/italia.osm.pbf" https://download.geofabrik.de/europe/italy-latest.osm.pbf
osmium fileinfo "$LAVORO/italia.osm.pbf" | grep -E 'timestamp|Size' || true

osmium tags-filter --overwrite -o "$LAVORO/binari.osm.pbf" "$LAVORO/italia.osm.pbf" w/railway=rail,narrow_gauge,light_rail,subway,construction,disused
osmium cat --overwrite -f opl -o "$LAVORO/binari.opl" "$LAVORO/binari.osm.pbf"
python3 -I "$QUI/leggi_osm.py" binari "$LAVORO/binari.opl" "$USCITA/binari.json.gz"

osmium tags-filter --overwrite -o "$LAVORO/acqua.osm.pbf" "$LAVORO/italia.osm.pbf" wr/natural=water
osmium export --overwrite --geometry-types=polygon -f geojsonseq -x print_record_separator=false -o "$LAVORO/acqua.geojsonl" "$LAVORO/acqua.osm.pbf"
python3 -I "$QUI/leggi_osm.py" laghi "$LAVORO/acqua.geojsonl" "$USCITA/laghi.json.gz"
rm -f "$LAVORO/italia.osm.pbf"

python3 -I "$QUI/luoghi_wikidata.py" "$USCITA/luoghi.json"
ls -la "$USCITA"
