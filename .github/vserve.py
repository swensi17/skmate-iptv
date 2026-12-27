"""Витрина: папка demo.py, на каждый канал свой светлый кусок ролика по кругу (HLS)."""
import http.server,os,subprocess,runpy,sys,time,datetime
B='http://10.0.2.2:8000'; F='trailer.mp4'
noon=int(datetime.datetime.now(datetime.timezone.utc).replace(hour=9,minute=0,second=0,microsecond=0).timestamp())  # 12:00 в Москве
real=time.time; time.time=lambda: noon; sys.argv=['demo.py',B,'w']; runpy.run_path('.github/demo.py'); time.time=real
raw=subprocess.run(['ffmpeg','-loglevel','error','-i',F,'-vf','fps=4,scale=64:36,format=gray','-f','rawvideo','-'],capture_output=True).stdout
fr=[raw[i:i+2304] for i in range(0,len(raw)-2303,2304)]; me=[sum(f)/2304 for f in fr]
de=[(sum((x-m)**2 for x in f)/2304)**.5 for f,m in zip(fr,me)]; cut=[0]+[sum(abs(a-b) for a,b in zip(fr[i],fr[i-1]))/2304 for i in range(1,len(fr))]
L=8; W=[]
for i in range(len(fr)-L):
    if max(cut[i+1:i+L])<22: W.append((min(me[i:i+L])+min(de[i:i+L]),i))
W.sort(reverse=True); got=[]
for v,i in W:
    if all(abs(i-j)>=L for j in got): got.append(i)
    if len(got)==14: break
print('куски',[(i/4,round(me[i]),round(de[i])) for i in got],flush=True); os.makedirs('w/s',exist_ok=True); os.makedirs('out',exist_ok=True)
for c in range(1,15):
    i=got[(c-2)%len(got)]
    subprocess.run(['ffmpeg','-y','-loglevel','error','-ss',str(i/4+.1),'-t','1.8','-i',F,'-filter_complex','[0:v]crop=ih*0.7518*16/9:ih*0.7518,scale=1280:720,split[a][b];[b]reverse[r];[a][r]concat,setsar=1,fps=24[v]','-map','[v]','-c:v','libx264','-preset','fast','-crf','19','-pix_fmt','yuv420p','-g','24',f'w/v{c}.mp4'])
    subprocess.run(['ffmpeg','-y','-loglevel','error','-i',f'w/v{c}.mp4','-frames:v','1',f'out/kadr{c}.jpg'])
    subprocess.Popen(['ffmpeg','-loglevel','error','-re','-stream_loop','-1','-i',f'w/v{c}.mp4','-f','lavfi','-i','anullsrc=r=44100:cl=stereo','-c:v','copy','-c:a','aac','-f','hls','-hls_time','2','-hls_list_size','8','-hls_flags','delete_segments',f'w/s/{c}.m3u8'],stdin=subprocess.DEVNULL)
os.chdir('w')
class H(http.server.SimpleHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def do_GET(s):
        p=s.path.split('?')[0]
        if p.startswith('/live/'): s.send_response(302); s.send_header('Location',B+'/s/'+p[6:].split('.')[0]+'.m3u8'); s.send_header('Content-Length','0'); s.end_headers(); return
        super().do_GET()
    do_HEAD=do_GET
print('готово',flush=True); http.server.ThreadingHTTPServer(('',8000),H).serve_forever()
