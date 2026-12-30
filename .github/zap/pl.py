import datetime as d
o=['#EXTM3U url-tvg="http://10.0.2.2:8000/epg.xml"']
for i in range(1,5001): o+=[f'#EXTINF:-1 tvg-id="c{i}" tvg-logo="http://10.0.2.2:8000/l.png" group-title="Группа {i%40}" catchup="default" catchup-days="3",Канал {i}',f'http://10.0.2.2:8000/v.ts?{i}']
for i in range(1,801): o+=[f'#EXTINF:-1 group-title="Фильмы" tvg-logo="http://10.0.2.2:8000/l.png",Фильм {i} (2020)',f'http://10.0.2.2:8000/movie/{i}.mp4']
for i in range(1,301): o+=[f'#EXTINF:-1 group-title="Сериалы",Сериал {i//10} S01E{i%10+1:02d}',f'http://10.0.2.2:8000/series/{i}.mp4']
open('srv/pl.m3u','w').write('\n'.join(o)); now=d.datetime.utcnow().replace(minute=0,second=0); f=lambda t:t.strftime('%Y%m%d%H%M%S +0000')
x=['<tv>']+[f'<channel id="c{i}"><display-name>Канал {i}</display-name></channel>' for i in range(1,1001)]
x+=[f'<programme channel="c{i}" start="{f(now+d.timedelta(hours=h))}" stop="{f(now+d.timedelta(hours=h+1))}"><title>Передача {h}</title><desc>Описание</desc></programme>' for i in range(1,1001) for h in range(-24,24)]
open('srv/epg.xml','w').write('\n'.join(x+['</tv>']))
