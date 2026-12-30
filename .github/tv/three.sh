# One job: before, after, and after on a weak TV.
bad=0; SM=$(ls -d $ANDROID_HOME/cmdline-tools/*/bin | tail -1); IMG="system-images;android-28;google_apis;x86_64"; export PATH=$PATH:$ANDROID_HOME/platform-tools
yes | $SM/sdkmanager emulator platform-tools "$IMG" > /dev/null; mkdir -p $ANDROID_AVD_HOME
for run in do:do:4096 posle:posle:4096 posle-lite:posle:2048; do
  IFS=: read -r TV apk mem <<< "$run"; export TV; mkdir -p f; cp apk/$apk.apk f/new.apk; rm -rf out
  echo no | $SM/avdmanager create avd -n tv -k "$IMG" --force
  printf 'hw.lcd.width=1920\nhw.lcd.height=1080\nhw.lcd.density=320\nhw.keyboard=yes\nhw.dPad=yes\nhw.ramSize=%s\nhw.cpu.ncore=4\n' $mem >> $ANDROID_AVD_HOME/tv.avd/config.ini
  nohup $ANDROID_HOME/emulator/emulator -avd tv -memory $mem -cores 4 -no-window -no-audio -no-boot-anim -no-snapshot -writable-system -gpu swiftshader_indirect > emu.log 2>&1 &
  E=$!; bash .github/tv/r23.sh ploskiy || bad=1; mkdir -p all; cp -r out all/$TV; timeout 30 adb emu kill; sleep 5; kill -9 $E 2>/dev/null; sleep 5
done; exit $bad
