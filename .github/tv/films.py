# films.m3u: 24 channels, the films and series TMDB knows best (the rows of picks are made of those) and 2 500 more films.
import json,os,urllib.parse,urllib.request
K=os.environ['SKMATE_TMDB_KEY']; U='http://10.0.2.2:8000/'; got={}; tv={}
def ask(p,**q): return json.load(urllib.request.urlopen('https://api.themoviedb.org/3/'+p+'?'+urllib.parse.urlencode({'api_key':K,'language':'ru-RU',**q}),timeout=30))['results']
for p in range(1,21):
    for f in ask('discover/movie',sort_by='vote_count.desc',include_adult='false',page=p)+(ask('trending/movie/week',page=p) if p<4 else [])+(ask('discover/movie',sort_by='popularity.desc',primary_release_year=2026,page=p) if p<4 else []):
        if f.get('poster_path') and f.get('release_date'): got[f['id']]=(f['title'].replace(',',''),f['release_date'][:4],f['poster_path'])
for p in range(1,11):
    for f in ask('discover/tv',sort_by='vote_count.desc',page=p)+(ask('trending/tv/week',page=p) if p<4 else []):
        if f.get('poster_path') and f.get('first_air_date'): tv[f['id']]=(f['name'].replace(',',''),f['first_air_date'][:4],f['poster_path'])
o=['#EXTM3U']+[f'#EXTINF:-1 tvg-logo="{U}l{i%6}.png" group-title="Общие",Канал {i+1}\n{U}live/{i}.ts' for i in range(24)]
o+=[f'#EXTINF:-1 tvg-logo="https://image.tmdb.org/t/p/w342{c}" group-title="Фильмы",{n} ({y})\n{U}movie/{i}.mp4' for i,(n,y,c) in enumerate(got.values())]
o+=[f'#EXTINF:-1 tvg-logo="https://image.tmdb.org/t/p/w342{c}" group-title="Сериалы",{n} ({y}) S01E{e:02d}\n{U}series/{i}/{e}.mp4' for i,(n,y,c) in enumerate(tv.values()) for e in (1,2)]
o+=[f'#EXTINF:-1 tvg-logo="{U}m{i%6}.png" group-title="Фильмы",Кинолента {i} (19{50+i%50})\n{U}movie/{5000+i}.mp4' for i in range(2500)]
open('films.m3u','w',encoding='utf8').write('\n'.join(o)+'\n'); print('films',len(got),'series',len(tv))
