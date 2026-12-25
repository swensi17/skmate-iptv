"""Телефон: установка поверх выпущенной версии, плейлист и история остаются."""
import subprocess,re,sys,time,os,glob
from PIL import Image,ImageChops
P='uz.skmate.iptv'; os.makedirs('out',exist_ok=True); notes=[]
def sh(c,t=60):
    try: return subprocess.run(['adb','shell',c],capture_output=True,timeout=t).stdout.decode('utf8','replace')
    except subprocess.TimeoutExpired: return ''
def dump(): sh('uiautomator dump /sdcard/u.xml'); return sh('cat /sdcard/u.xml')
def tap(rx,wait=3):
    for _ in range(4):
        for t in re.findall(r'<node [^>]*>',dump()):
            a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
            if re.search(rx,a,re.I):
                b=list(map(int,re.findall(r'-?\d+',re.search(r'bounds="([^"]*)"',t)[1]))); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(wait); return True
        time.sleep(2)
    print('NONE',rx,flush=True); return False
def k(*a):
    for x in a: sh(f'input keyevent {x}'); time.sleep(1)
def shot(d,n): open(f'out/{n}-{d}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); print('shot',d,n,flush=True)
def start(): sh(f'monkey -p {P} -c android.intent.category.LAUNCHER 1')
def cold():
    r=[]
    for _ in range(7):
        sh(f'am force-stop {P}'); time.sleep(3); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {P}/tv.own.owntv.MainActivity')); r.append(int(m[1]) if m else -1); time.sleep(4)
    return r

def alive():
    d=dump(); return d
os.system('adb install f/base.apk'); sh(f'monkey -p {P} -c android.intent.category.LAUNCHER 1'); time.sleep(25); shot('base','01'); tap('^Принять',5)
if not tap('Добавить плейлист'): k(23); time.sleep(3)
shot('base','02'); tap('^Вручн',4); shot('base','03')
e=[t for t in re.findall(r'<node [^>]*>',dump()) if 'EditText' in t]
if e: b=list(map(int,re.findall(r'-?\d+',re.search(r'bounds="([^"]*)"',e[0])[1]))); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}')
else: k(20,20,23)
time.sleep(2); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); shot('base','04')
if 'mInputShown=true' in sh('dumpsys input_method'): k(4)
if not tap('Начать импорт',25): sh('input swipe 360 900 360 400 300'); time.sleep(1); tap('Начать импорт',25)
shot('base','05'); tap('^Продолжить',10); shot('base','06')
tap('^Понял',3); before=dump(); shot('base','06b'); had='Первый канал 1' in before
db=lambda: sh(f'run-as {P} ls') or sh(f'ls -l /data/data/{P}/databases /data/data/{P}/files/datastore')
v=lambda: re.findall(r'versionName=(\S+)|firstInstallTime=(.*)',sh(f'dumpsys package {P}'))
rep=['каналы были до обновления: '+str(had),'было',str(v()),db()]; sh(f'am force-stop {P}'); r=subprocess.run(['adb','install','-r','f/new.apk'],capture_output=True); rep+=['установка: '+(r.stdout+r.stderr).decode()[-120:]]
sh(f'monkey -p {P} -c android.intent.category.LAUNCHER 1'); time.sleep(20); shot('new','07'); d=dump(); rep+=['стало',str(v()),db()]
ok=(had and 'Каналы' in d and 'Первый канал 1' in d and 'Добавить плейлист' not in d); rep.append('плейлист и каналы на месте' if ok else 'НЕ НА МЕСТЕ')
tap('^\\|?Настройки',4); shot('new','08'); [sh('input swipe 400 1000 400 200 200') for _ in range(9)]; time.sleep(2); shot('new','09')
c=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace'); bad=P in c; rep.append('падение '+c[:1500] if bad else 'падений нет')
open('out/report.txt','w').write('\n'.join(rep)); print('\n'.join(rep)); sys.exit(0 if ok and not bad and r.returncode==0 else 1)
