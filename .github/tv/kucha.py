# Two heap dumps of one process, early and late: which chains of owners hold more than before. No values are printed, only class and field names.
import sys,struct,re,array
from collections import defaultdict,deque
SZ={4:1,5:2,6:4,7:8,8:1,9:2,10:4,11:8}
def names(path):
    C={};F={}
    try: L=open(path,encoding='utf8')
    except OSError: return C,F
    cur=None
    for l in L:
        if l[0]=='#' or not l.strip(): continue
        if l[0]!=' ':
            m=re.match(r'(\S+) -> (\S+):',l)
            if m: cur=m[2]; C[cur]=m[1]
        elif '(' not in l:
            m=re.match(r'\s+\S+ (\S+) -> (\S+)',l)
            if m and cur: F[(cur,m[2])]=m[1]
    return C,F
def load(path,C,F):
    b=open(path,'rb').read(); p=b.index(0)+1; I=struct.unpack_from('>I',b,p)[0]; p+=12; N=len(b)
    q=(lambda o:struct.unpack_from('>I',b,o)[0]) if I==4 else (lambda o:struct.unpack_from('>Q',b,o)[0]); u4=lambda o:struct.unpack_from('>I',b,o)[0]; u2=lambda o:struct.unpack_from('>H',b,o)[0]
    S={};cn={};cls={};roots=[];obj={};stat={}
    size=lambda t:I if t==2 else SZ[t]
    segs=[]
    while p<N:
        t=b[p]; n=u4(p+5); p+=9
        if t==1: S[q(p)]=b[p+I:p+n].decode('utf8','replace')
        elif t==2: cn[q(p+4)]=q(p+8+I)
        elif t in(0x0c,0x1c): segs.append((p,p+n))
        p+=n
    R={0xff:0,1:I,2:8,3:8,4:4,5:0,6:4,7:0,8:8,0x89:0,0x8a:0,0x8b:0,0x8c:0,0x8d:0,0x8e:8,0x90:0}; WEAK={0x8c,0x90}
    for p,e in segs:
        while p<e:
            t=b[p]; p+=1
            if t in R:
                if t not in WEAK: roots.append(q(p))
                p+=I+R[t]
            elif t==0xfe: p+=4+I
            elif t==0x20:
                c=q(p); sup=q(p+I+4); p+=I+4+I*6+4
                n=u2(p); p+=2
                for _ in range(n): p+=2; ty=b[p]; p+=1+size(ty)
                n=u2(p); p+=2; st=[]
                for _ in range(n):
                    f=q(p); ty=b[p+I]; p+=I+1
                    if ty==2: st.append((f,q(p)))
                    p+=size(ty)
                n=u2(p); p+=2; fl=[]
                for _ in range(n): fl.append((q(p),b[p+I])); p+=I+1
                cls[c]=(sup,fl); stat[c]=st
            elif t==0x21: o=q(p); c=q(p+I+4); n=u4(p+2*I+4); p+=2*I+8; obj[o]=(0,c,p,n); p+=n
            elif t==0x22: o=q(p); n=u4(p+I+4); c=q(p+I+8); p+=2*I+8; obj[o]=(1,c,p,n); p+=n*I
            elif t==0x23: o=q(p); n=u4(p+I+4); ty=b[p+I+8]; p+=I+9; obj[o]=(2,ty,p,n); p+=n*size(ty)
            elif t==0xc3: p+=I+9
            else: raise SystemExit(f'tag {t:x} at {p}')
    raw=lambda c:S.get(cn.get(c,0),'?').replace('/','.')
    def nice(r):
        k=''
        while r.startswith('['): r=r[1:]; k+='[]'
        if k and r.startswith('L'): r=r[1:].rstrip(';')
        while r.endswith('[]'): r=r[:-2]; k+='[]'
        return C.get(r,r)+k
    lay={}
    def layout(c):
        if c in lay: return lay[c]
        out=[];o=0;x=c;isref=False
        while x in cls:
            rn=raw(x); isref|=rn=='java.lang.ref.Reference'
            for f,ty in cls[x][1]:
                fn=S.get(f,'?')
                if ty==2: out.append((o,F.get((rn,fn),fn)))
                o+=size(ty)
            x=cls[x][0]
        name=nice(raw(c))
        if isref: out=[z for z in out if z[1]!='referent']
        lay[c]=(name,out); return lay[c]
    PR={4:'boolean[]',5:'char[]',6:'float[]',7:'double[]',8:'byte[]',9:'short[]',10:'int[]',11:'long[]'}
    def info(o):
        if o in cls: return 'class '+nice(raw(o)),64,[(S.get(f,'?'),v) for f,v in stat[o]]
        k,c,p,n=obj[o]
        if k==0: nm,l=layout(c); return nm,n+8,[(fn,q(p+off)) for off,fn in l]
        if k==1: return nice(raw(c)),n*I+12,[('[]',q(p+i*I)) for i in range(n)]
        return PR[c],n*size(c)+12,[]
    # Breadth first from the roots; every object is counted to the owner it was reached through.
    par={};order=[];nm={};sz={};D=deque()
    for r in roots:
        if r not in par and (r in obj or r in cls): par[r]=(0,'root'); D.append(r)
    while D:
        o=D.popleft(); order.append(o); a,s,refs=info(o); nm[o]=a; sz[o]=s
        for f,v in refs:
            if v and v not in par and (v in obj or v in cls): par[v]=(o,f); D.append(v)
    hist=defaultdict(lambda:[0,0])
    for o in order: h=hist[nm[o]]; h[0]+=1; h[1]+=sz[o]
    ret=dict(sz); sig={}
    for o in reversed(order):
        a=par[o][0]
        if a: ret[a]+=ret[o]
    P=defaultdict(lambda:[0,0])
    for o in order:
        a,f=par[o]; s=(sig[a]+' > '+f+':' if a else '')+nm[o]
        if s.count(' > ')>24: s='…'+s[-900:]
        s=re.sub(r'( > (?:next|prev|left|right|parent|tail|head):[^>]+?)(?:\1)+',r'\1*',s); sig[o]=s; P[s][0]+=1; P[s][1]+=ret[o]
    return hist,P,sum(sz.values()),len(order)
def main(a,b,m):
    C,F=names(m); h1,p1,t1,n1=load(a,C,F); h2,p2,t2,n2=load(b,C,F)
    print(f'живого: {t1/1e6:.1f} -> {t2/1e6:.1f} МБ, объектов {n1} -> {n2}')
    print('\nКЛАССЫ, выросли'); 
    for k in sorted(h2,key=lambda k:h1.get(k,[0,0])[1]-h2[k][1])[:35]: x=h1.get(k,[0,0]); y=h2[k]; print(f'{(y[1]-x[1])/1e3:9.0f} КБ  {x[0]:>7} -> {y[0]:<7} {k}')
    print('\nКТО ДЕРЖИТ, выросли'); 
    for k in sorted(p2,key=lambda k:p1.get(k,[0,0])[1]-p2[k][1])[:70]: x=p1.get(k,[0,0]); y=p2[k]; print(f'{(y[1]-x[1])/1e3:9.0f} КБ  {x[0]:>6} -> {y[0]:<6} {k[-620:]}')
if __name__=='__main__': main(*sys.argv[1:4])
