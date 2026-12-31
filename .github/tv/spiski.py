# The channel panel over the picture, 20 000 channels in one list: python3 spiski.py <hold|prof|look> <apks>. At the top of the list and at its end,
# where a walk through the whole list costs the most; numbers by place, so that they are looked for too. ROUND turns the order of the apks.
import gid
from gid import *
def by_place():
    f=f'/data/data/{P}/shared_prefs/numbering.xml'; open('nu.xml','w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <boolean name=\"per_category\" value=\"true\" />\n</map>\n")
    sh(f'am force-stop {P}'); u=sh(f'stat -c %U:%G /data/data/{P}').strip(); adb('push','nu.xml',f); sh(f'chown {u} {f}; chmod 660 {f}; restorecon {f}')
def panel(v): store('live_keys',''); by_place(); flag('cyclic_scroll'); full(); time.sleep(4); key(21,wait=5); say(v,'focus',str(dec26.focused())[:160])
def again():
    # Opened anew it stands on the channel that plays, the first or the second: two presses up lead round to the end.
    key(4,wait=4); key(21,wait=5)
def hold_(v,where,k,secs=4): gid.S='панель каналов, '+where; held(v,{DOWN:'вниз',UP:'вверх'}[k],k,secs)
def laps(v):
    panel(v); ROUND==0 and snap(f'{v}-0-top')
    for i in range(LAPS):
        # Never held up to the very top: there it leads to the button over the list.
        hold_(v,'начало',DOWN); hold_(v,'начало',UP,3); time.sleep(1)
        if i==0: [Y.answer(v,'панель каналов, начало','шаг вниз',lambda:Y.one_(DOWN),1) for _ in range(3)]
        again(); key(19,19,wait=2); ROUND==0 and i==0 and snap(f'{v}-1-end'); say(v,'focus at the end',str(dec26.focused())[:160])
        hold_(v,'конец',UP); hold_(v,'конец',DOWN,3); time.sleep(1)
        if i==0: [Y.answer(v,'панель каналов, конец','шаг вверх',lambda:Y.one_(UP),1) for _ in range(3)]
        again()
    Y.idle(v,'панель каналов, начало','панель'); crash(v)
def prof(v):
    import skorprof; M=skorprof.names(v); panel(v); hold(DOWN,2); skorprof.prof(v,M,v+' panel top down',lambda:hold(DOWN,6)); again(); key(19,19,wait=2); snap(f'{v}-prof-end')
    skorprof.prof(v,M,v+' panel end up',lambda:hold(UP,6)); skorprof.prof(v,M,v+' panel end down',lambda:hold(DOWN,4)); crash(v)
def look(v):
    # What was left of the guide: Arabic in large letters, back from the picture to the same programme, the row's menu.
    for w,l,f in (('ru','ru',1.0),('ar130','ar',1.3)):
        sh(f'settings put system font_scale {f}'); dec26.lang(l); opened(v); snap(f'{v}-{w}-open'); key(20,20,20,wait=.6); time.sleep(2); snap(f'{v}-{w}-down'); key(21 if l=='ar' else 22,wait=1); key(20,20,wait=.6); key(21 if l=='ar' else 22,wait=1); time.sleep(4); snap(f'{v}-{w}-in')
        a=dec26.focused(); say(v,w,'inside',str(a)[:200]); sh('input keyevent --longpress 23'); time.sleep(2); snap(f'{v}-{w}-menu'); say(v,w,'menu',str(dec26.focused())[:160]); key(4,wait=2); b=dec26.focused(); say(v,w,'after the menu',a==b,str(b)[:200]); snap(f'{v}-{w}-after-menu'); key(4,wait=2)
    sh('settings put system font_scale 1.0'); dec26.lang('ru')
    # The TV guide of the menu: a channel three rows down is opened on the whole screen, back, then the guide must stand on it.
    opened(v); key(20,20,20,20,wait=.6); key(22,wait=1.5); a=dec26.focused(); snap(f'{v}-ret-1'); say(v,'before',str(a)[:200]); key(23,wait=6); snap(f'{v}-ret-2'); key(23,wait=6); snap(f'{v}-ret-3'); key(4,wait=4); snap(f'{v}-ret-4'); say(v,'after',str(dec26.focused())[:200])
    crash(v)
if __name__=='__main__':
    still(False); OLD=NAMES[0]; NAMES=NAMES[ROUND%len(NAMES):]+NAMES[:ROUND%len(NAMES)]; Y.wizard(OLD); obnova.base()
    for v in NAMES:
        say(v,adb('install','-r','-d',f'a/{v}.apk')); obnova.back(); Y.dex('speed-profile'); part(lambda:{'hold':laps,'prof':prof,'look':look}[KIND](v))
