# Wacht tot het nagebootste horloge klaar is met opstarten: daarna komt de wijzerplaat naar voren, over de app heen.
last=""
same=0
for i in $(seq 1 40); do
  now=$(adb shell dumpsys activity activities | grep -m1 -oE "topResumedActivity=.*" | tr -d '\r')
  echo "$i $now"
  if [ -n "$now" ] && [ "$now" = "$last" ]; then same=$((same + 1)); else same=0; fi
  last=$now
  # Een minuut lang hetzelfde scherm.
  [ $same -ge 12 ] && break
  sleep 5
done
adb shell input keyevent KEYCODE_WAKEUP
