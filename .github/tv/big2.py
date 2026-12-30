# A day later: the guide goes on for a day more, 300 titles are other ones, 100 channels have new names. bash: before obnova.py.
import re,datetime as d
o=open('big.m3u',encoding='utf8').read().split('\n'); k=0
for i,l in enumerate(o):
    if l.startswith('#EXTINF') and k<20000:
        if k%200==7: o[i]=l+' новый'
        k+=1
open('big2.m3u','w',encoding='utf8').write('\n'.join(o))
f='%Y%m%d%H%M%S +0000'; b=open('big.xml',encoding='utf8').read(); p=re.findall(r'<programme .*?</programme>',b); last=max(re.findall(r'stop="(\S+ \S+)"',b)); t=d.datetime.strptime(last,f).replace(tzinfo=None)
for i in range(0,300): p[i*61]=p[i*61].replace('<title>','<title>Замена: ')
new=[f'<programme start="{(t+d.timedelta(minutes=48*j)).strftime(f.replace("+0000",""))}+0000" stop="{(t+d.timedelta(minutes=48*j+48)).strftime(f.replace("+0000",""))}+0000" channel="c{i}"><title>Новый день {j} на канале {i}</title><desc>Подробное описание передачи: о чём она и кто в ней участвует, номер {i*30+j}.</desc><category>Кино</category></programme>' for i in range(3000) for j in range(30)]
open('big2.xml','w',encoding='utf8').write(b[:b.index('<programme ')]+'\n'.join(p+new)+'</tv>'); print('programmes',len(p),len(new))
