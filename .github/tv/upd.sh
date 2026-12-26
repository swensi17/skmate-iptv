set -u; P=uz.skmate.iptv; V=$1; mkdir -p out up
if [ $V = new ]; then OLD=f/new.apk; FROM=2.9.20; TO=2.9.21; cp f/next.apk up/$TO.apk; else gh release download $V -R $GITHUB_REPOSITORY -p '*x86_64.apk' -O up/old.apk; OLD=up/old.apk; FROM=${V#v}; TO=2.9.20; cp f/new.apk up/$TO.apk; fi
cd up; openssl req -x509 -newkey rsa:2048 -nodes -days 3 -subj /CN=proverka -keyout ca.key -out ca.crt 2>/dev/null; openssl req -newkey rsa:2048 -nodes -subj /CN=github.com -keyout s.key -out s.csr 2>/dev/null
printf 'subjectAltName=DNS:github.com,DNS:api.github.com\nextendedKeyUsage=serverAuth\n' > e; openssl x509 -req -in s.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 2 -extfile e -out s.crt 2>/dev/null; H=$(openssl x509 -subject_hash_old -noout -in ca.crt); cp ca.crt $H.0; cd ..
sudo ss -ltnp | grep :443; sudo fuser -k 443/tcp; sleep 2; sudo python3 .github/tv/hub.py > up/hub.log 2>&1 &
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15
adb root; sleep 4; adb wait-for-device; adb remount; adb push up/$H.0 /system/etc/security/cacerts/; adb shell chmod 644 /system/etc/security/cacerts/$H.0; adb shell 'echo "10.0.2.2 github.com api.github.com" >> /system/etc/hosts; tail -2 /system/etc/hosts'
adb shell stop; adb shell start; sleep 45; adb root; sleep 3; adb wait-for-device; adb logcat -G 8M; adb shell settings put secure show_ime_with_hard_keyboard 0; adb shell wm density 285
timeout 4500 python3 .github/tv/upd.py $OLD $FROM $TO ${2:-}; cp up/hub.log out/; tail -1 out/upd.txt; grep -q 'failed: none' out/upd.txt
