# One channel for twelve minutes, as a published build plays it: python3 efir.py <mode> <apk>
# The modes are in efir_srv.py; den: the daily refresh is due, the day's wait began earlier, and the whole line is LINK kbit/s.
from obnova import *
import urllib.request
MODE,V=sys.argv[1],sys.argv[2]; SECS=int(os.environ.get('SECS','720')); LINK=int(os.environ.get('LINK','0')); U='http://10.0.2.2:8100/'
def surface(): return [l for l in sh('dumpsys SurfaceFlinger --list').splitlines() if l.startswith('SurfaceView') and P in l]
def watch(secs):
    # Every frame's time on the screen; the last 128 are asked for every 1.5 s, which at 25 a second loses none.
    t=time.time(); got=set(); late=[t]
    while time.time()-t<secs:
        for n in surface():
            for l in sh(f"dumpsys SurfaceFlinger --latency '{n}'").splitlines()[1:]:
                x=l.split()
                if len(x)==3 and 0<int(x[1])<9e18: got.add(int(x[1]))
        late.append(time.time()); time.sleep(1.5)
    s=sorted(got); g=[((a-s[0])/1e9,(b-a)/1e6) for a,b in zip(s,s[1:])]; stops=[x for x in g if x[1]>=300]
    return {'frames':len(s),'secs':round((s[-1]-s[0])/1e9) if s else 0,'stops':len(stops),'stopped s':round(sum(x[1] for x in stops)/1000,1),'worst s':round(max([x[1] for x in g] or [0])/1000,1),'lost frames beside stops':sum(round(x[1]/40)-1 for x in g if 60<x[1]<300),'at':[[round(a),round(b/1000,1)] for a,b in stops][:40],'longest between looks':round(max(b-a for a,b in zip(late,late[1:])),1)}
def srv(t0): return [f'{float(x[0])-t0:.0f} {x[1]}' for x in re.findall(r'^([\d.]+) ((?:open|close|file|link)[^\n]*)',open('w/efir.log',encoding='utf8').read(),re.M) if float(x[0])>=t0 and '/m' not in x[1]]
os.makedirs('out',exist_ok=True); still(True); den=MODE=='den'
os.system('cd w && mkdir -p hls && ffmpeg -loglevel error -i long.ts -c copy -f hls -hls_time 6 -hls_list_size 0 -hls_segment_filename "hls/%d.ts" hls/l.m3u8')
if den: os.system("cd w && sed -i 's/10.0.2.2:8000/10.0.2.2:8100/g' big.m3u big.xml && cp big.m3u big1.m3u && cp big.xml big1.xml && python3 ../.github/tv/big2.py && sed -i 's/10.0.2.2:8000/10.0.2.2:8100/g' big2.m3u big2.xml; ls -l big*")
open('w/p.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="Общие",Канал {i}\n{U}p/{MODE}/{i}.{"m3u8" if MODE=="hls" else "ts"}\n' for i in range(1,4)))
subprocess.Popen('cd w && exec python3 ../.github/tv/efir_srv.py > efir.log 2>&1',shell=True); time.sleep(2)
say('install',adb('install',f'a/{V}.apk'),sh(f'dumpsys package {P} | grep -m2 version')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); sh(f'cmd package compile -m speed-profile -f {P}')
dec26.fresh(U+('big.m3u' if den else 'p.m3u')); say('in',dec26.see('^(Ваши каналы|Все каналы)[|]',240) is not None)
if den:
    for i in range(60):
        if 'linked' in sh("logcat -d | grep -aE 'linked [0-9]+ channels'"): break
        time.sleep(5)
    time.sleep(60); age(); files('2')
    # The wait for a quiet moment began at an earlier visit of the same day.
    ids=sorted({1,2,3}|{int(x) for x in re.findall(rb'"id":(-?\d+)',adb('exec-out',f'cat {DD}/files/datastore/owntv_epg_sources.preferences_pb',out=True))}); old=int(time.time()*1000)-int(os.environ.get('WAITED','60'))*60000
    put('refresh_waits',''.join(f'<long name="{k}-sync-source-{i}" value="{old}" />' for i in ids for k in('epg','catalog'))); say('waits',ids)
    LINK and urllib.request.urlopen(f'http://127.0.0.1:8100/link/{LINK}').read()
sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); t0=time.time(); launch(V,MODE); time.sleep(12); rec(V,MODE,'on list',on_list(V,MODE)); key(23,wait=3); key(23,wait=3); time.sleep(8); snap('begin'); a=threads(); tw=time.time()
r=watch(SECS); r['cpu']=minus(threads(),a); r['box']=BOX; r['from s']=round(tw-t0); r['server']=srv(t0)[:60]; r.update(heap()); rec(V,MODE,f'link {LINK}',json.dumps(r,ensure_ascii=False)); snap('end')
p=pid(); o=sh(f'logcat -d --pid={p}' if p else 'logcat -d'); open('out/app.txt','w',encoding='utf8').write(o)
for x in re.findall(r'[^\n]*(?:LivePreviewEngine|EpgSync|CatalogSync|auto refresh|AutoRefresh)[^\n]*',o)[:80]: say('app',x[:240])
say('surface',surface()); crash(V)
