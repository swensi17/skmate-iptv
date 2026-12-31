C=(x 0x203040 0x402030 0x304020 0x403020 0x204030 0x302040 0x204040 0x404020 0x402040 0x303030 0x203838 0x382038)
for i in $(seq 12); do ffmpeg -v error -f lavfi -i color=${C[$i]}:s=640x360:r=25:d=60 -f lavfi -i "sine=f=300:d=60" -c:v libx264 -preset ultrafast -g 50 -b:v 200k -c:a aac -f mpegts srv/m$i.ts
 ffmpeg -v error -stream_loop 19 -i srv/m$i.ts -c copy -f mpegts srv/k$i.ts; rm srv/m$i.ts; done
