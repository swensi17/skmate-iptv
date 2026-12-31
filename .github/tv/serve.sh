# Four live channels as an IPTV server sends them: MPEG-TS over plain HTTP, in real time, joined at any moment.
mkdir -p w; cd w
i=0; for c in "hue=h=0" "hue=h=90" "hue=h=180" "hue=h=270"; do
  ffmpeg -loglevel error -f lavfi -i testsrc2=size=1280x720:rate=25 -f lavfi -i sine=$((440+i*110)) -t 60 -vf "$c" -c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 2500k -maxrate 2500k -bufsize 2500k -c:a aac -f mpegts c$i.ts; i=$((i+1)); done
python3 - <<'P'
n=["Первый канал","Россия 1 HD","Матч ТВ","ТНТ4 HD"]
open("pl.m3u","w").write("#EXTM3U\n"+"".join(f'#EXTINF:-1 tvg-id="c{i}" group-title="{"Общие" if i<200 else "Спорт"}",{n[i%4]} {i+1}\nhttp://10.0.2.2:8000/live/{i}.ts\n' for i in range(600)))
P
# The same minute with the clock going on for half an hour: a loop of c0.ts throws the clock back every 60 s, and a player stops there.
[ -n "${JUMP:-}" ] || ffmpeg -loglevel error -stream_loop 29 -i c0.ts -c copy -f mpegts long.ts
ffmpeg -loglevel error -f lavfi -i testsrc2=size=1280x720:rate=25 -f lavfi -i sine=440 -f lavfi -i sine=880 -t 60 -map 0:v -map 1:a -map 2:a -c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 2500k -maxrate 2500k -bufsize 2500k -c:a ac3 -ac 6 -b:a 448k -metadata:s:a:0 language=rus -metadata:s:a:1 language=rus -f mpegts two.ts
python3 - <<'P'
U='http://10.0.2.2:8000/'
ch=[f'#EXTINF:-1 group-title="Новости",Новости {i}\n{U}live/{i}.ts' for i in range(12)]
two=[f'#EXTINF:-1 group-title="Общие",Две дорожки\n{U}live/900.ts']
films=[f'#EXTINF:-1 group-title="Кино",Фильм {i}\n{U}movie/{i}.mp4' for i in range(9)]
eps=[f'#EXTINF:-1 group-title="Разное",Кухня S01E{i:02d}\n{U}video/k{i}.mkv' for i in range(1,8)]
open('mix.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+two+ch+films+eps)+'\n')
open('only.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+ch)+'\n')
P
ffmpeg -loglevel error -f lavfi -i testsrc2=size=640x360:rate=12 -f lavfi -i sine=440 -t 900 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 24 -b:v 300k -c:a aac -movflags +faststart film.mp4
python3 ../.github/tv/rich.py; { echo '#EXTM3U'; for i in $(seq 400 200 2200); do printf '#EXTINF:-1 group-title="A",Dud %s\nhttp://10.0.2.2:8000/dud/%s.ts\n' $i $i; done; } > dud.m3u; cp ../.github/tv/server.py .; nohup python3 server.py > srv.log 2>&1 &
sleep 2; ls -l
