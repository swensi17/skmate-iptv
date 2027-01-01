# The app's own way to a file of an older version, by the same okhttp on the runner: where does it stop?
import subprocess,urllib.request as u
M='https://repo1.maven.org/maven2/'
J=[('okhttp','com/squareup/okhttp3/okhttp-jvm/5.5.0/okhttp-jvm-5.5.0.jar'),('okio','com/squareup/okio/okio-jvm/3.18.1/okio-jvm-3.18.1.jar'),('kotlin','org/jetbrains/kotlin/kotlin-stdlib/2.4.0/kotlin-stdlib-2.4.0.jar')]
for n,x in J: u.urlretrieve(M+x,f'/tmp/{n}.jar')
o=''
for a in (['v2.9.20'],['v2.9.34'],['v2.9.20','atom']):
    r=subprocess.run(['java','-cp','/tmp/okhttp.jar:/tmp/okio.jar:/tmp/kotlin.jar','.github/tv/T.java',*a],capture_output=True,text=True); o+=f'=== {a}\n'+r.stdout+r.stderr[-1500:]
open('out/feat.txt','w').write(o); print(o)
