# From the builds of .github/tv/priyomka the jobs: three rounds of steps and refresh, half an hour of memory for each build, Android 8 and a short part on 7.
import json
refs=json.loads(open('.github/tv/priyomka',encoding='utf8').read().split('refs=',1)[1].splitlines()[0]); n=','.join(r['name'] for r in refs); E='N=10000 ROUND='
j=lambda name,kind,apks=n,r=0,**k:dict(name=name,script='priyomka',args=f'{kind} {apks}',env=E+str(r),**k)
runs=[j(f'shagi-{r}','steps',r=r) for r in range(3)]+[j(f'gid-{r}','refresh',r=r) for r in range(3)]+[j(f'pamyat-{x["name"]}','memory',x['name']) for x in refs]+[j('android8','steps',api=26),j('android7','short',api=24)]+[dict(j(f'telefon-{r}','phone',r=r),env=f'N=10000 ROUND={r} SIZE=1080x1920 DENS=420 LCDW=1080 LCDH=1920') for r in range(3)]
print('refs='+json.dumps(refs)); print('names='+n); print('runs='+json.dumps(runs))
