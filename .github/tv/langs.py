# The words on the same screens in several languages, on the published apk and on the new one: they must be the same.
from dec26 import *
import dec26
T={'de':('de','en-US'),'ar':('ar','en-US'),'hi':('hi','ru-RU'),'pt-rPT':('pt-PT','en-US'),'es-rUS':('es-US','en-US'),'zh-rTW':('zh-TW','en-US'),'pl':('pl','ru-RU'),'device-fr':('','fr-FR'),'ru':('ru','en-US'),'en':('en-US','ru-RU')}
import os
TV=os.environ.get('TV',''); T['zh-rCN']=('zh-CN','en-US'); T['pt']=('pt-BR','en-US'); LITE=TV=='langs-lite'
q={'langs-7':'ar zh-rCN','langs-7b':'de pt','langs-9':'ar zh-rCN','langs-9b':'de pt','langs-14':'ar zh-rCN','langs-14b':'de pt','langs-ar':'ar','langs-zh':'zh-rCN zh-rTW','langs-pt':'pt-rPT pt','langs-de':'de device-fr','langs-lite':''}.get(TV,'ar zh-rCN').split(); T={k:T[k] for k in q}
D=f'/data/data/{P}'
def words():
    for i in range(9):
        r=dump()
        if r is not None: break
        time.sleep(2)
    t=[] if r is None else [x for n in r.iter('node') for x in label(n).split('|') if x.strip()]
    SIDE[0]={x.strip('|')[:40]:box(n)[0] for n in (r.iter('node') if r is not None else []) for x in [label(n)] if len(x)>3}
    return [re.sub(r'#+(?:[.,:٫]#+)*','#',re.sub(r'\d','#',x)) for x in t if len(x)>1 and not re.search(r'\d+[.,]\d+ ?(MB|ГБ|GB)',x)]
SIDE=[{}]; PLACES={}; CLOCK={}
def clocks():
    r=dump(); return [] if r is None else [x for n in r.iter('node') for x in label(n).split('|') if re.search(r'\d\d?:\d\d',x)][:6]
def screens(tag):
    out={}; start(); key(4,wait=2) if '2.9.2' in ' '.join(words()) else None; out['list']=words(); PLACES[tag]=dict(SIDE[0]); CLOCK[tag]=clocks(); shot('l-'+tag+'-list')
    for i in range(3):
        held(); out['menu']=words()
        if len(set(out['menu'])-set(out['list']))>5: break
        key(4,wait=2); start()
    shot('l-'+tag+'-menu'); key(4,wait=2)
    out['notices']=sorted(set(re.findall(r'mName=([^,]+),',sh(f'dumpsys notification --noredact | grep -A400 "AppSettings: {P} " | grep -m30 NotificationChannel')))); away(-2); key(*[19]*20,wait=.2); w=[]; 
    for i in range(6): w+=words(); key(*[20]*7,wait=.15)
    out['settings']=w; shot('l-'+tag+'-settings'); key(4,wait=2); start(); full(); key(23,wait=2); out['player']=words(); shot('l-'+tag+'-player'); key(20,wait=1); key(20,23,wait=2); out['player menu']=words(); start(); away(2); out['section']=words(); shot('l-'+tag+'-section'); sh('input keyevent 3'); time.sleep(2); return out
# the names of channels and programmes come from the playlist, the town from the network: they are not the app's words
own=lambda t: {x for x in t if (q in ('ru','device-fr') or not re.search('[А-Яа-я]',x)) and '°' not in x and re.search(r'[^\W\d_]',x.replace('#',''))}
got={}
for v in (('new',) if LITE else ('old','new')):
    adb('uninstall',P); sh('setprop persist.sys.locale ru-RU; stop; start'); time.sleep(45); adb('root'); time.sleep(3); still(True); say(v,adb('install',f'a/{v}.apk')); sh(f'cmd package compile -m speed-profile -f {P}'); fresh('http://10.0.2.2:8000/rich.m3u'); time.sleep(40)
    for q,(tag,dev) in T.items():
        sh(f'am force-stop {P}; setprop persist.sys.locale {dev}; stop; start'); time.sleep(35); adb('root'); time.sleep(3); still(True); put('owntv_locale',f'<string name="ui_language">{tag}</string>'); 
        for i in range(3):
            got[v,q]=screens(v+'-'+q)
            if len(got[v,q]['settings'])>30: break
            say('  again',v,q)
        say(v,q,{k:len(x) for k,x in got[v,q].items()},got[v,q]['settings'][:6])
for q in T:
    for k in got['old',q]:
        a,b=(own(got[v,q][k]) for v in ('old','new')); n0=len(got['old',q][k]); lost,more=sorted(a-b),sorted(b-a); ok(f'{q}: {k} says the same',n0>0 and len(got['new',q][k])>0 and len(b)>=min(3,len(a)) and len(lost)+len(more)<=max(3,len(a)//6) or k=='notices' and a==b,len(a),len(b),'only old',lost[:12],'only new',more[:12])
for q in T:
    # the sides and the clock: Arabic from the right, dates and times as the language writes them
    a,b=PLACES.get('old-'+q,{}),PLACES.get('new-'+q,{}); c=[abs(a[k]-b[k]) for k in a if k in b]; ok(f'{q}: everything stands on the same side',len(c)>3 and sorted(c)[len(c)//2]<40,len(c),sorted(c)[-5:]); say(q,'clock old',CLOCK.get('old-'+q),'new',CLOCK.get('new-'+q))
sh('logcat -d -b crash'); sh(f'am broadcast -a android.intent.action.BOOT_COMPLETED -n {P}/tv.own.owntv.autostart.AutoStartBootReceiver'); time.sleep(8); say('boot receiver sent')
# the Lite design is a page in a WebView: in a language read from a file it opens and plays as in Russian
for tag in (('ru','de','ar','zh-CN','pt-PT','pt-BR') if LITE else ()):
    store('design','DRM'); put('owntv_locale',f'<string name="ui_language">{tag}</string>'); sh('logcat -c'); start(); time.sleep(12); a=words(); shot('l-lite-'+tag); key(23,wait=8); shot('l-lite-play-'+tag); w=sh("logcat -d | grep -ciE 'chromium|cr_|WebViewFactory'"); say('Lite',tag,'web lines',w,a[:14]); ok(f'Lite in {tag}: the page is up',on() and w.isdigit() and int(w)>0,w); held(); time.sleep(2); shot('l-lite-menu-'+tag)
store('design','SKMATE'); put('owntv_locale','<string name="ui_language">ru</string>'); start(); ok('back from Lite to the usual look in Russian','Ваши каналы' in words(),words()[:5])
c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',dec26.bad2 or 'none'); sys.exit(1 if dec26.bad2 else 0)
