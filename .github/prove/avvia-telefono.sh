#!/usr/bin/env bash
# Prepara il telefono virtuale (in italiano, senza animazioni) e ci usa l'app.
# Uso: avvia-telefono.sh <app.apk> <cartella-uscita> <completa|breve>
set -uo pipefail
QUI="$(cd "$(dirname "$0")" && pwd)"
adb root > /dev/null 2>&1 || true
adb wait-for-device
adb shell 'setprop persist.sys.locale it-IT; stop; sleep 2; start'
sleep 5
for _ in $(seq 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && adb shell pm path android > /dev/null 2>&1 && break
  sleep 3
done
sleep 15
adb shell 'settings put global auto_time_zone 0; cmd alarm set-timezone Europe/Rome || service call alarm 3 s16 Europe/Rome' > /dev/null 2>&1 || true
adb shell date
adb shell 'settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; settings put secure show_ime_with_hard_keyboard 0; input keyevent 82; input keyevent 4'
python3 -I "$QUI/telefono.py" "$1" "$2" "$3"
