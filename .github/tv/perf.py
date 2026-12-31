# The main thread's time by function, by simpleperf: 1000 samples a second with whole stacks, names from the mapping of the same apk.
import glob
from osnova import *
NDK=sorted(glob.glob(os.environ.get('ANDROID_HOME','')+'/ndk/*/simpleperf'))[-1:]; TOOL='/data/local/tmp/simpleperf'; SUM=collections.defaultdict(list)
def ready():
    # Before the apk is compiled: the names of the compiled code stay in it.
    say('ndk',NDK); adb('push',NDK[0]+'/bin/android/x86_64/simpleperf',TOOL); sh(f'chmod 755 {TOOL}; setprop security.perf_harden 0; setprop dalvik.vm.dex2oat-flags --generate-mini-debug-info; echo 0 > /proc/sys/kernel/perf_event_paranoid; echo 100 > /proc/sys/kernel/perf_cpu_time_max_percent; echo 4000 > /proc/sys/kernel/perf_event_max_sample_rate'); say(sh(f'{TOOL} list sw'))
OURS=re.compile(r'tv\.own\.')
HOME={}
def home(path):
    # R8 moves functions into other classes; the report then names the class they were moved to and one letter.
    if path not in HOME:
        d=HOME[path]={}; c=''
        for l in open(path,encoding='utf8',errors='replace'):
            if l[0] not in ' #': c=l.split(' -> ')[0]
            elif c.startswith('tv.own.') and ' -> ' in l:
                m=re.match(r'\s+(?:\d+:\d+:)?\S+ (tv\.own\.[\w.$]+)\(.*\)\S* -> ([\w$]+)$',l.rstrip())
                if m: d.setdefault(c+'.'+m[2],m[1])
    return HOME[path]
def named(path,n): return home(path).get(n.replace(' [DEDUPED]',''),n) if n.startswith('tv.own.') and '$$' not in n else n
def stacks(v):
    r=subprocess.run(['python3',NDK[0]+'/report_sample.py','-i','perf.data','--proguard-mapping-file',f'a/{v}.map'],capture_output=True,text=True,errors='replace'); r.stderr and say(r.stderr[-600:]); out=[]; cur=None
    for l in r.stdout.splitlines():
        if l and not l[0].isspace(): cur=[]; out.append(cur)
        elif l.strip() and cur is not None: m=re.match(r'\s+[0-9a-f]+ (.*) \((.*)\)$',l); m and cur.append((named(f'a/{v}.map',re.sub(r'\+0x[0-9a-f]+$','',m[1])),m[2]))
    return [s for s in out if s]
def prof(v,title,act,secs=1.0):
    p=pid(); q=subprocess.Popen(['adb','shell',f'{TOOL} record -t {p} -e cpu-clock -f 1000 --call-graph dwarf,16384 --duration 60 -o /data/local/tmp/perf.data'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT); time.sleep(2); a=threads(); act(); time.sleep(secs); b=threads(); sh('pkill -2 simpleperf'); o=q.communicate(timeout=90)[0].decode('utf8','replace'); adb('pull','/data/local/tmp/perf.data','.'); s=stacks(v); own=collections.Counter(); inc=collections.Counter(); first=collections.Counter()
    for x in s:
        n=[a for a,_ in x]; own[n[0]]+=1
        for f in set(n): inc[f]+=1
        # Whose work it is: the nearest function of the app up the stack.
        first[next((f for f in n if OURS.search(f)),'(Android, Compose alone)')]+=1
    with open('out/perf.txt','a',encoding='utf8') as f:
        print('=====',v,title,'samples(ms)',len(s),'main cpu',b['main']-a['main'],'|',o[-160:].replace('\n',' '),file=f)
        for t,c,k in (('own',own,25),('nearest of the app',first,25),('with callees, app',collections.Counter({k:n for k,n in inc.items() if OURS.search(k)}),45),('with callees, all',inc,45)):
            print('--',t,file=f); [print(f'{n:7d} {k}',file=f) for k,n in c.most_common(k)]
    rec(v,'prof',title,json.dumps({'ms':len(s),'main cpu':b['main']-a['main'],'top':first.most_common(6)},ensure_ascii=False)); os.system(f'gzip -c perf.data > "out/{title.replace(" ","-")}.perf.gz"')
STAGE=[('подбор каналов',r'GuideAutoLink|AutoLink|GuideMatch'),('разбор плейлиста',r'M3u|Playlist'),('запись в базу',r'_Impl|Dao|androidx\.room|sqlite'),('разбор гида',r'Xml|Epg.*Pars|GZIP|Inflat'),('обновление гида, прочее',r'Epg|Guide'),('обновление списка, прочее',r'Sync|SourceRepository|Import')]
def heads():
    r=subprocess.run(['python3',NDK[0]+'/report_sample.py','-i','perf.data','--proguard-mapping-file',M_],capture_output=True,text=True,errors='replace'); cur=None
    for l in r.stdout.splitlines():
        if l and not l[0].isspace():
            if cur and cur[1]: yield cur
            cur=(re.sub(r'\s+\d+(/\d+)?\s.*','',l).split('\t')[0].strip(),[])
        elif l.strip() and cur: m=re.match(r'\s+[0-9a-f]+ (.*) \((.*)\)$',l); m and cur[1].append((named(M_,re.sub(r'\+0x[0-9a-f]+$','',m[1])),m[2]))
    if cur and cur[1]: yield cur
def kind(n): return 'main' if n.startswith(('uz.skmate','z.skmate')) else 'сборка мусора' if re.match('HeapTask|Finalizer|ReferenceQ',n) else 'отрисовка' if n.startswith('Render') else 'jit' if n.startswith('Jit') else 'работа' if re.match('quiet-refresh|DefaultDisp|arch_disk|pool|WM|Okio|fh6|OkHttp|Thread',n) else 'другое'
def whole(v,title,act):
    # The whole process, 200 samples a second of each thread that runs.
    global M_; M_=f'a/{v}.map'; p=pid(); q=subprocess.Popen(['adb','shell',f'{TOOL} record -p {p} -e cpu-clock -f 200 --call-graph dwarf,16384 --duration 400 -o /data/local/tmp/perf.data'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT); time.sleep(2); a=threads(); act(); b=threads(); sh('pkill -2 simpleperf'); o=q.communicate(timeout=300)[0].decode('utf8','replace'); adb('pull','/data/local/tmp/perf.data','.')
    th=collections.Counter(); st=collections.Counter(); near=collections.defaultdict(collections.Counter); inc=collections.defaultdict(collections.Counter); own=collections.defaultdict(collections.Counter); n=0
    for name,x in heads():
        k=kind(name); th[k,name if k!='работа' else '']+=1; n+=1; f=[a for a,_ in x]; own[k][f[0]+'  '+x[0][1].rsplit('/',1)[-1]]+=1; near[k][next((g for g in f if OURS.search(g)),'(нет функции приложения)')]+=1
        for g in set(f): inc[k][g]+=1
        if k=='работа':
            j='\n'.join(f)+'\n'+'\n'.join(b for _,b in x); s=next((s for s,p in STAGE if re.search(p,j)),'прочее'); st[s]+=1; own['работа: '+s][f[0]+'  '+x[0][1].rsplit('/',1)[-1]]+=1; near['работа: '+s][next((g for g in f if OURS.search(g)),'(нет)')]+=1; [inc['работа: '+s].update([g]) for g in set(f)]
    all_=b['all']-a['all']; ms=lambda c:round(c*all_/max(n,1))
    with open('out/whole.txt','a',encoding='utf8') as w:
        print('=====',v,title,'samples',n,'cpu ms',all_,'|',o[-300:].replace('\n',' '),file=w); print('-- threads, ms',*[f'{ms(c):8d} {k}' for k,c in th.most_common(40)],sep='\n',file=w); print('-- stages, ms',*[f'{ms(c):8d} {k}' for k,c in st.most_common()],sep='\n',file=w)
        for k in own:
            for t,c,m in (('own',own[k],25),('nearest of the app',near[k],25),('with callees',inc[k],50)): print('--',k,t,*[f'{ms(q):8d} {g}' for g,q in c.most_common(m)],sep='\n',file=w)
    lib=collections.Counter(b.rsplit('/',1)[-1] for _,x in heads() for b in {b for _,b in x}); print('-- libraries in the stacks',*[f'{ms(c):8d} {k}' for k,c in lib.most_common(30)],sep='\n',file=open('out/whole.txt','a',encoding='utf8')); clock=sum(1 for _,x in heads() if any(re.search('clock_gettime|gettimeofday',a) for a,_ in x)); print('-- reading the clock, ms',ms(clock),file=open('out/whole.txt','a',encoding='utf8'))
    with open('out/stacks.txt','a',encoding='utf8') as w:
        c=collections.Counter(';'.join(a[:80]+'@'+b.rsplit('/',1)[-1][:20] for a,b in x[:28]) for _,x in heads() if kind(_)=='работа'); [print(ms(q),s,file=w) for s,q in c.most_common(150)]
    rec(v,'whole',title,json.dumps({'cpu ms':all_,'samples':n,'stages':{k:ms(c) for k,c in st.items()}},ensure_ascii=False)); os.system(f'gzip -c perf.data > "out/{v}-{title.replace(" ","-")}.perf.gz"')
