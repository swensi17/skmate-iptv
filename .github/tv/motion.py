# How the picture behaved in a screen recording: runs of moving / standing / dark picture, in ms.
import subprocess,sys,numpy as np
W,H,F=480,270,25
x0,y0,x1,y1=(int(v) for v in sys.argv[2].split(',')) if len(sys.argv)>2 else (0,0,W,H)
raw=subprocess.run(['ffmpeg','-loglevel','error','-i',sys.argv[1],'-vf',f'fps={F},scale={W}:{H}','-f','rawvideo','-pix_fmt','gray','-'],capture_output=True).stdout
a=np.frombuffer(raw,np.uint8).reshape(-1,H,W)[:,y0:y1,x0:x1].astype(np.int16)
runs=[]
for i in range(1,len(a)):
    mv=(np.abs(a[i]-a[max(0,i-1)])>12).mean(); lu=a[i].mean()
    s='dark' if (a[i]<24).mean()>0.93 else 'move' if mv>0.002 else 'still'
    if runs and runs[-1][0]==s: runs[-1][1]+=1
    else: runs.append([s,1])
# a swiftshader emulator draws the video at 5-12 fps: a standstill shorter than 0.4 s is not one
out=[]
for s,n in runs:
    if s=='still' and n<10: s='move'
    if out and out[-1][0]==s: out[-1][1]+=n
    else: out.append([s,n])
print(sys.argv[1].split('/')[-1],' '.join(f'{s}:{n*1000//F}' for s,n in out))
