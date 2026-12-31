# 20 000 channels in 80 groups and a guide of 3 000 channels, as a large provider gives them.
import datetime as d,os
N_=int(os.environ.get('N','20000'))
U='http://10.0.2.2:8000/'; N=['Первый канал','Россия 1 HD','Матч ТВ','ТНТ4 HD','Discovery Channel','Eurosport 2','Звезда','Кинохит']
with open('big.m3u','w',encoding='utf8') as f:
    f.write(f'#EXTM3U url-tvg="{U}big.xml"\n')
    for i in range(N_): f.write(f'#EXTINF:-1 tvg-id="c{i}" tvg-logo="{U}logo/{i}.png" group-title="Группа {i%80:02d}",{N[i%8]} {i+1}\n{U}live/{i}.ts\n')
t0=d.datetime.utcnow().replace(minute=0,second=0,microsecond=0)-d.timedelta(hours=12); s=lambda t:t.strftime('%Y%m%d%H%M%S +0000')
with open('big.xml','w',encoding='utf8') as f:
    f.write('<?xml version="1.0" encoding="UTF-8"?><tv>')
    for i in range(3000): f.write(f'<channel id="c{i}"><display-name>{N[i%8]} {i+1}</display-name></channel>\n')
    for i in range(3000):
        for j in range(60): a=t0+d.timedelta(minutes=48*j); f.write(f'<programme start="{s(a)}" stop="{s(a+d.timedelta(minutes=48))}" channel="c{i}"><title>Передача {j} на канале {i}</title><desc>Подробное описание передачи: о чём она и кто в ней участвует, номер {i*60+j}.</desc><category>Кино</category></programme>\n')
    f.write('</tv>')
