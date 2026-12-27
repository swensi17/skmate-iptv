import os,sys,urllib.request
r=urllib.request.Request(f'https://api.github.com/repos/swensi17/skmate-iptv/actions/runs/{sys.argv[1]}/cancel',method='POST',headers={'Authorization':'Bearer '+os.environ['GH_TOKEN'],'User-Agent':'ci'})
print(urllib.request.urlopen(r).status)
