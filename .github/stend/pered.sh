set -e
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg fonts-dejavu-core >/dev/null
mkdir -p srv out
ffmpeg -loglevel error -f lavfi -i testsrc2=s=640x360:r=12 -f lavfi -i sine=f=300 -t 1500 -c:v libx264 -preset ultrafast -g 12 -pix_fmt yuv420p -c:a aac -b:a 32k -f mpegts srv/v.mp4
n=0; for c in 0xc0392b 0x2980b9 0x27ae60 0xf39c12; do ffmpeg -loglevel error -f lavfi -i color=$c:s=240x160 -frames:v 1 srv/l$n.png; n=$((n+1)); done
nohup python3 .github/stend/srv.py > out/server.txt 2>&1 &
sleep 2
