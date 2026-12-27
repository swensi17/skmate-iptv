import json,os,sys,urllib.request,io,zipfile
H={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'User-Agent':'ci'}
B='https://api.github.com/repos/swensi17/skmate-iptv/'
class NoAuth(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,hdrs,new):
        return urllib.request.Request(new,headers={'User-Agent':'ci'})
op=urllib.request.build_opener(NoAuth)
def raw(u): return op.open(urllib.request.Request(B+u,headers=H),timeout=300).read()
def g(u): return json.loads(raw(u))
c=sys.argv[1]
if c=='jobs':
    for r in g(f'actions/runs?branch={sys.argv[2]}&per_page=2')['workflow_runs']:
        print(r['id'],r['head_sha'][:8],r['status'],r['conclusion'])
        for j in g(f"actions/runs/{r['id']}/jobs")['jobs']: print('  ',j['id'],j['name'],j['status'],j['conclusion'],[s['name'] for s in j['steps'] if s['conclusion']=='failure' or s['status']=='in_progress'])
if c=='log': sys.stdout.buffer.write(raw(f'actions/jobs/{sys.argv[2]}/logs'))
if c=='art':
    for a in g(f'actions/runs/{sys.argv[2]}/artifacts')['artifacts']:
        if len(sys.argv)>4 and not any(x in a['name'] for x in sys.argv[4:]): continue
        d=os.path.join(sys.argv[3],a['name']); os.makedirs(d,exist_ok=True)
        zipfile.ZipFile(io.BytesIO(raw(f"actions/artifacts/{a['id']}/zip"))).extractall(d); print(a['name'],a['size_in_bytes'])
