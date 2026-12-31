# A start with the daily refresh due: python3 obnova.py <variants> <apks>. One imported base is put back before every run.
# fresh: nothing due. stale: playlist and guide 25 hours old, the server has a new day. same: 25 hours old, the server's files are the old ones.
# link: the mark of the guide's links is gone. ROUND turns the order of the apks. Every run also starts a second time, as it is.
from osnova import *
import shutil,sqlite3,perf
DD=f'/data/data/{P}'; TAR='/data/local/tmp/base.tar'; LOGS=open('out/steps.txt','a',encoding='utf8'); ROUND=int(os.environ.get('ROUND','0')); GUIDE=os.environ.get('GUIDE')
def own(f): o=sh(f'stat -c %U:%G {DD}'); sh(f'chown -R {o} {f}; restorecon -R {f}')
def base():
    sh(f'am force-stop {P}'); time.sleep(3); say('base',sh(f'cd {DD} && ls -a && tar cf {TAR} --exclude=./lib --exclude=./code_cache . ; ls -l {TAR}')[-300:])
def back():
    sh(f'am force-stop {P}'); time.sleep(2); sh(f'cd {DD} && ls -A | grep -v "^lib$" | while read f; do rm -rf "$f"; done; tar xf {TAR}'); own(DD)
def pull():
    # The base as python sees it, its journal taken in.
    shutil.rmtree('db',ignore_errors=True); os.makedirs('db')
    for s in ('','-wal','-shm'): adb('pull',f'{DD}/databases/owntv.db{s}','db/')
    return sqlite3.connect('db/owntv.db')
def age(hours=25):
    c=pull(); say('sources',c.execute('select id,name,lastSyncAt from sources').fetchall()); c.execute('update sources set lastSyncAt=lastSyncAt-?',(hours*3600000,)); c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close()
    sh(f'rm -f {DD}/databases/owntv.db-wal {DD}/databases/owntv.db-shm'); adb('push','db/owntv.db',f'{DD}/databases/owntv.db'); own(f'{DD}/databases')
    f=f'{DD}/files/datastore/owntv_epg_sources.preferences_pb'; b=adb('exec-out',f'cat {f}',out=True); n=re.findall(rb'"at":(\d{13})',b); say('guides',n)
    for x in n: b=b.replace(b'"at":'+x,b'"at":'+str(int(x)-hours*3600000).encode())
    open('e.pb','wb').write(b); adb('push','e.pb',f); own(f)
def unlink():
    f=f'{DD}/files/datastore/owntv_settings.preferences_pb'; b=adb('exec-out',f'cat {f}',out=True); k=b'guide_autolink_key'; i=b.find(k); say('mark',b[i:i+80])
    if i>0: b=b[:i]+b'guide_autolink_gone'[:len(k)]+b[i+len(k):]; open('e.pb','wb').write(b); adb('push','e.pb',f); own(f)
def files(n):
    for x in ('m3u','xml'): shutil.copy(f'w/big{n}.{x}',f'w/big.{x}')
def asked(t0): return [f'{x[1]}@{float(x[0])-t0:.0f}' for x in re.findall(r'^([\d.]+) agent (/big\.\S+)',open('w/srv.log',encoding='utf8',errors='replace').read(),re.M) if float(x[0])>=t0]
def list_till(t):
    n=0
    while time.time()<t-9:
        n+=1; taps([DOWN if n%2 else UP]*6,.3); hold(DOWN if n%2 else UP,3); time.sleep(1.5)
    time.sleep(max(0,t-time.time()))
class Window:
    def __init__(s,v,var,name): s.k=(v,var,name); s.a=threads(); s.t=time.time(); fresh0(); sh('logcat -G 16M'); s.m=sh('date +%s.%3N')
    def end(s,**more):
        r=minus(threads(),s.a); r['secs']=round(time.time()-s.t); r['box']=BOX; r.update(gfx()); l=sh(f"logcat -d -v epoch -T {s.m} | grep -aE 'GC freed|Skipped [0-9]+|EpgSync|CatalogSync|SourceRepository|GuideAuto|OwnTVPerf|EPG |M3U |AutoRefresh'"); r.update(collector(l)); r['skipped']=sum(map(int,re.findall(r'Skipped (\d+)',l))); r.update(more); rec(*s.k,json.dumps(r,ensure_ascii=False)); print('##',*s.k,'\n'+l[:20000],file=LOGS,flush=True)
def launch(v,var):
    sh('logcat -c'); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {launcher()}')); rec(v,var,'first frame, ms',m and m[1])
def heap():
    # What the runtime itself counted: every collection, the short ones too.
    p=pid(); sh(f'rm -rf /data/anr/*; kill -3 {p}'); time.sleep(4); t=sh('cat /data/anr/* 2>/dev/null'); g=lambda q:(re.search(q,t) or [0,'?'])[1]; m=sh(f'dumpsys meminfo {P}'); n=lambda q:int((re.search(q,m) or [0,'-1024'])[1])//1024
    return {'gc count':g(r'Total GC count: (\d+)'),'gc time':g(r'Total GC time: (\S+)'),'gc blocking':g(r'Total blocking GC time: (\S+)'),'allocated':g(r'Total bytes allocated (\S+)'),'pss':n(r'TOTAL[: ]+(\d+)'),'java':n(r'Java Heap: +(\d+)')}
def guide_state(v,var):
    c=pull(); q=lambda s,*a:c.execute(s,a).fetchone(); now=int(time.time()*1000); H=3600000
    r={'programmes ahead':q('select count(*) from epg_programmes where stopMs>?',now)[0],'channels now':q('select count(distinct epgChannelId) from epg_programmes where startMs<=? and stopMs>?',now,now)[0],'channels in 20 h':q('select count(distinct epgChannelId) from epg_programmes where startMs<=? and stopMs>?',now+20*H,now+20*H)[0],'channels in 40 h':q('select count(distinct epgChannelId) from epg_programmes where startMs<=? and stopMs>?',now+40*H,now+40*H)[0],
       'replaced titles':q("select count(*) from epg_programmes where title like 'Замена%' and stopMs>?",now)[0],'last, h':round((q('select max(stopMs) from epg_programmes')[0]-now)/H,1),'channels':q('select count(*) from channels')[0],'new names':q("select count(*) from channels where name like '%новый'")[0],'playlist age, min':round((now-(q('select max(lastSyncAt) from sources')[0] or 0))/60000,1)}
    b=adb('exec-out',f'cat {DD}/files/datastore/owntv_epg_sources.preferences_pb',out=True); r['guide age, min']=[round((now-int(x))/60000,1) for x in re.findall(rb'"at":(\d{13})',b)]; c.close(); rec(v,var,'guide',json.dumps(r,ensure_ascii=False)); return r
def keep_log(v,var):
    p=pid(); o=sh(f'logcat -d --pid={p}' if p else 'logcat -d'); open(f'out/app-{v}-{var}-{ROUND}.txt','w',encoding='utf8').write(o); [say('app',v,var,x[:260]) for x in re.findall(r'[^\n]*(?:file unchanged|parse end|quiet-refresh|sync finished|sync joined|puts itself off|linked \d+ channels|sync failed|incremental sync)[^\n]*',o)[-24:]]
def run(v,var):
    say('==',v,var,'install',adb('install','-r','-d',f'a/{v}.apk')); sh(f'cmd package compile -m speed-profile -f {P}'); files('1'); back()
    if var in('stale','same','again'): age()
    if var=='again':
        # One whole refresh by this very build first: only then it knows the files it has read.
        sh(f'am force-stop {P}'); t0=time.time(); launch(v,'first refresh'); q=0
        while time.time()-t0<560 and q<3: a=threads()['all']; time.sleep(5); q=q+1 if threads()['all']-a<400 and len(asked(t0))>1 else 0
        rec(v,var,'first refresh, s',round(time.time()-t0),asked(t0)); keep_log(v,var+'-first'); guide_state(v,var+' first'); sh(f'am force-stop {P}'); time.sleep(3); age()
    if var=='stale': files('2')
    if var=='link': unlink()
    for again in range(2 if var in('fresh','link') else 1):
        tag=var+(' second start' if again else ''); sh(f'am force-stop {P}'); time.sleep(4); t0=time.time(); launch(v,tag); w=Window(v,tag,'0-120 s, list'); w.a.clear(); time.sleep(8); on_list(v,tag); again or snap(f'{v}-{var}-{ROUND}-list'); list_till(t0+120); w.end(asked=asked(t0),**heap())
    if var in('stale','same','again'):
        rec(v,var,'on a channel',on_list(v,tag)); key(23,wait=2); key(23,wait=2); time.sleep(max(0,t0+150-time.time())); snap(f'{v}-{var}-{ROUND}-video'); w=Window(v,var,'150-330 s, channel'); x=video(t0+330-time.time()); w.end(asked=asked(t0),**x,**heap())
        key(4,wait=2); on_list(v,tag); snap(f'{v}-{var}-{ROUND}-after'); w=Window(v,var,'330-480 s, list again'); list_till(t0+480); w.end(asked=asked(t0),**heap())
        # The rest of the work, if there is any left: till five seconds pass quietly.
        w=Window(v,var,'480 s and on, till quiet'); q=0
        for i in range(50):
            a=threads()['all']; time.sleep(5); q=q+1 if threads()['all']-a<400 else 0
            if q>3: break
        w.end(asked=asked(t0),**heap()); rec(v,var,'whole cpu, ms',threads()['all'])
    keep_log(v,var); guide_state(v,var); crash(v)
def on_list(v,tag):
    # The keys must go to the channels: the cursor may still stand on a button above them.
    for i in range(6):
        f=str(dec26.focused())
        if 'Передача' in f: return True
        key(20,wait=1)
    say('NOT ON LIST',v,tag,f[:200]); return False
def prof(v):
    # Where the refresh spends the processor. The app is compiled with names of functions left in it.
    say('==',v,'prof','install',adb('install','-r','-d',f'a/{v}.apk')); say(sh(f'cmd package compile -m speed -f {P}')); sh('ls -l /data/app/*skmate*/oat/x86_64; getprop dalvik.vm.dex2oat-flags'); files('1'); back(); age(); files('2'); sh(f'am force-stop {P}'); time.sleep(4); t0=time.time(); launch(v,'prof')
    def quiet(most):
        # Till the guide is stored and eight seconds pass quietly.
        q=0; t=time.time()
        while time.time()-t<most and q<2: a=threads()['all']; time.sleep(4); q=q+1 if threads()['all']-a<300 and len(asked(t0))>1 else 0
    sh('cat /proc/$(pidof '+P+')/task/*/comm | sort | uniq -c')
    if v.startswith('p'): perf.whole(v,'refresh after the start',lambda:quiet(330))
    else:
        time.sleep(15); on_list(v,'prof'); key(23,wait=2); key(23,wait=2); time.sleep(max(0,t0+200-time.time())); snap(f'{v}-prof-video'); key(4,wait=2); perf.whole(v,'refresh after the channel',lambda:quiet(330))
    rec(v,'prof','asked',asked(t0)); keep_log(v,'prof'); crash(v)
def seconds_to_still(tag):
    # Pictures one after another from the press on; when the last one is reached, the guide is there.
    sh('mkdir -p /data/local/tmp/g; rm -f /data/local/tmp/g/*'); sh(one(OK,1)+one(OK,0)+'for i in 0 1 2 3 4 5 6 7 8 9 a b c d e f g h i j k l; do cat /proc/uptime >> /data/local/tmp/g/t; screencap /data/local/tmp/g/$i.raw; done'); os.system('rm -rf g; mkdir g'); adb('pull','/data/local/tmp/g','g/'); import numpy as np,glob
    f=sorted(glob.glob('g/g/*.raw')); t=[float(l.split()[0]) for l in open('g/g/t')]; a=[np.fromfile(x,np.uint8)[12:].reshape(-1)[::16].astype(int) for x in f]; z=a[-1]; d=[float((abs(x-z)>24).mean()) if len(x)==len(z) else 1 for x in a]
    n=next((i for i in range(len(d)) if max(d[i:])<.004),len(d)-1); return {'ms':round((t[n]-t[0])*1000),'shots':len(f),'differs':[round(x,3) for x in d[:12]]}
def guide(v,n):
    say('install',adb('install','-r','-d',f'a/{v}.apk')); sh(f'cmd package compile -m speed-profile -f {P}'); files('1'); back(); store('live_keys','OK=GUIDE')
    for i in range(3):
        sh(f'am force-stop {P}'); time.sleep(3); launch(v,'guide'); time.sleep(25); key(20,wait=3); key(23,wait=6); a=threads(); fresh0(); r=seconds_to_still('g'); r.update(minus(threads(),a)); r.update(gfx()); r['log']=re.findall(r'OwnTVPerf\s*:\s*(.*guide.*)',sh('logcat -d'))[-4:]; i==0 and snap(f'{v}-guide-{n}'); rec(v,'guide','first opening',json.dumps(r,ensure_ascii=False)); key(4,wait=3); r=seconds_to_still('g'); rec(v,'guide','second opening',json.dumps(r,ensure_ascii=False)); key(4,wait=2)
    crash(v)
if __name__=='__main__':
    variants=sys.argv[1].split(','); names=sys.argv[2].split(','); first=os.environ.get('BASE') or names[0]; still(True); os.makedirs('out',exist_ok=True); os.system('cd w && cp big.m3u big1.m3u && cp big.xml big1.xml && python3 ../.github/tv/big2.py')
    say('install',adb('install',f'a/{first}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); sh('logcat -c'); dec26.fresh('http://10.0.2.2:8000/big.m3u'); dec26.see('^(Ваши каналы|Все каналы)[|]',240)
    for i in range(60):
        l=sh("logcat -d | grep -aE 'EPG channel prune|EPG analyze|EPG prune|linked [0-9]+ channels'")
        if 'linked' in l: break
        time.sleep(5)
    say('import',l[-600:]); time.sleep(60); still(False); snap('begin'); base()
    if 'prof' in variants: perf.ready()
    names=names[ROUND%len(names):]+names[:ROUND%len(names)]
    for var in variants:
        for v in names: part(lambda:guide(v,ROUND) if var=='guide' else prof(v) if var=='prof' else run(v,var))
