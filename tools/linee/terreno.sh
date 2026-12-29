#!/usr/bin/env bash
# Il modello del terreno Copernicus GLO-90 (una casella ogni 90 metri, con case e alberi), un file per grado: serve a sapere se dal treno il mare, un lago
# o un castello si vedono davvero o se c'è una collina davanti. Le quote sono in decimetri più mille: mille giusti è il mare. Uso: terreno.sh <cartella-di-uscita>
set -euo pipefail
USCITA="$1"
TMP="$(mktemp -d)"
mkdir -p "$USCITA"
prendi() {
  local lat="$1" lon="$2"
  local nome
  nome="Copernicus_DSM_COG_30_N$(printf %02d "$lat")_00_E$(printf %03d "$lon")_00_DEM"
  local codice
  codice="$(curl -sS --retry 4 --max-time 180 -o "$TMP/$nome.tif" -w '%{http_code}' "https://copernicus-dem-90m.s3.amazonaws.com/$nome/$nome.tif" || true)"
  # In mare aperto il pezzo non c'è.
  if [ "$codice" = 404 ] || [ "$codice" = 403 ]; then rm -f "$TMP/$nome.tif"; return 0; fi
  [ "$codice" = 200 ] || { echo "::error::terreno $lat $lon: $codice"; return 1; }
  gdal_translate -q -ot UInt16 -scale -100 6000 0 61000 -of ENVI -outsize 1200 1200 "$TMP/$nome.tif" "$TMP/$nome.raw"
  gzip -9 -c "$TMP/$nome.raw" > "$USCITA/N${lat}E${lon}.u16.gz"
  rm -f "$TMP/$nome".*
}
for lat in $(seq 35 47); do for lon in $(seq 6 18); do prendi "$lat" "$lon"; done; done
echo "terreno: $(ls "$USCITA" | wc -l) pezzi, $(du -sh "$USCITA" | cut -f1)"
[ "$(ls "$USCITA" | wc -l)" -ge 60 ]
