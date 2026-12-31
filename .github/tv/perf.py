# The main thread's time by function, by simpleperf: 1000 samples a second with whole stacks, names from the mapping of the same apk.
import glob
from osnova import *
NDK=sorted(glob.glob(os.environ.get('ANDROID_HOME','')+'/ndk/*/simpleperf'))[-1:]; TOOL='/data/local/tmp/simpleperf'; SUM=collections.defaultdict(list)
def ready():
    # Before the apk is compiled: the names of the compiled code stay in it.
    say('ndk',NDK); adb('push',NDK[0]+'/bin/android/x86_64/simpleperf',TOOL); sh(f'chmod 755 {TOOL}; setprop security.perf_harden 0; setprop dalvik.vm.dex2oat-flags --generate-mini-debug-info; echo 0 > /proc/sys/kernel/perf_event_paranoid; echo 100 > /proc/sys/kernel/perf_cpu_time_max_percent; echo 4000 > /proc/sys/kernel/perf_event_max_sample_rate'); say(sh(f'{TOOL} list sw'))
OURS=re.compile(r'tv\.own\.')
def stacks(v):
    r=subprocess.run(['python3',NDK[0]+'/report_sample.py','-i','perf.data','--proguard-mapping-file',f'a/{v}.map'],capture_output=True,text=True,errors='replace'); r.stderr and say(r.stderr[-600:]); out=[]; cur=None
    for l in r.stdout.splitlines():
        if l and not l[0].isspace(): cur=[]; out.append(cur)
        elif l.strip() and cur is not None: m=re.match(r'\s+[0-9a-f]+ (.*) \((.*)\)$',l); m and cur.append((re.sub(r'\+0x[0-9a-f]+$','',m[1]),m[2]))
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
