# From the builds of .github/tv/priyomka the jobs, none longer than half an hour of measuring: each its own emulator.
# The judged build (the last) stands beside the one before it in every job; the older ones have jobs of their own beside that one too.
import json
refs=json.loads(open('.github/tv/priyomka',encoding='utf8').read().split('refs=',1)[1].splitlines()[0]); N=[r['name'] for r in refs]; ref=N[-2] if len(N)>1 else N[-1]; pairs=[f'{x},{ref}' for x in N if x!=ref] or [ref]; T='SIZE=1080x1920 DENS=420 LCDW=1080 LCDH=1920'
def j(name,kind,apks,r=0,env='',**k): return dict(name=name,script='priyomka',args=f'{kind} {apks}',env=f'N=10000 ROUND={r} LIMIT={3000 if kind=="import" else 2100} {env}'.strip(),**k)
tv=[]; tel=[]
for r in range(3):
    for p in pairs:
        q=p.split(',')[0]; tv+=[j(f'shagi{a}-{s}-{q}-{r}','steps',p,r,f'PART={a} STATE={s}') for a in (1,2) for s in (1,2)]+[j(f'gid-{q}-{r}','refresh',p,r)]; tel+=[j(f'telefon-{s}-{q}-{r}','phone',p,r,f'STATE={s} {T}') for s in (1,2)]
rest=[j(f'pamyat-{x}','memory',x,env='LIMIT=2900') for x in N]+[j(f'android8-{p.split(",")[0]}','steps',p,env='PART=1 STATE=2',api=26) for p in pairs]+[j(f'android7-{p.split(",")[0]}','short',p,env='STATE=1',api=24) for p in pairs]
last=[N[-1]]+([ref] if ref!=N[-1] else [])
first=[j('import-tv','import',','.join(last)),j('import-tv7','import',','.join(last),api=24),j('import-telefon','import',','.join(last),env='WHERE=phone '+T)]
print('refs='+json.dumps(refs)); print('names='+','.join(N)); print('runs='+json.dumps(first+tv+rest+tel))
