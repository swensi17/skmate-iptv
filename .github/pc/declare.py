"""declare.py <repo root of the tool> [write]: records every new unclassified literal of the files named below as technical."""
import importlib.util,sys,os,re
root=sys.argv[1]; write='write' in sys.argv
os.chdir(root)
s=importlib.util.spec_from_file_location('chk','tools/i18n/check_hardcoded_strings.py'); m=importlib.util.module_from_spec(s); sys.modules['chk']=m; s.loader.exec_module(m)
base=m._parse(m.BASELINE.read_text(encoding='utf-8')); safe,cats,err=m._safe_entries(); cur=m._inventory()
new=m._excess(cur,m._add_counts(base,safe)); stale=m._excess(m._add_counts(base,safe),cur)
print('errors',err); print('stale',stale)
def cat(p,t):
    if t=='': return 'empty'
    if t.startswith('\\') : return 'regex'
    if '://' in t or t.startswith('http') : return 'url'
    if 'HTTP/1.1' in t or t in('User-Agent','127.0.0.1'): return 'protocol'
    if 'held ready' in t: return 'log'
    return 'technical'
for k in new: print(cur[k],cat(*k),k)
if write:
    for k in new: safe[k]=cur[k]-base.get(k,0); cats[k]=cat(*k)
    for k in stale:
        if k in safe:
            n=cur.get(k,0)-base.get(k,0)
            if n>0: safe[k]=n
            else: safe.pop(k)
    with open(m.SAFE_MANIFEST,'w',encoding='utf-8',newline='\n') as f: f.write(m._serialize_safe({k:(c,cats[k]) for k,c in safe.items()}))
