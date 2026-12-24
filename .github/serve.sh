mkdir -p w/s; cd w
python3 - <<'P'
n=["Первый канал","Россия 1 HD","Матч ТВ","ТНТ4 HD"]
open("pl.m3u","w").write("#EXTM3U\n"+"".join(f'#EXTINF:-1 tvg-id="c{i}" group-title="{"Общие" if i<20 else "Спорт"}",{n[i%4]} {i+1}\nhttp://10.0.2.2:8000/s/live.m3u8?c={i}\n' for i in range(40)))
P
nohup ffmpeg -loglevel error -re -f lavfi -i testsrc2=size=1280x720:rate=25 -f lavfi -i sine=440 -c:v libx264 -preset ultrafast -profile:v baseline -g 50 -b:v 1500k -c:a aac -f hls -hls_time 2 -hls_list_size 8 -hls_flags delete_segments s/live.m3u8 > ff.log 2>&1 &
nohup python3 -m http.server 8000 > srv.log 2>&1 &
sleep 8; ls s
