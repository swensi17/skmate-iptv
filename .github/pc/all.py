import json,os,urllib.request,sys,subprocess
H={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'User-Agent':'ci'}
j=json.load(urllib.request.urlopen(urllib.request.Request(f'https://api.github.com/repos/swensi17/skmate-iptv/actions/runs/{sys.argv[1]}/jobs?per_page=100',headers=H)))['jobs']
os.makedirs('k',exist_ok=True)
for x in j:
    n=x['name'].replace('tv (','').rstrip(')')
    if not x['name'].startswith('tv ('): continue
    print(n,x['status'],x['conclusion'] or '',(x['started_at'] or '')[11:16],end=' | ')
    f=f'k/{n}.txt'
    if x['status']=='completed' and not os.path.exists(f): open(f,'w',encoding='utf-8').write(subprocess.run([sys.executable,'gh.py','log',str(x['id'])],capture_output=True,text=True,encoding='utf-8',errors='replace').stdout)
print()
