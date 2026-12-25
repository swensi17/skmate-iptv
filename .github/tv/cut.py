# Finds what is drawn across the edge of a list: a row or a line of text cut by it.
import re,sys,numpy as np,cv2
from drive import box
def ink(img,y,x0,x1):
    r=img[y,x0:x1].astype(int); return int((np.abs(np.diff(r,axis=0)).max(1)>45).sum())
def check(root,img,name,out):
    found=[]; H,W=img.shape[:2]
    for n in root.iter('node'):
        if n.get('scrollable')!='true' or n.get('package')!='uz.skmate.iptv': continue
        l,t,r,b=box(n); b=min(b,H); r=min(r,W)
        if b-t<H*0.18 or r-l<W*0.08: continue
        tops={box(c)[1] for c in n.iter('node') if c is not n and box(c)[3]>box(c)[1]}
        lefts={box(c)[0] for c in list(n)}
        if len(tops)<3 or (len({box(c)[1] for c in list(n)})==1 and len(lefts)>2): continue
        for side,ys in (('bottom',(b-2,b-3)),('top',(t+1,t+2))):
            v=[ink(img,y,l+44,r-44) for y in ys]
            if min(v)>=3:
                crop=img[max(0,(b if side=='bottom' else t)-110):(b if side=='bottom' else t)+50,l:r]
                f=f'{name}-{side}-{l}.png'; cv2.imwrite(f'{out}/cut/{f}',crop); found.append(f'{name}: {side} edge of {l},{t},{r},{b} ink {v}')
    return found
