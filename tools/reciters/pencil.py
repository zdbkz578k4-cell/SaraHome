"""Photo -> pencil drawing, two ways: light pencil for a dark ground (alpha), and graphite on paper.
usage: pencil.py IN OUT_PREFIX [cx cy half]   (the crop's centre and half size, in the photo's pixels)

Needs model/seg.onnx beside it (U-2-Net's people model, u2net_human_seg.onnx from rembg's releases), opencv and onnxruntime.
The home's drawings (the photographs are listed in RECITERS_LICENSE.txt):
  maher     SPOTS=1 LIFT=.7   135 165 190      ghamdi    (none)     720 720 720
  afasy     (none)            173 270 280      basit     LIFT=.8, POLYK=1.53, POLY   262 285 262
  sudais    (none)            299 330 330      minshawi  LIFT=1.0, SMOOTH=0.6,7, POLY   182 172 175
  shuraim   (none)            372 370 310      husary    LIFT=.8    170 245 235
  dosari    LIFT=.68          545 520 590      ajmi      LIFT=.6    150 175 165
  qatami    LIFT=.62          490 300 330
Then tools/reciters/bake.py places them in the dial."""
import sys, cv2, numpy as np, onnxruntime as ort, os
LIFT=float(os.environ.get('LIFT','.85'))
HERE=os.path.dirname(os.path.abspath(__file__)); N=960
rng=np.random.default_rng(7)

def segment(bgr):
    s=ort.InferenceSession(HERE+'/model/seg.onnx',providers=['CPUExecutionProvider'])
    x=cv2.resize(bgr,(320,320),interpolation=cv2.INTER_AREA)[:,:,::-1].astype(np.float32); x/=max(x.max(),1)
    x=((x-[.485,.456,.406])/[.229,.224,.225]).astype(np.float32).transpose(2,0,1)[None]
    m=s.run(None,{s.get_inputs()[0].name:x})[0][0,0]; m=(m-m.min())/(np.ptp(m)+1e-6)
    m=cv2.resize(m,bgr.shape[1::-1],interpolation=cv2.INTER_CUBIC).clip(0,1)
    g=cv2.cvtColor(bgr,cv2.COLOR_BGR2GRAY).astype(np.float32)/255
    try: m=cv2.ximgproc.guidedFilter(g,m,max(4,bgr.shape[1]//60),1e-4)
    except Exception: pass
    return m.clip(0,1).astype(np.float32)

def hatch(angle,length=46,width=1.0):
    n=rng.standard_normal((N,N)).astype(np.float32)
    k=np.zeros((length*2+1,)*2,np.float32); a=np.deg2rad(angle); d=(np.cos(a)*length,np.sin(a)*length)
    cv2.line(k,(int(round(length-d[0])),int(round(length-d[1]))),(int(round(length+d[0])),int(round(length+d[1]))),1,1,cv2.LINE_AA)
    n=cv2.filter2D(n,-1,k/k.sum(),borderType=cv2.BORDER_WRAP); n=cv2.GaussianBlur(n,(0,0),width*.7)
    r=n.ravel().argsort().argsort().reshape(n.shape)/n.size
    return r.astype(np.float32)

def step(x,a,b):
    t=((x-a)/(b-a)).clip(0,1); return t*t*(3-2*t)

def draw(path,out,crop=None):
    im=cv2.imread(path); h,w=im.shape[:2]; mask=segment(im)
    if os.environ.get('POLY'):  # an old grey newspaper print: its dots are smoothed away, and the outline is given
        k=float(os.environ.get('POLYK','1')); p=np.float32([[float(v) for v in q.split(',')] for q in os.environ['POLY'].split()])*k
        shape=np.zeros((h,w),np.uint8); cv2.fillPoly(shape,[p.astype(np.int32)],1,cv2.LINE_AA)
        mask=cv2.GaussianBlur(shape.astype(np.float32),(0,0),4)
        b,n=(float(v) for v in os.environ.get('SMOOTH','1.6,12').split(','))
        im=cv2.fastNlMeansDenoisingColored(cv2.GaussianBlur(im,(0,0),b),None,n,n,7,21)
    if crop: cx,cy,r=crop
    else: cx,cy,r=w/2,h/2,min(w,h)/2
    M=np.float32([[N/(2*r),0,N/2-cx*N/(2*r)],[0,N/(2*r),N/2-cy*N/(2*r)]])
    f=cv2.INTER_AREA if r*2>N else cv2.INTER_CUBIC
    im=cv2.warpAffine(im,M,(N,N),flags=f,borderMode=cv2.BORDER_REPLICATE)
    mask=cv2.warpAffine(mask,M,(N,N),flags=cv2.INTER_LINEAR)
    mask=step(mask,.35,.8)
    # the photo's own edges melt away instead of ending in a straight line
    fr=np.zeros((h,w),np.float32); b=int(min(w,h)*.02)+1; fr[b:h-b,b:w-b]=1
    fr=cv2.warpAffine(fr,M,(N,N),flags=cv2.INTER_LINEAR); fr=cv2.copyMakeBorder(fr,1,1,1,1,cv2.BORDER_CONSTANT,value=1.0)
    dist=cv2.distanceTransform((fr>.5).astype(np.uint8),cv2.DIST_L2,5)[1:-1,1:-1]
    feather=step(dist+30*(hatch(-52)-.5),0,95)
    for _ in range(2): im=cv2.bilateralFilter(im,9,22,7)
    if os.environ.get('SPOTS'):  # tiny marks a photo barely shows would turn into black dots of pencil
        cl=cv2.morphologyEx(im,cv2.MORPH_CLOSE,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(19,19)))
        d=(cv2.cvtColor(cl,cv2.COLOR_BGR2GRAY).astype(int)-cv2.cvtColor(im,cv2.COLOR_BGR2GRAY)>9).astype(np.uint8)
        n,lab,st,_=cv2.connectedComponentsWithStats(d); keep=np.zeros_like(d)
        for q in range(1,n):
            if st[q,4]<260 and max(st[q,2],st[q,3])<24 and min(st[q,2],st[q,3])*2.2>max(st[q,2],st[q,3]): keep[lab==q]=1
        keep=cv2.GaussianBlur(cv2.dilate(keep,np.ones((5,5))).astype(np.float32),(0,0),1.5)[...,None]
        im=(im*(1-keep)+cv2.GaussianBlur(cl,(0,0),2)*keep).astype(np.uint8)
    L=cv2.cvtColor(im,cv2.COLOR_BGR2LAB)[:,:,0].astype(np.float32)/255
    ins=L[mask>.6]; lo,hi=np.percentile(ins,(2,97)); L=((L-lo)/(hi-lo)).clip(0,1)
    c=cv2.createCLAHE(2.0,(6,6)).apply((L*255).astype(np.uint8)).astype(np.float32)/255
    L=.55*L+.45*c
    T=cv2.GaussianBlur(L,(0,0),2.0)
    # skin is lifted for the light pencil, so a white headdress does not leave the face in the dark
    ycc=cv2.cvtColor(im,cv2.COLOR_BGR2YCrCb).astype(np.float32); hsv=cv2.cvtColor(im,cv2.COLOR_BGR2HSV)
    skin=((ycc[:,:,1]>136)&(ycc[:,:,1]<182)&(ycc[:,:,2]>80)&(ycc[:,:,2]<130)&(hsv[:,:,2]>45)).astype(np.float32)
    skin=cv2.GaussianBlur(cv2.morphologyEx(skin,cv2.MORPH_OPEN,np.ones((9,9))),(0,0),14)*mask
    gray=float(np.abs(ycc[:,:,1]-128).mean())<4
    TL=T.copy()
    if skin.mean()>.02 and not gray:
        v=T[skin>.6]; a0,b0=np.percentile(v,(6,95)); lift=((T-a0*.75)/(b0-a0*.75)).clip(0,1)**.8*.92
        TL=T*(1-skin)+lift*skin
    TL=TL.clip(0,1)**LIFT; TL=np.where(TL>.72,.72+(TL-.72)*.55,TL)
    # the drawn lines
    def xdog(I,s,p=22,eps=.55,phi=9):
        D=(1+p)*cv2.GaussianBlur(I,(0,0),s)-p*cv2.GaussianBlur(I,(0,0),s*1.6)
        return np.where(D>=eps,0,1-(1+np.tanh(phi*(D-eps)))).clip(0,1).astype(np.float32)
    E=np.maximum(xdog(L,1.5),.7*xdog(L,2.8)); W=np.maximum(xdog(1-L,1.6,p=24,eps=.5),0)
    h1,h2,h3=hatch(-52),hatch(-38,34),hatch(28,40)
    grain=1-.28*rng.random((N,N),np.float32); grain=cv2.GaussianBlur(grain,(0,0),.6)
    s=.16
    # light pencil: the lit parts are drawn, the dark ones left as the ground
    a=step(TL*1.0-h1,-s,s)*.56*TL**.35+step(TL*1.15-.42-h2,-s,s)*.36+step(TL*1.35-.8-h3,-s,s)*.34+.16*TL
    edge=np.clip(mask-cv2.erode(mask,np.ones((5,5))),0,1)
    lineW=W*step(.5-TL,0,.35)*.45
    a=a*(1-.85*E*step(TL,.12,.4))+lineW+edge*.35
    a=(a*grain*mask*feather).clip(0,1)
    # graphite on paper
    D=1-T
    g=step(D*1.05-.12-h1,-s,s)*.45+step(D*1.2-.42-h2,-s,s)*.35+step(D*1.35-.72-h3,-s,s)*.4+.12*D
    g=((np.maximum(g,E*.92)*grain*mask+edge*.3)*feather).clip(0,1)
    white=np.full((N,N),255,np.uint8)
    cv2.imwrite(out+'_light.png',np.dstack([white,white,white,(a*255).astype(np.uint8)]))
    ink=np.dstack([np.full((N,N),v,np.uint8) for v in (52,46,44)]+[(g*255).astype(np.uint8)])
    cv2.imwrite(out+'_graphite.png',ink)
    cv2.imwrite(out+'_mask.png',(mask*255).astype(np.uint8))

if __name__=='__main__':
    v=[float(x) for x in sys.argv[3:6]]; draw(sys.argv[1],sys.argv[2],v or None)
