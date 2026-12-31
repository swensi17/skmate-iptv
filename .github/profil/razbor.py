# Разбор записи стеков Android: сколько процессорного времени главный поток провёл в каждом методе.
import sys,struct,re
from collections import defaultdict
def razbor(path,out=print,top=70):
    d=open(path,'rb').read(); e=d.index(b'*end\n')+5; head=d[:e].decode('utf8','replace'); b=d[e:]
    M={}; T={}; sec=''
    for l in head.splitlines():
        if l.startswith('*'): sec=l; continue
        if sec=='*threads': i,_,n=l.partition('\t'); T[int(i)]=n
        if sec=='*methods':
            p=l.split('\t'); M[int(p[0],16)]=p[1].split('.')[-1] if False else p[1]+'.'+p[2]
    ver,off=struct.unpack('<HH',b[4:8]); size=struct.unpack('<H',b[16:18])[0] if ver>=3 else (9 if ver==1 else 10)
    main=next(i for i,n in T.items() if n=='main'); st=[]; own=defaultdict(int); inc=defaultdict(int); last=None; total=0; deep=defaultdict(int)
    frames=0
    for i in range(off,len(b)-size+1,size):
        t,m=struct.unpack('<HI',b[i:i+6])
        if t!=main: continue
        c=struct.unpack('<I',b[i+6:i+10])[0]; a=m&3; m&=~3
        if last is not None and st:
            dt=max(0,c-last); own[st[-1]]+=dt; total+=dt
            for x in set(st): inc[x]+=dt
        last=c
        if a==0:
            st.append(m); frames+=M.get(m,'').endswith('Choreographer.doFrame')
        elif m in st:
            while st and st.pop()!=m: pass
    f=lambda D,k,flt=lambda n:True: [out(f'{v/1000:8.0f} мс {100*v/total:5.1f}%  {M.get(m,hex(m))}') for m,v in [x for x in sorted(D.items(),key=lambda x:-x[1]) if flt(M.get(x[0],''))][:k]]
    out(f'ВСЕГО главный поток {total/1000:.0f} мс, кадров {frames}'); out('--- с вложенными: приложение и загрузка картинок'); f(inc,top,lambda n: n.startswith(('tv.own','coil3')))
    out('--- с вложенными: всё'); f(inc,int(__import__("os").environ.get("N","130"))); out('--- сам метод'); f(own,60)
if __name__=='__main__': razbor(sys.argv[1])
