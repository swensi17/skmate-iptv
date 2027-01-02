# One file added as two playlists: the lists, the search, the numbers and the speed, before and after. python3 povtor.py <old>,<new>
import sys
APKS=sys.argv[1]; sys.argv[1:]=['tv',APKS]
from slab import *
import slab,dec26,obnova
from dec26 import focused
NAMES=APKS.split(','); TURNS=int(os.environ.get('TURNS','3'))
def twice():
    # The very same playlist once more, as the old app left it after a second add.
    sh(f'am force-stop {P}'); time.sleep(3); c=obnova.pull(); t=time.time()
    def copy(table,change,where=''):
        cols=[r[1] for r in c.execute(f'pragma table_info({table})')]; c.execute(f"insert into {table}({','.join(cols)}) select {','.join(change.get(x,x) for x in cols)} from {table} {where}")
    copy('sources',{'id':'id+50','url':"url||'?st=2'",'createdAt':'createdAt+1000'}); copy('profile_source',{'sourceId':'sourceId+50'})
    copy('categories',{'id':'id+500000','sourceId':'sourceId+50'}); copy('channels',{'id':'id+5000000','sourceId':'sourceId+50','categoryId':'categoryId+500000'})
    c.commit(); say('base',c.execute('select sourceId,count(*) from channels group by sourceId').fetchall(),round(time.time()-t,1)); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close()
    sh(f'rm -f {obnova.DD}/databases/owntv.db-wal {obnova.DD}/databases/owntv.db-shm'); adb('push','db/owntv.db',f'{obnova.DD}/databases/owntv.db'); obnova.own(f'{obnova.DD}/databases')
def seen(v):
    # The name of the list with its count, the categories with theirs, one channel looked for.
    begin(); time.sleep(20); snap(f'{v}-list'); say('NUM',v,'rows',names_()[:260]); key(20,wait=1); key(21,wait=3); snap(f'{v}-cats'); say('NUM',v,'categories',names_()[:500]); key(22,wait=2)
def go(v,n):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for _ in range(2): cold(v)
    n==0 and part(lambda:seen(v)); begin(); time.sleep(16); key(20,20,wait=.7)
    step(v,'list steps',lambda:taps([DOWN]*8,.35)); step(v,'list held',lambda:hold(DOWN,4)); hold(UP,5); memory(v,'two playlists'); crash(v)
if __name__=='__main__':
    still(False); setup(NAMES[0])
    for r in range(TURNS if os.environ.get('ONE') else 0):
        for v in NAMES[r%2:]+NAMES[:r%2]: part(lambda:go(v,r))
    twice()
    for r in range(TURNS):
        for v in NAMES[r%2:]+NAMES[:r%2]: part(lambda:go(v,r))
