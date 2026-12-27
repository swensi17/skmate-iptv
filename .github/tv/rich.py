# A playlist with everything a screen can show: guide, archive, films and series with posters, long names and texts.
import time,zlib,struct,datetime as d
def png(name,w,h,c):
    raw=b''.join(b'\0'+bytes(sum(([(c[0]+x)%256,(c[1]+y)%256,c[2]] for x in range(w)),[])) for y in range(h))
    ch=lambda t,b: struct.pack('>I',len(b))+t+b+struct.pack('>I',zlib.crc32(t+b))
    open(name,'wb').write(b'\x89PNG\r\n\x1a\n'+ch(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+ch(b'IDAT',zlib.compress(raw))+ch(b'IEND',b''))
for i in range(6): png(f'p{i}.png',200,300,(i*40,90,200-i*30)); png(f'l{i}.png',160,90,(200-i*30,i*40,90))
U='http://10.0.2.2:8000/'; L='Очень длинное название, которое не помещается в одну строку списка каналов целиком'
g=['Общие','Спорт','Кино и сериалы','Детские','Музыка','Новости','Познавательные','Региональные каналы всей страны','UHD 4K','Радио','Природа','Хобби']
o=[f'#EXTM3U url-tvg="{U}guide.xml"']
for i in range(240):
    n=f'{L} {i}' if i%7==3 else ['Первый канал','Россия 1 HD','Матч ТВ','ТНТ4 HD'][i%4]+f' {i+1}'
    o+=[f'#EXTINF:-1 tvg-id="c{i}" tvg-logo="{U}l{i%6}.png" group-title="{g[i%12]}" catchup="default" catchup-days="3" catchup-source="{U}live/{i}.ts?utc=${{start}}",{n}',f'{U}live/{i}.ts']
for i in range(80): o+=[f'#EXTINF:-1 tvg-logo="{U}p{i%6}.png" group-title="Фильмы {i%5}",{"Большое кино о путешествии "+L if i%6==2 else "Фильм"} {i} (20{i%25:02d})',f'{U}movie/{i}.mp4']
for s in range(24):
    for e in range(12): o+=[f'#EXTINF:-1 tvg-logo="{U}p{s%6}.png" group-title="Сериалы {s%3}",Сериал {s} S01E{e+1:02d}',f'{U}series/{s}/{e}.mp4']
open('rich.m3u','w',encoding='utf8').write('\n'.join(o))
t0=d.datetime.utcfromtimestamp(time.time()).replace(minute=0,second=0,microsecond=0)-d.timedelta(days=1)
T='Подробное описание передачи: о чём она, кто в ней участвует и почему её стоит посмотреть сегодня вечером всей семьёй. '
x=['<?xml version="1.0" encoding="UTF-8"?><tv>']+[f'<channel id="c{i}"><display-name>c{i}</display-name></channel>' for i in range(240)]
f=lambda t: t.strftime('%Y%m%d%H%M%S +0000')
for i in range(240):
    for j in range(72):
        a=t0+d.timedelta(minutes=40*j); x.append(f'<programme start="{f(a)}" stop="{f(a+d.timedelta(minutes=40))}" channel="c{i}"><title>{"Передача с длинным названием, которое занимает две строки" if j%5==1 else "Новости"} {j}</title><desc>{T*(1+j%9)}</desc><category>Кино</category></programme>')
open('guide.xml','w',encoding='utf8').write('\n'.join(x+['</tv>']))
