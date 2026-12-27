import subprocess,re,difflib
base='config/lint/ktlint-baseline.xml'
s=open(base,encoding='utf8',newline='').read()
for f in subprocess.check_output(['git','diff','--name-only','HEAD'],text=True).split():
    if not f.endswith('.kt') or f'<file name="{f}">' not in s: continue
    old=subprocess.check_output(['git','show',f'HEAD:{f}']).decode('utf8').splitlines()
    try: new=open(f,encoding='utf8').read().splitlines()
    except FileNotFoundError: continue
    m={}
    for t,a,b,c,d in difflib.SequenceMatcher(None,old,new,autojunk=False).get_opcodes():
        if t=='equal' or (t=='replace' and b-a==d-c):
            for k in range(b-a): m[a+k+1]=c+k+1
    i=s.index(f'<file name="{f}">'); j=s.index('</file>',i)
    o=subprocess.check_output(['git','show',f'HEAD:{base}']).decode('utf8'); oi=o.index(f'<file name="{f}">'); block=o[oi:o.index('</file>',oi)]
    s=s[:i]+re.sub(r'line="(\d+)"',lambda q:f'line="{m.get(int(q[1]),int(q[1]))}"',block)+s[j:]
open(base,'w',encoding='utf8',newline='').write(s)
