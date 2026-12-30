#!/bin/bash
# Draait de tiktest op de nagebootste telefoon, en sluit de app daarna hard af om te zien of de ronde bewaard is.
set -eu
APP=nl.golfgps.app
adb install -g phone/build/outputs/apk/debug/phone-debug.apk
adb install phone/build/outputs/apk/androidTest/debug/phone-debug-androidTest.apk
adb logcat -c
# De maat van veel Samsungs: smal en hoog, met de drie knoppen van Android onderin.
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 30 ]; then
  adb shell wm size 1080x2340
  adb shell wm density 480
  adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
  sleep 5
fi
mkdir -p shots

failed=0
# De test zonder gps eerst: een ronde van een eerdere test zou al een plek hebben.
for name in measuresFromTheTeeWithoutGps setUpBagHandicapAndPins playARound useTheMap otherCoursesAndNextHole measuresShots strokesFromTheWatch leaveARoundOpen; do
  adb shell am instrument -w -e class "nl.golfgps.phone.PlayTest#$name" "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee uitkomst.txt
  grep -q "OK (1 test)" uitkomst.txt || { failed=1; echo "MISLUKT $name"; adb exec-out screencap -p > "shots/fout-$name.png"; }
  adb shell am force-stop $APP
done

# Een nieuw proces: alles moet van de opslag komen.
adb shell am instrument -w -e class nl.golfgps.phone.ReopenTest "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee uitkomst.txt
grep -q "OK (1 test)" uitkomst.txt || { failed=1; echo "MISLUKT na afsluiten"; }

# Nog een keer, nu met de gps van de nagebootste telefoon zelf, vlak bij de green van hole 6.
while true; do adb emu geo fix 5.405653 51.495807 > /dev/null; sleep 1; done &
trap "kill $!" EXIT
adb shell am start -W -n $APP/nl.golfgps.phone.MainActivity
sleep 10
adb exec-out screencap -p > shots/heropend.png
adb exec-out run-as $APP tar c files/shots | tar x --strip-components=2 -C shots
adb logcat -d -s AndroidRuntime:E | tail -60
exit $failed
