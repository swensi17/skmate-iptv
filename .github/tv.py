"""Телевизор: одна и та же дорожка кнопок на выпущенной версии и на новой, снимки рядом и время запуска."""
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
def start(): sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1')
def cold():
    r=[]
    for _ in range(7):
        sh(f'am force-stop {P}'); time.sleep(3); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {P}/tv.own.owntv.MainActivity')); r.append(int(m[1]) if m else -1); time.sleep(4)
    return r
def walk(d):
    sh(f'am force-stop {P}'); time.sleep(2); start(); time.sleep(20); tap('Больше не напоминать',2) if 'Больше не напоминать' in dump() else 0
    shot(d,'01-start'); k(20,20); shot(d,'02-list'); k(82); time.sleep(1); shot(d,'03-menu'); k(4); time.sleep(1); k(23); time.sleep(10); k(23); time.sleep(8); shot(d,'04-full'); k(21); time.sleep(3); shot(d,'05-panel'); k(4,4); time.sleep(3); shot(d,'06-back')
    k(21,21); time.sleep(1); shot(d,'07-rail'); k(20,23); time.sleep(5); shot(d,'08-next'); k(21,21,20,20,20,20,20,20,20,23); time.sleep(5); shot(d,'09-settings')
    for i in range(9): k(20); time.sleep(1); shot(d,f'1{i}-set')
    k(4); time.sleep(2); shot(d,'20-end')
os.system('adb install f/base.apk'); start(); time.sleep(20); tap('^Принять',5); 
if not tap('Добавить плейлист'): k(23); time.sleep(3)
tap('^Вручную'); k(20,20,23); time.sleep(2); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); k(66); time.sleep(1)
if 'mInputShown=true' in sh('dumpsys input_method'): k(4)
tap('Начать импорт',25); tap('^Продолжить',10); shot('base','00-ready')
walk('base'); a=cold(); os.system('adb install -r f/new.apk'); walk('new'); b=cold(); os.system('adb install -r -d f/base.apk'); a+=cold()
med=lambda x:sorted(x)[len(x)//2]
rep=[f'запуск: было {med(a)} мс {a}, стало {med(b)} мс {b}']
for f in sorted(glob.glob('out/*-base.png')):
    g=f.replace('-base','-new')
    if os.path.exists(g):
        x,y=Image.open(f).convert('L'),Image.open(g).convert('L'); d=ImageChops.difference(x,y).point(lambda v:255 if v>24 else 0); rep.append(f'{os.path.basename(f)[:-9]} отличие {100*sum(d.histogram()[255:])/(x.width*x.height):.2f}% рамка {d.getbbox()}')
rep.append(sh('dumpsys input | grep -iE "Device [0-9]+:|Sources"')[:900]); c=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace')
if P in c: rep.append('падение '+c[:1500])
open('out/report.txt','w').write('\n'.join(rep)); print('\n'.join(rep)); sys.exit(1 if P in c else 0)
