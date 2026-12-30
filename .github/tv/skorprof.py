# Where the main thread's time goes in every step: sampled traces, read with the mapping of the same apk.
import struct,collections
from skorost import *
def names(v):
    m={}; c=None; o=None
    for l in open(f'a/{v}.map',encoding='utf8'):
        if l.startswith('#'): continue
        if not l.startswith(' '):
            o,_,c=l.strip().rstrip(':').partition(' -> ')
        else:
            q=re.match(r'\s+(?:\d+:\d+:)?\S+ ([\w.$<>-]+)\(.*?\)(?::\d+)*(?::\d+)? -> (\S+)',l)
            if q:
                n=q[1] if '.' in q[1] else o+'.'+q[1]; m.setdefault((c,q[2]),n)
    k={}
    for l in open(f'a/{v}.map',encoding='utf8'):
        if not l.startswith((' ','#')): o,_,c=l.strip().rstrip(':').partition(' -> '); k[c]=o
    return m,k
def report(f,M,title,out):
    b=open(f,'rb').read(); e=b.index(b'*end\n')+5; head=b[:e].decode('utf8','replace'); meth={}; th={}; sec=''
    for l in head.split('\n'):
        if l.startswith('*'): sec=l[1:]; continue
        if sec=='threads' and '\t' in l: i,n=l.split('\t',1); th[int(i)]=n
        if sec=='methods' and l.startswith('0x'): c=l.split('\t'); meth[int(c[0],16)]=(c[1].replace('/','.'),c[2])
    d=b[e:]; ver,off=struct.unpack_from('<HH',d,4)[0:2]; rs=struct.unpack_from('<H',d,16)[0] if ver>=3 else 14; main=next((i for i,n in th.items() if n=='main'),1)
    st=collections.defaultdict(list); last={}; own=collections.Counter(); inc=collections.Counter(); per=collections.Counter()
    for p in range(off,len(d)-rs+1,rs):
        t,mid,cpu=struct.unpack_from('<HII',d,p); a=mid&3; mid&=~3
        if t in last:
            dt=(cpu-last[t])&0xffffffff
            if dt<2_000_000:
                per[th.get(t,t)]+=dt
                if t==main and st[t]:
                    own[st[t][-1]]+=dt
                    for x in set(st[t]): inc[x]+=dt
        last[t]=cpu
        if a==0: st[t].append(mid)
        elif st[t]:
            while st[t] and st[t].pop()!=mid: pass
    m,k=M; print('busy',[(a,b//1000) for a,b in per.most_common(4)])
    def nm(x): c,n=meth.get(x,('?','?')); return m.get((c,n),k.get(c,c)+'.'+n)
    print('=====',title,'threads ms',[(a,b//1000) for a,b in per.most_common(9)],file=out)
    print('-- own',file=out); [print(f'{v/1000:8.1f} {nm(x)}',file=out) for x,v in own.most_common(35)]
    print('-- with callees, app and compose',file=out); s=0
    for x,v in inc.most_common(1500):
        n=nm(x)
        if ('own.owntv' in n) and s<70: s+=1; print(f'{v/1000:8.1f} {n}',file=out)
    out.flush()
def prof(v,M,title,act,secs=1):
    f='/data/local/tmp/t.trace'; sh(f'rm -f {f}; am profile start --sampling 1000 {P} {f}'); time.sleep(1); act(); time.sleep(secs); sh(f'am profile stop {P}'); time.sleep(5); adb('pull',f,'t.trace')
    os.system(f'cp t.trace out/{title.replace(" ","-")}.trace')
    try: report('t.trace',M,title,open('out/prof.txt','a',encoding='utf8'))
    except Exception as e: say('trace',title,repr(e))
def go(v):
    M=names(v); adb('uninstall',P); adb('install',f'a/{v}.apk'); fresh('http://10.0.2.2:8000/big.m3u'); time.sleep(150); sh(f'cmd package compile -m speed-profile -f {P}')
    sh(f'am force-stop {P}'); time.sleep(2); c=sh(f'cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {P} | tail -1').strip(); f='/data/local/tmp/s.trace'
    sh(f'am start -W --start-profiler {f} --sampling 1000 -n {c}'); time.sleep(8); sh(f'am profile stop {P}'); time.sleep(5); adb('pull',f,'t.trace'); os.system('cp t.trace out/start.trace'); part(lambda:report('t.trace',M,'cold start',open('out/prof.txt','a',encoding='utf8')))
    start(); key(20,20); hold(108,4); prof(v,M,'list held',lambda:hold(103,5)); prof(v,M,'list steps',lambda:key(*[20,20,20,19,19,19]*2,wait=.3)); prof(v,M,'left and right',lambda:key(21,22,21,22,21,22,wait=1))
    key(21,wait=2); key(20,wait=1); prof(v,M,'category opened',lambda:key(23),2); key(21,wait=2); prof(v,M,'menu opened',lambda:key(21,wait=1.5)); prof(v,M,'menu steps',lambda:key(20,20,19,19,20,20,19,19,wait=.4)); key(22,22)
    store('live_keys','OK=GUIDE'); full(); prof(v,M,'guide opened',lambda:key(23),3); prof(v,M,'guide held',lambda:hold(108,5)); key(4,wait=2)
if __name__=='__main__': pass
