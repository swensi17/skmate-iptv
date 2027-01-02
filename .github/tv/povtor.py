# TWO=same: one file added as two playlists; diff: the second has other channels; none: one playlist. 3 000 channels watched, 300 liked in each.
# One file added as two playlists: the lists, the search, the numbers and the speed, before and after. python3 povtor.py <old>,<new>
import sys
APKS=sys.argv[1]; sys.argv[1:]=['tv',APKS]
from slab import *
import slab,dec26,obnova
from dec26 import focused
import plavno; TWO=os.environ.get('TWO','same'); NAMES=APKS.split(','); TURNS=int(os.environ.get('TURNS','3'))
def twice():
    # The very same playlist once more, as the old app left it after a second add.
    sh(f'am force-stop {P}'); time.sleep(3); c=obnova.pull(); t=time.time()
    def copy(table,change,where=''):
        cols=[r[1] for r in c.execute(f'pragma table_info({table})')]; c.execute(f"insert into {table}({','.join(cols)}) select {','.join(change.get(x,x) for x in cols)} from {table} {where}")
    pid=c.execute('select profileId from profile_source').fetchone()[0]; n=int(time.time()*1000)
    if TWO!='none': copies(c,copy)
    for o in (0,5000000) if TWO!='none' else (0,):
        ids=[r[0] for r in c.execute('select id from channels where id>? and id<=? order by sortOrder limit 15000',(o,o+4999999))][::5]
        c.executemany("insert or ignore into watch_history(profileId,mediaType,itemId,watchedAt) values(?,'LIVE',?,?)",[(pid,x,n-i*1000-o//5000000) for i,x in enumerate(ids)])
        c.executemany("insert or ignore into favorites(profileId,mediaType,itemId,addedAt) values(?,'LIVE',?,?)",[(pid,x,n-i*1000) for i,x in enumerate(ids[:300])])
    say('watched',c.execute('select count(*) from watch_history').fetchall(),'liked',c.execute('select count(*) from favorites').fetchall())
    finish(c,t)
def copies(c,copy):
    copy('sources',{'id':'id+50','url':"url||'?st=2'",'createdAt':'createdAt+1000'}); copy('profile_source',{'sourceId':'sourceId+50'})
    copy('categories',{'id':'id+500000','sourceId':'sourceId+50'}); copy('channels',{'id':'id+5000000','sourceId':'sourceId+50','categoryId':'categoryId+500000',**({'name':"name||' X'",'streamUrl':"streamUrl||'?x'"} if TWO=='diff' else {})})
def finish(c,t):
    c.commit(); say('base',c.execute('select sourceId,count(*) from channels group by sourceId').fetchall(),round(time.time()-t,1)); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close()
    sh(f'rm -f {obnova.DD}/databases/owntv.db-wal {obnova.DD}/databases/owntv.db-shm'); adb('push','db/owntv.db',f'{obnova.DD}/databases/owntv.db'); obnova.own(f'{obnova.DD}/databases')
def seen(v):
    # The name of the list with its count, the categories with theirs, one channel looked for.
    begin(); time.sleep(20); snap(f'{v}-list'); say('NUM',v,'rows',names_()[:260]); key(20,wait=1); key(21,wait=3); snap(f'{v}-cats'); say('NUM',v,'categories',names_()[:500]); key(22,wait=2)
def go(v,n):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for _ in range(2): cold(v)
    n==0 and part(lambda:seen(v)); begin(); time.sleep(16); key(20,20,wait=.7)
    step(v,'list steps',lambda:taps([DOWN]*8,.35)); step(v,'list held',lambda:hold(DOWN,4)); hold(UP,5)
    i=plavno.WAY.get('Главная')
    if not i: part(lambda:plavno.go('Главная')); plavno.scale(True); i=plavno.WAY.get('Главная')
    for _ in range(3 if i else 0):
        begin(); time.sleep(14); to_rail(i); step(v,'home opened',lambda:key(23,wait=0),6)
    n==0 and i and snap(f'{v}-home'); say('NUM',v,'home',names_()[:400]) if n==0 else None
    memory(v,TWO); crash(v)
if __name__=='__main__':
    still(False); setup(NAMES[0])
    twice()
    for r in range(TURNS):
        for v in NAMES[r%2:]+NAMES[:r%2]: part(lambda:go(v,r))
