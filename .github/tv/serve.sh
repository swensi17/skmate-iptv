# Four live channels as an IPTV server sends them: MPEG-TS over plain HTTP, in real time, joined at any moment.
mkdir -p w; cd w
i=0; for c in "hue=h=0" "hue=h=90" "hue=h=180" "hue=h=270"; do
  ffmpeg -loglevel error -f lavfi -i testsrc2=size=1280x720:rate=25 -f lavfi -i sine=$((440+i*110)) -t 60 -vf "$c" -c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 2500k -maxrate 2500k -bufsize 2500k -c:a aac -f mpegts c$i.ts; i=$((i+1)); done
python3 - <<'P'
n=["Первый канал","Россия 1 HD","Матч ТВ","ТНТ4 HD"]
open("pl.m3u","w").write("#EXTM3U\n"+"".join(f'#EXTINF:-1 tvg-id="c{i}" group-title="{"Общие" if i<200 else "Спорт"}",{n[i%4]} {i+1}\nhttp://10.0.2.2:8000/live/{i}.ts\n' for i in range(600)))
P
python3 ../.github/tv/rich.py; { echo '#EXTM3U'; for i in $(seq 400 200 2200); do printf '#EXTINF:-1 group-title="A",Dud %s\nhttp://10.0.2.2:8000/dud/%s.ts\n' $i $i; done; } > dud.m3u; cp ../.github/tv/server.py .; nohup python3 server.py > srv.log 2>&1 &
sleep 2; ls -l
