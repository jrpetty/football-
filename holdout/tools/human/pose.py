from mh import *
V0,VT,F=load_obj()
W0=json.load(open(D+'/rigs/default_weights.mhw'))['weights']
G=['root','hips','spine','chest','neck','head','shoulderL','upperArmL','foreArmL','handL','shoulderR','upperArmR','foreArmR','handR','thighL','shinL','footL','thighR','shinR','footR','jaw','fingersL','tipsL','thumbL','fingersR','tipsR','thumbR','lids']
GI={n:i for i,n in enumerate(G)}
BIND={'hips':(0,.98,0),'spine':(0,1.08,0),'chest':(0,1.28,0),'neck':(0,1.48,0),'head':(0,1.56,0)}
SH=np.array([.19,1.43,0]);EL=np.array([.19,1.15,0]);WR=np.array([.19,.895,0]);HP=np.array([.095,.93,0]);KN=np.array([.1,.49,.004]);AN=np.array([.102,.073,-.012])
LOWJAW={'jaw','special04','oris01','oris02','oris06.L','oris06.R','oris07.L','oris07.R'}
def gname(b):
    s=b[-1] if b[-2:] in('.L','.R') else ''
    n=b[:-2] if s else b
    if n=='orbicularis03': return 'lids'
    if b in LOWJAW or n.startswith('tongue'): return 'jaw'
    if n in('root','pelvis','spine05','spine04','spine03','spine02','spine01','breast'): return 'torso'
    if n in('neck01','neck02','neck03'): return 'neck'
    if n in('clavicle','shoulder01'): return 'shoulder'+s
    if n.startswith('upperarm'): return 'upperArm'+s
    if n.startswith('lowerarm'): return 'foreArm'+s
    if n=='wrist' or n.startswith('metacarpal'): return 'hand'+s
    if n.startswith('finger1'): return 'thumb'+s
    if n.startswith('finger'): return ('fingers' if n.endswith('-1') else 'tips')+s
    if n.startswith('upperleg'): return 'thigh'+s
    if n.startswith('lowerleg'): return 'shin'+s
    if n=='foot' or n.startswith('toe'): return 'foot'+s
    return 'head'
WG=np.zeros((N,len(G))); TOR=np.zeros(N)
for b,l in W0.items():
    g=gname(b)
    for v,w in l:
        if g=='torso': TOR[v]+=w
        else: WG[v,GI[g]]+=w
sm=lambda a,b,x: (lambda t:t*t*(3-2*t))(np.clip((x-a)/(b-a),0,1))
def rotab(a,b):
    a=a/np.linalg.norm(a);b=b/np.linalg.norm(b);v=np.cross(a,b);c=a@b
    K=np.array([[0,-v[2],v[1]],[v[2],0,-v[0]],[-v[1],v[0],0]])
    return np.eye(3)+K+K@K/(1+c)
def roty(t):
    c,s=np.cos(t),np.sin(t);return np.array([[c,0,s],[0,1,0],[-s,0,c]])
BODY=np.arange(13380)
def posed(P,shx=.19,info=False):
    """P: morphed dm coords -> metres, arms down, joints on the game skeleton"""
    y0=P[BODY,1].min(); hgt=P[BODY,1].max()-y0
    j0=lambda b:(bone(P,b)-[0,y0,0])
    s=(1.43-.93)/ (j0('upperarm01.L')[1]-j0('upperleg01.L')[1])   # torso sets the scale
    s=min(s,.93/j0('upperleg01.L')[1]*1.045)
    Q=(P-[0,y0,0])*s
    J=lambda b:bone(Q,b)
    ul,sa=J('upperleg01.L'),J('upperarm01.L')
    tz=-.029-J('neck01')[2]
    # torso: y warp hips->shoulder, then rigid shift above
    ys=np.array([ul[1],sa[1]]); yt=np.array([.93,1.43])
    k=(yt[1]-yt[0])/(ys[1]-ys[0])
    def torso(X):
        y=X[:,1]; ny=np.where(y<ys[0],y+yt[0]-ys[0],np.where(y>ys[1],y+yt[1]-ys[1],yt[0]+(y-ys[0])*k))
        return np.stack([X[:,0],ny,X[:,2]+tz],1)
    T=torso(Q)
    # head: keep it over the neck, not poking forward
    out=np.zeros_like(Q); tot=np.zeros(N)
    def add(n,X):
        w=WG[:,GI[n]]; out[:]+=w[:,None]*X; tot[:]+=w
    out+=TOR[:,None]*T; tot+=TOR
    for n in('neck','head','jaw','lids'): add(n,T)
    inf={'s':s,'k':k,'tz':tz,'H':hgt*s}
    for S,m in(('L',1),('R',-1)):
        M=np.array([m,1,1])
        sj,ej,wj=J('upperarm01.'+S),J('lowerarm01.'+S),J('wrist.'+S)
        sjT=torso(sj[None])[0]; st=np.array([shx,1.43,0])*M; et=np.array([shx,1.15,0])*M; wt=np.array([shx,.895,0])*M
        shift=st-sjT; shift[2]=0; 
        w=TOR+WG[:,GI['neck']]
        # shoulder girdle slides sideways with the joint, fading to the spine
        X=T.copy(); f=sm(.05,.16,abs(X[:,0]))[:,None]*sm(1.2,1.36,X[:,1])[:,None]*(np.sign(X[:,0])==m)[:,None]
        out+=(TOR[:,None])*f*shift
        add('shoulder'+S,T+shift*sm(.03,.15,abs(X[:,0]))[:,None])
        def seg(a,b,ta,tb,R0=np.eye(3)):
            d=b-a; R=rotab(d,tb-ta); L=np.linalg.norm(tb-ta)/np.linalg.norm(d)
            Y=(Q-a)@R.T; Y[:,1]*=L; return Y,R
        up,R1=seg(sj,ej,st,et)
        fo,R2=seg(ej,wj,et,wt)
        kn=J('finger3-1.'+S); R3=rotab(kn-wj,np.array([0,-1,0]))
        ha=(Q-wj)@R3.T
        th=(J('finger1-2.'+S)-wj)@R3.T
        # palm normal from the knuckle line: index to little finger should run front to back
        kl=((J('finger2-1.'+S)-J('finger5-1.'+S)))@R3.T
        tw=np.arctan2(kl[0],kl[2]); inf['tw'+S]=(tw,th)
        ha=ha@roty(-tw).T
        # forearm: twist progressively towards the wrist
        kl2=((J('finger2-1.'+S)-J('finger5-1.'+S)))@R2.T; tf=np.arctan2(kl2[0],kl2[2])
        t=np.clip(-fo[:,1]/.255,0,1); a=-tf*t
        fo=np.stack([fo[:,0]*np.cos(a)+fo[:,2]*np.sin(a),fo[:,1],-fo[:,0]*np.sin(a)+fo[:,2]*np.cos(a)],1)
        add('upperArm'+S,up+st); add('foreArm'+S,fo+et)
        for n in('hand','fingers','tips','thumb'): add(n+S,ha+wt)
        hj,kj,aj=J('upperleg01.'+S),J('lowerleg01.'+S),J('foot.'+S)
        ht=HP*M+[0,0,0]; kt=KN*M; at=AN*M
        # keep the thigh's root where the pelvis puts it
        hq=torso(hj[None])[0]; ht=np.array([hq[0],.93,hq[2]])
        tl,_=seg(hj,kj,ht,kt); sl,_=seg(kj,aj,kt,at)
        add('thigh'+S,tl+ht); add('shin'+S,sl+kt)
        td=J('toe2-1.'+S)-aj; tw=np.arctan2(td[0],td[2])-m*.12
        ft=(Q-[aj[0],0,aj[2]])@roty(-tw).T+[at[0],0,at[2]]
        add('foot'+S,ft)
    out/=np.maximum(tot,1e-6)[:,None]
    return (out,inf) if info else out
def weights(P):
    """final game-bone weights, the trunk split by height"""
    W=WG.copy(); y=P[:,1]
    sp=sm(1.0,1.14,y); ch=sm(1.17,1.33,y)
    W[:,GI['hips']]+=TOR*(1-sp); W[:,GI['spine']]+=TOR*sp*(1-ch); W[:,GI['chest']]+=TOR*ch
    return W/np.maximum(W.sum(1),1e-6)[:,None]
