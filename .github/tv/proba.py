# Puts the probe into a checked out app: python3 proba.py <root of the app> <ScrollProbe.kt>. Each place must be there once.
import sys,os,shutil
R=sys.argv[1]+'/app/src/main/java/tv/own/owntv/'; os.makedirs(R+'probe',exist_ok=True); shutil.copy(sys.argv[2],R+'probe/ScrollProbe.kt')
def put(f,after,line,start=None):
    s=open(R+f,encoding='utf8').read(); i=s.index(start) if start else 0; assert s.count(after,i)>=1,(f,after); i=s.index(after,i)+len(after)
    open(R+f,'w',encoding='utf8').write(s[:i]+line+s[i:]); print('probe in',f)
put('features/kino/KinoScreen.kt','    val place = vm.place\n','    tv.own.owntv.probe.ScrollProbe("зал", place.list)\n','private fun KinoHallRows(')
put('features/kino/KinoRows.kt','    val density = LocalDensity.current\n','    tv.own.owntv.probe.ScrollProbe("ряд", place.strip(id))\n','private fun <T> kinoStrip(')
put('features/movies/PickRows.kt','    val place = shelf.place\n','    tv.own.owntv.probe.ScrollProbe("подборка", place.state(row.key))\n','private fun <T> pickLine(')
put('features/movies/MoviesScreen.kt','CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {\n','                            tv.own.owntv.probe.ScrollProbe("сетка", effectiveGridState)\n','Spacer(Modifier.height(VodFit.GRID_GAP.mpx))')
# The app's own check of texts: the words of the probe are declared for the log, in this checkout alone.
import subprocess
for f,t in (('features/kino/KinoRows.kt','ряд'),('features/kino/KinoScreen.kt','зал'),('features/movies/MoviesScreen.kt','сетка'),('features/movies/PickRows.kt','подборка'),('probe/ScrollProbe.kt','$name-${System.identityHashCode(list)}|$it'),('probe/ScrollProbe.kt','ScrollProbe')):
    subprocess.run([sys.executable,'tools/i18n/check_hardcoded_strings.py','classify-safe','--path','app/src/main/java/tv/own/owntv/'+f,'--text',t,'--category','log'],cwd=sys.argv[1],check=True)
