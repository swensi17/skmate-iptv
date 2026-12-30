sudo mkdir -p /etc/opt/chrome/policies/managed; echo '{"HttpsUpgradesEnabled":false,"HttpsOnlyMode":"disallowed","HttpAllowlist":["skmate.uz"]}' | sudo tee /etc/opt/chrome/policies/managed/p.json
D=$1; shift; node proba/srv.mjs $PWD/$D & 
google-chrome --version; xvfb-run -a google-chrome --remote-debugging-port=9561 --user-data-dir=/tmp/chr --no-first-run --no-sandbox --lang=ru-RU --autoplay-policy=no-user-gesture-required --mute-audio --window-size=1920,1080 --hide-scrollbars --disable-site-isolation-trials --disable-features=IsolateOrigins,site-per-process,HttpsUpgrades,HttpsFirstBalancedMode,HttpsFirstBalancedModeAutoEnable about:blank >/tmp/chr.log 2>&1 &
sleep 8; for f in "$@"; do echo "=== $f"; timeout 170 node proba/${f/+/ } 2>&1 | cut -c1-700; done; exit 0
