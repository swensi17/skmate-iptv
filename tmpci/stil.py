# stil.py <копия> [база]: замечания ktlint, которых не было в базе (сдвиг строк не считается), с --fix обновляет baseline; затем detekt
import subprocess,sys,json,os,collections,re
R=os.path.abspath(sys.argv[1]); fix='--fix' in sys.argv; T=os.path.expanduser('~/tools/lint')
os.chdir(R); BL='config/lint/ktlint-baseline.xml'
import xml.etree.ElementTree as ET
out=subprocess.run(['java','-Xmx1g','-jar',T+'/ktlint','--reporter=json','app/src/**/*.kt','baselineprofile/src/**/*.kt'],capture_output=True,text=True,encoding='utf8').stdout; i=re.search(r'^\[\s*(\{|\])',out,re.M).start()
d=json.loads(out[i:]); base=subprocess.run(['git','merge-base','HEAD','origin/main'],capture_output=True,text=True).stdout.strip(); A=[x for x in sys.argv[2:] if not x.startswith('--')]; base=A[0] if A else base
if base.startswith('03e65ad6') and os.path.exists(os.path.dirname(os.path.abspath(__file__))+'/baza.txt') and not A: base=open(os.path.dirname(os.path.abspath(__file__))+'/baza.txt').read().strip()
old=ET.fromstring(subprocess.run(['git','show',f'{base}:{BL}'],capture_output=True).stdout); O=collections.Counter()
for f in old.iter('file'):
    n=f.get('name').replace('\\','/'); s=subprocess.run(['git','show',f'{base}:{n}'],capture_output=True).stdout.decode('utf8','replace').split('\n')
    for e in f: 
        l=int(e.get('line'))-1; O[(n,e.get('source'),s[l].strip() if l<len(s) else '')]+=1
new=[]; keep=collections.OrderedDict()
for f in sorted(d,key=lambda f:f['file'].replace('\\','/')):
    n=os.path.relpath(f['file'],R).replace('\\','/'); s=open(n,encoding='utf8').read().split('\n')
    for e in f['errors']:
        k=(n,e['rule'],s[e['line']-1].strip() if e['line']<=len(s) else '')
        if O[k]>0: O[k]-=1; keep.setdefault(n,[]).append(e)
        else: new.append((n,e['line'],e['rule'],e['message'],k[2][:120]))
print('старых',sum(map(len,keep.values())),'новых',len(new))
for x in new: print(*x)
if fix:
    o='<?xml version="1.0" encoding="utf-8"?>\n<baseline version="1.0">\n'
    for n,es in keep.items(): o+=f'    <file name="{n}">\n'+''.join(f'        <error line="{e["line"]}" column="{e["column"]}" source="{e["rule"]}" />\n' for e in es)+'    </file>\n'
    open(BL,'w',encoding='utf8',newline='\n').write(o+'</baseline>\n')
p=subprocess.run(['java','-Xmx1g','-jar',T+'/detekt.jar','--input','app/src/main/java,app/src/test','--baseline','config/lint/detekt-baseline.xml','--build-upon-default-config'],capture_output=True,text=True,encoding='utf8')
print('detekt',p.returncode); print('\n'.join(l for l in p.stdout.split('\n') if '.kt:' in l)[-3500:])
