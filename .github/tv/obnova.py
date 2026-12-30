# 2.9.30 with a playlist, then 2.9.31 over it: the same person's path, crash after every step. argv: variant
from dec26 import *
W=sys.argv[1]; BAD=[]
def crash(k):
    c=sh('logcat -d -b crash'); m=sh("logcat -d | grep -aE 'ANR in uz.skmate|OutOfMemory|lowmemorykiller.*skmate'"); alive=sh(f'pidof {P}').strip()
    if P in c or 'ANR' in m or not alive: BAD.append(k); say('!!! ПАДЕНИЕ',k,'pid',alive or 'НЕТ'); print(c[:5000],m[:1500],flush=True)
    else: say('==',k,'pid',alive)
    sh('logcat -b all -c')
def go(k): sh(f'am force-stop {P}'); time.sleep(2); start(); time.sleep(12); snap(k); crash(k)
def walk(k):
    for n,keys in (('spisok',[20]*12),('kanal',[23]),('polnyi',[23]),('panel',[23]),('nazad',[4,4]),('menu',[21,21,21]),('m1',[20,23]),('m1b',[20,20,22,22,23]),('m1c',[4,4]),('m2',[21,21,20,20,23]),('m2b',[20,22,23]),('m2c',[4,4]),('m3',[21,21,20,20,20,23]),('m3b',[22,20,23])):
        key(*keys,wait=.7); time.sleep(4); snap(k+'-'+n); crash(k+'-'+n)
        if not on(): start()
say(sh('getprop ro.build.version.release'),sh('getprop dalvik.vm.heapgrowthlimit'),sh('cat /proc/meminfo | head -2')); adb('uninstall',P); say(adb('install','a/v2.9.30.apk')); os.system('bash .github/tv/tvpref.sh >/dev/null 2>&1')
fresh('http://10.0.2.2:8000/big.m3u'); say('ВИДНО',see('^(Ваши каналы|Все каналы)[|]',200)); snap('0-staroe'); time.sleep(40); crash('0-staroe'); go('0-staroe-2'); walk('0')
say('ОБНОВЛЕНИЕ',adb('install','-r','a/v2.9.31.apk'))
if W=='bezseti': sh('svc wifi disable'); sh('svc data disable')
go('1-novoe'); say('ВИДНО',see('^(Ваши каналы|Все каналы)[|]',60)); walk('1'); go('2-novoe'); go('3-novoe')
say('ИТОГ',W,'ПАДАЕТ' if BAD else 'не падает',BAD); sys.exit(1 if BAD else 0)
