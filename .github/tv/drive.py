import os
# Walks the app by what is written on the screen.
import re,subprocess,sys,time,xml.etree.ElementTree as ET
P='uz.skmate.iptv'
def adb(*a,out=False):
    try: r=subprocess.run(['adb',*a],capture_output=True,timeout=300 if a[0]=='install' else 60)
    except subprocess.TimeoutExpired: print('adb late',a,flush=True); return b'' if out else 1
    return r.stdout if out else r.returncode
def still(on): v=0 if on else 1; sh(f'settings put global animator_duration_scale {v}; settings put global transition_animation_scale {v}; settings put global window_animation_scale {v}')
def sh(c): return adb('shell',c,out=True).decode('utf8','replace').strip()
def key(*c,wait=1.0):
    for x in c: sh(f'input keyevent {x}'); time.sleep(wait)
def dump(name='u.xml'):
    for _ in range(2):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); b=adb('exec-out','cat /sdcard/u.xml',out=True)
        if b.startswith(b'<?xml'):
            open(name,'wb').write(b)
            try: return ET.fromstring(b)
            except ET.ParseError: pass
        time.sleep(1.5)
    return None
def box(n): return list(map(int,re.findall(r'-?\d+',n.get('bounds'))))
def label(n): return (n.get('text') or '')+'|'+(n.get('content-desc') or '')
def find(root,pat,least=12):
    for n in root.iter('node'):
        b=box(n)
        if re.search(pat,label(n),re.I) and b[3]-b[1]>=least: return n
def tap(n):
    b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(3)
ORDER=['Больше не напоминать','^Обычная версия','^Принять','^Продолжить','^Начать$','^Начать настр','^Создать профиль','^Новый профиль','^Вручную','^Ввести здесь','Добавить плейлист','^Начать']
def walk(url):
    tries=0; last=None; same=0
    for step in range(60):
        root=dump()
        if root is None:
            print('step',step,'moving, OK',flush=True); os.makedirs('out',exist_ok=True)
            if step<12: open(f'out/moving-{step}.png','wb').write(adb('exec-out','screencap -p',out=True))
            key(23,wait=3); continue
        texts=[label(n) for n in root.iter('node') if label(n)!='|']; now=' / '.join(texts)[:400]; print('step',step,now,flush=True)
        same=same+1 if now==last else 0; last=now
        go=find(root,'^Начать импорт'); later=find(root,'Больше не напоминать')
        if later is not None: tap(later); continue
        if find(root,'^Пока нечего показывать') is not None and find(root,'^Продолжить') is None: print('in, at Home'); return True
        if find(root,'^(Ваши каналы|Все каналы)\\|') is not None and go is None and find(root,'^Продолжить') is None: print('in'); return True
        if go is not None:
            m3u=find(root,'^M3U / M3U8') if find(root,'^Имя пользователя') is not None else None
            if m3u is not None: tap(m3u); continue
            if url not in ' '.join(texts):
                tries+=1
                if tries%3==1: key(20,20,23)
                else:
                    f=find(root,'^URL|^M3U|^Адрес')
                    if f is not None: tap(f)
                    if tries%3==0: key(23)
                time.sleep(1); sh(f"input text '{url}'"); time.sleep(2); key(66)
                if b'mInputShown=true' in adb('shell','dumpsys input_method',out=True): key(4)
            elif len(sys.argv)>2: return True
            else:
                tap(go)
                if same>1: key(20,20,20,20,23)
            continue
        if find(root,'^Продолжить в фон',1) is not None: time.sleep(4); continue
        if find(root,'^Открыть файл на телевизоре') is not None: key(4); continue
        for p in ORDER:
            n=find(root,p,24)
            if n is not None:
                if same and p=='^Создать профиль': key(*[20]*7,wait=.5); n=find(dump(),p,24) or n
                tap(n); break
        else: key(20)
    return False
if __name__=='__main__':
    still(True); ok=walk(sys.argv[1]); still(False)
    os.makedirs('out',exist_ok=True); open('out/walk.png','wb').write(adb('exec-out','screencap -p',out=True)); sys.exit(0 if ok else 1)
