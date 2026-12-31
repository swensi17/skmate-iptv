set -e
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm
sudo apt-get update -qq; sudo apt-get install -y -qq ffmpeg fonts-dejavu-core >/dev/null
mkdir -p srv out
# Картинка движется только сверху: под кругом чёрное, и надпись видно по кадрам.
piece(){ ffmpeg -loglevel error -f lavfi -i color=black:s=$4:r=25 -f lavfi -i testsrc2=s=320x90:r=25 -f lavfi -i sine=f=300 -filter_complex '[0][1]overlay=40:10' -t $2 -c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 700k -maxrate 700k -bufsize 700k -pix_fmt yuv420p -c:a $5 -b:a 96k -muxrate 1200k -f mpegts -output_ts_offset $3 $6 $7 srv/$1.ts; }
piece dolgo 420 0 640x360 aac
piece a 30 0 640x360 aac; piece b 30 3600 640x360 aac; piece c 30 7200 640x360 aac
piece p1 30 0 640x360 aac; piece p2 30 30 640x360 aac -mpegts_start_pid 0x200; piece p3 30 60 640x360 aac -mpegts_start_pid 0x300; piece p4 30 90 640x360 aac -mpegts_start_pid 0x400
piece s1 30 0 640x360 aac; piece s2 30 30 960x540 mp2; piece s3 30 60 640x360 aac; piece s4 30 90 960x540 mp2
i=0; for c in 0xc0392b 0x2980b9 0x27ae60 0xf39c12; do ffmpeg -loglevel error -f lavfi -i color=$c:s=240x160 -frames:v 1 srv/l$i.png; i=$((i+1)); done
F=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
znak(){ ffmpeg -loglevel error -f lavfi -i "color=$2:s=400x260,format=rgba,drawtext=fontfile=$F:text=$4:fontsize=130:fontcolor=$3:x=(w-tw)/2:y=(h-th)/2" -frames:v 1 srv/$1.png; }
znak chern black@0 black TV1; znak bel black@0 white TV2; znak ramka white blue TV3; znak dlin black@0 orange LOGO
nohup python3 .github/obshaya/srv.py > out/server.txt 2>&1 &
sleep 2
