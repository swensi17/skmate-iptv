# Минута эфира с ровным расходом; куски со своими метками, как на стыках у поставщиков.
E="-c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 700k -maxrate 700k -bufsize 700k -pix_fmt yuv420p -c:a aac -b:a 96k -muxrate 1200k -f mpegts"
piece(){ ffmpeg -loglevel error -f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=f=300 -t $2 $E -output_ts_offset $3 $4 $5 srv/$1.ts; }
piece a 60 0; piece b 60 3600; piece c 60 7200; piece d 60 10800
piece p1 60 0; piece p2 60 60 -mpegts_start_pid 0x200; piece p3 60 120 -mpegts_start_pid 0x300; piece p4 60 180 -mpegts_start_pid 0x400
piece long 420 0
ffmpeg -loglevel error -f lavfi -i testsrc2=s=640x360:r=25 -f lavfi -i sine=f=300 -t 300 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 50 -c:a aac -movflags +faststart srv/v.mp4
