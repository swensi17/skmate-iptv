# Sampled stacks of the main thread, several recordings summed: what every method cost, alone and with what it calls.
import struct
from collections import Counter
class Stacks:
    def __init__(s): s.own=Counter(); s.inc=Counter(); s.total=0; s.n=0; s.runs=0; s.others=Counter(); s.deep={}; s.wall=Counter(); s.by={}
    def add(s,path):
        d=open(path,'rb').read(); e=d.index(b'*end\n')+5; b=d[e:]; M={}; T={}; sec=''
        for l in d[:e].decode('utf8','replace').splitlines():
            if l.startswith('*'): sec=l; continue
            if sec=='*threads': i,_,n=l.partition('\t'); T[int(i)]=n
            if sec=='*methods': p=l.split('\t'); M[int(p[0],16)]=p[1].replace('/','.')+'.'+p[2]
        ver,off=struct.unpack('<HH',b[4:8]); size=struct.unpack('<H',b[16:18])[0] if ver>=3 else 9 if ver==1 else 10
        main=next(i for i,n in T.items() if n=='main'); st=[]; last=None; lw=None; was={}; s.runs+=1
        for i in range(off,len(b)-size+1,size):
            t,m,c=struct.unpack('<HII',b[i:i+10]); 
            if t in was and t!=main and 0<c-was[t]<2_000_000: s.others[T.get(t,t)]+=c-was[t]
            was[t]=c
            if t!=main: continue
            a=m&3; m=M.get(m&~3,hex(m))
            if last is not None and st:
                dt=max(0,c-last); s.own[st[-1]]+=dt; s.total+=dt
                for x in set(st): s.inc[x]+=dt
                w=struct.unpack('<I',b[i+10:i+14])[0] if size>=14 else c; dw=max(0,w-lw) if lw is not None else 0
                for x in set(st): s.wall[x]+=dw
                if dt: q=s.by.setdefault(st[-1],Counter()); q[' < '.join(x.split('.')[-2]+'.'+x.split('.')[-1] for x in reversed(st[-9:-1]))]+=dt
                app=next((x for x in reversed(st) if x.startswith(('tv.own','coil3'))),'-'); s.deep[app]=s.deep.get(app,0)+dt
            last=c; lw=struct.unpack('<I',b[i+10:i+14])[0] if size>=14 else c
            if a==0: st.append(m); s.n+=m.endswith('Choreographer.doFrame')
            elif m in st:
                while st and st.pop()!=m: pass
    def write(s,path):
        k=1000*max(1,s.runs); f=lambda c,n,ok=lambda x:True: ''.join(f'{v/k:8.1f} ms {100*v/max(1,s.total):5.1f}%  {x}\n' for x,v in [y for y in c.most_common() if ok(y[0])][:n])
        open(path,'w',encoding='utf8').write(f'recordings {s.runs}, main thread {s.total/k:.0f} ms each, frames {s.n/max(1,s.runs):.1f}\n--- app, with callees\n'+f(s.inc,110,lambda x:x.startswith(('tv.own','coil3')))+'--- the last app method on the stack\n'+f(Counter(s.deep),50)+'--- everything, with callees\n'+f(s.inc,170)+'--- alone\n'+f(s.own,60)+'--- who calls the dearest\n'+''.join(f'{x}\n'+''.join(f'    {v/k:6.1f} {y}\n' for y,v in s.by[x].most_common(3)) for x,_ in s.own.most_common(14) if x in s.by)+'--- by the clock on the wall, waiting included\n'+''.join(f'{v/k:8.1f} ms  {x}\n' for x,v in [y for y in s.wall.most_common() if y[1]/k<1500][:150]))
