#!/usr/bin/env bash
# Installa Mio Treno su un orologio Wear OS virtuale, lo apre, lo tocca un po' e guarda che non si chiuda.
# Uso: avvia-orologio.sh <app.apk> <cartella-uscita>
set -uo pipefail
APP=it.miotreno.app
mkdir -p "$2"
adb install -r "$1" || exit 1
adb logcat -c
adb shell am start -W -n "$APP/it.miotreno.wear.MainActivity"
sleep 8
adb exec-out screencap -p > "$2/orologio-1.png"
adb shell input swipe 200 300 200 80 300
sleep 2
adb exec-out screencap -p > "$2/orologio-2.png"
adb shell monkey -p "$APP" -s 3 --throttle 80 --pct-syskeys 0 --pct-anyevent 0 600 | tail -3
sleep 2
adb exec-out screencap -p > "$2/orologio-3.png"
GUAI="$(adb logcat -d -b crash,main,system -v brief | grep -A 14 -E "FATAL EXCEPTION|ANR in $APP" | grep -B2 -A12 "$APP" | head -60)"
{ echo "### Orologio virtuale"; echo; if [ -n "$GUAI" ]; then echo '```'; echo "$GUAI"; echo '```'; else echo "Si apre e non si chiude da sola."; fi; } > "$2/esito.md"
[ -z "$GUAI" ]
