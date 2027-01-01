# Puts the probe into a checked out app: python3 proba.py <root of the app> <ScrollProbe.kt>. Each place must be there once.
import sys,os,shutil
R=sys.argv[1]+'/app/src/main/java/tv/own/owntv/'; os.makedirs(R+'probe',exist_ok=True); shutil.copy(sys.argv[2],R+'probe/ScrollProbe.kt')
def put(f,after,line,start=None):
    s=open(R+f,encoding='utf8').read(); i=s.index(start) if start else 0; assert s.count(after,i)>=1,(f,after); i=s.index(after,i)+len(after)
    open(R+f,'w',encoding='utf8').write(s[:i]+line+s[i:]); print('probe in',f)
P='    tv.own.owntv.probe.ScrollProbe("%s", %s)\n'
put('features/kino/KinoScreen.kt','    val place = vm.place\n',P%('зал','place.list'),'private fun KinoHallRows(')
put('features/kino/KinoScreen.kt','    ClipsAhead(vm, view, vm.place.grid)\n',P%('жанр','vm.place.grid'))
put('features/kino/KinoRows.kt','    LaunchedEffect(head) { place.begun(id, head) }\n',P%('ряд','place.strip(id)'),'private fun <T> kinoStrip(')
put('features/movies/PickRows.kt','    val place = shelf.place\n',P%('подборка','place.strip(row.key)' if 'fun strip(' in open(R+'features/movies/PickRows.kt',encoding='utf8').read() else 'place.state(row.key)'),'private fun <T> pickLine(')
for f in ('features/movies/MoviesScreen.kt','features/series/SeriesScreen.kt'): put(f,'CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {\n',P%('сетка','effectiveGridState'),'Spacer(Modifier.height(VodFit.GRID_GAP.mpx))')
# tel...: every film has an intro and a recap of its own, so that the phone's keys can be seen without a service.
if os.environ.get('NAME','').startswith('tel'):
    f=R+'player/FilmSkips.kt'; t=open(f,encoding='utf8').read(); a='            if (name != null) skips.begin(store.skips(name))\n'; assert t.count(a)==1
    open(f,'w',encoding='utf8').write(t.replace(a,'            if (name != null) store.skips(name)\n            skips.begin(SkipMarks(0.0, listOf(SkipPart(3.0, 200.0, SkipKind.INTRO, false), SkipPart(300.0, 500.0, SkipKind.RECAP, false))))\n')); print('marks')
# The app's own check of texts: the words of the probe are declared for the log, in this checkout alone.
import subprocess
for f,t in (('features/kino/KinoRows.kt','ряд'),('features/kino/KinoScreen.kt','зал'),('features/kino/KinoScreen.kt','жанр'),('features/series/SeriesScreen.kt','сетка'),('features/movies/MoviesScreen.kt','сетка'),('features/movies/PickRows.kt','подборка'),('probe/ScrollProbe.kt','$name-${System.identityHashCode(list)}|$it'),('probe/ScrollProbe.kt','ScrollProbe')):
    subprocess.run([sys.executable,'tools/i18n/check_hardcoded_strings.py','classify-safe','--path','app/src/main/java/tv/own/owntv/'+f,'--text',t,'--category','log'],cwd=sys.argv[1],check=True)
