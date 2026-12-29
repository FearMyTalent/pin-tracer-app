#!/bin/bash
# Draait de tiktest op de nagebootste telefoon, en sluit de app daarna hard af om te zien of de ronde bewaard is.
set -eu
APP=nl.golfgps.app
adb install -g phone/build/outputs/apk/debug/phone-debug.apk
adb install phone/build/outputs/apk/androidTest/debug/phone-debug-androidTest.apk
adb logcat -c
mkdir -p shots

failed=0
for name in setUpBagHandicapAndPins playARound useTheMap otherCoursesAndNextHole strokesFromTheWatch leaveARoundOpen; do
  adb shell am instrument -w -e class "nl.golfgps.phone.PlayTest#$name" "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee uitkomst.txt
  grep -q "OK (1 test)" uitkomst.txt || { failed=1; echo "MISLUKT $name"; adb exec-out screencap -p > "shots/fout-$name.png"; }
  adb shell am force-stop $APP
done

# Nu met de gps van de nagebootste telefoon zelf, vlak bij de green van hole 6.
while true; do adb emu geo fix 5.405653 51.495807 > /dev/null; sleep 1; done &
trap "kill $!" EXIT
adb shell am start -W -n $APP/nl.golfgps.phone.MainActivity
sleep 10
adb exec-out screencap -p > shots/heropend.png
# Mislukt soms, omdat het scherm elke seconde verandert.
for poging in 1 2 3 4 5 6 7 8; do adb shell uiautomator dump /sdcard/scherm.xml | grep -q "dumped to" && break; sleep 1; done
adb pull /sdcard/scherm.xml scherm.xml || touch scherm.xml
for text in "Slagen: 7" "Vlag "; do
  if grep -q "$text" scherm.xml; then echo "NA AFSLUITEN AANWEZIG: $text"; else failed=1; echo "NA AFSLUITEN KWIJT: $text"; fi
done
adb exec-out run-as $APP tar c files/shots | tar x --strip-components=2 -C shots
adb logcat -d -s AndroidRuntime:E | tail -60
exit $failed
