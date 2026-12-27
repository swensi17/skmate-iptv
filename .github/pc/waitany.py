# waitany.py <run> <how many newly finished> : ends when that many more tv jobs are over (or all)
import json,os,sys,time,urllib.request
H={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'User-Agent':'ci'}
def g():
    j=json.load(urllib.request.urlopen(urllib.request.Request(f'https://api.github.com/repos/swensi17/skmate-iptv/actions/runs/{sys.argv[1]}/jobs?per_page=100',headers=H),timeout=60))['jobs']
    return {x['name']:x['conclusion'] for x in j if x['status']=='completed' and x['name'].startswith('tv (')},sum(x['name'].startswith('tv (') for x in j)
a,_=g(); t=time.time()
while time.time()-t<5400:
    try:
        b,n=g()
        if len(b)-len(a)>=int(sys.argv[2]) or len(b)==n: print({k:v for k,v in b.items() if k not in a}); break
    except Exception as e: print('retry',type(e).__name__)
    time.sleep(30)
