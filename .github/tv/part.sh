# One part on one emulator: TV names it, MEM and CORES are the box, PART is the scenario.
export PATH=$PATH:$ANDROID_HOME/platform-tools; SM=$(ls -d $ANDROID_HOME/cmdline-tools/*/bin | tail -1); IMG="system-images;android-28;google_apis;x86_64"
yes | $SM/sdkmanager emulator platform-tools "$IMG" > /dev/null; mkdir -p $ANDROID_AVD_HOME out f
echo no | $SM/avdmanager create avd -n tv -k "$IMG" --force
printf 'hw.lcd.width=1920\nhw.lcd.height=1080\nhw.lcd.density=320\nhw.keyboard=yes\nhw.dPad=yes\nhw.ramSize=%s\nhw.cpu.ncore=%s\n' $MEM $CORES >> $ANDROID_AVD_HOME/tv.avd/config.ini
nohup $ANDROID_HOME/emulator/emulator -avd tv -memory $MEM -cores $CORES -no-window -no-audio -no-boot-anim -no-snapshot -writable-system -gpu swiftshader_indirect > emu.log 2>&1 &
cp apk/${APK:-posle}.apk f/new.apk; bash .github/tv/r23.sh $SCEN
