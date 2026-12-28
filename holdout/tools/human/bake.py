from pose import *
import struct
SX={'male':.196,'female':.186}
def shrink(P,g): return P
def ps(d,g): return posed(V0+d,SX[g])
base={g:macro(g,mus=(.25 if g=='male' else 0),wt=(-.1 if g=='female' else 0)) for g in('male','female')}
B={g:ps(base[g],g) for g in base}
dense=[('F',B['female']-B['male'])]
VAR={'fat':dict(wt=.9),'thin':dict(wt=-.9),'mus':dict(mus=.95),'old':dict(age='old')}
for g,p in(('male','M'),('female','F')):
    for n,kw in VAR.items():
        d=macro(g,**kw); 
        if n=='old': d=macro(g,age='old')
        dense.append((p+n,ps(d,g)-B[g]))
def S(*n): return sum(tgt(x) for x in n)
LR=lambda t:(t.replace('#','l'),t.replace('#','r'))
ex='expression/units/caucasian/'
faces={
 'af':macro('male',eth=(1,0,0))-macro('male'),'as':macro('male',eth=(0,1,0))-macro('male'),'ca':macro('male',eth=(0,0,1))-macro('male'),
 'square':S('head/head-square'),'round':S('head/head-round'),'oval':S('head/head-oval'),'tri':S('head/head-triangular'),'inv':S('head/head-invertedtriangular'),
 'noseW':S('nose/nose-scale-horiz-incr'),'noseL':S('nose/nose-scale-vert-incr'),'noseD':S('nose/nose-scale-depth-incr'),'hump':S('nose/nose-hump-incr'),'tip':S('nose/nose-point-up'),
 'lips':S('mouth/mouth-upperlip-volume-incr','mouth/mouth-lowerlip-volume-incr'),'mouthW':S('mouth/mouth-scale-horiz-incr'),
 'eyeS':S(*LR('eyes/#-eye-scale-incr')),'bag':S(*LR('eyes/#-eye-bag-incr')),'browD':S('eyebrows/eyebrows-trans-down'),'browF':S('eyebrows/eyebrows-trans-forward'),
 'cheekB':S(*LR('cheek/#-cheek-bones-incr')),'gaunt':S(*LR('cheek/#-cheek-volume-decr'),*LR('cheek/#-cheek-inner-decr')),
 'chin':S('chin/chin-prominent-incr'),'chinW':S('chin/chin-width-incr'),'fatF':S('head/head-fat-incr'),
 'smile':S(ex+'mouth-corner-puller'),'blink':S(ex+'eye-left-closure',ex+'eye-right-closure'),'frown':S(ex+'eyebrows-left-down',ex+'eyebrows-right-down'),'worry':S(ex+'eyebrows-left-inner-up',ex+'eyebrows-right-inner-up'),
 'snarl':S(ex+'mouth-elevation',ex+'nose-compression'),'open':S(ex+'mouth-open'),
}
HW=weights(B['male']); headish=HW[:,GI['head']]+HW[:,GI['jaw']]+HW[:,GI['lids']]+HW[:,GI['neck']]*.6
fd={}
for n,d in faces.items():
    x=ps(base['male']+d,'male')-B['male']; x*=np.clip(headish,0,1)[:,None]; x[abs(x).max(1)<2e-4]=0; fd[n]=x
# ---- topology
tris={}
def T(groups):
    o=[]
    for g,v,t in F:
        if g in groups:
            q=list(zip(v,t)); o.append([q[0],q[1],q[2]])
            if len(q)==4:o.append([q[0],q[2],q[3]])
    return o
bt=T(('body',)); print('body tris',len(bt)); tt=T(('helper-upper-teeth','helper-lower-teeth')); print('teeth',len(tt)); la=T([f'helper-{s}-eyelashes-{k}' for s in'lr' for k in(1,2)]); print('lashes',len(la))
key={}; VI=[];UV=[]
def vid(c):
    if c not in key: key[c]=len(VI); VI.append(c[0]); UV.append(VT[c[1]])
    return key[c]
bi=np.array([[vid(c) for c in t] for t in bt]); VI=np.array(VI);UV=np.array(UV)
# smooth the chest (always clothed) so shirts lie well over it
def lap(P,mask,it):
    nb=[set() for _ in range(N)]
    for g,v,t in F:
        if g=='body':
            for a in range(len(v)): nb[v[a]].update((v[a-1],v[(a+1)%len(v)]))
    ids=np.where(mask)[0]
    for _ in range(it):
        Q=P.copy()
        for i in ids: Q[i]=P[i]*.4+P[list(nb[i])].mean(0)*.6
        P=Q
    return P
for g in B:
    P=B[g]; m=np.zeros(N,bool); m[:13380]=(HW[:13380,GI['chest']]+HW[:13380,GI['spine']]>.6)&(abs(P[:13380,1]-1.28)<.12)&(P[:13380,2]>.03)
    P=lap(P,m,16 if g=='female' else 6)
    # plain chests: nothing shows through a shirt
    b=P[:13380]; c=np.where((abs(b[:,1]-1.27)<.13)&(b[:,0]>.05)&(b[:,0]<.13))[0]; k=c[b[c,2].argmax()]; q=P[k]; print(g,'chest point',q)
    d=np.minimum(np.linalg.norm(P-q,axis=1),np.linalg.norm(P-q*[-1,1,1],axis=1)); m=np.zeros(N,bool); m[:13380]=d[:13380]<.032
    P=lap(P,m,150)
    # settle the shoulder and armpit after bringing the arms down
    d=np.minimum(np.linalg.norm(P-[SX[g],1.43,0],axis=1),np.linalg.norm(P-[-SX[g],1.43,0],axis=1)); m=np.zeros(N,bool); m[:13380]=d[:13380]<.095
    B[g]=lap(P,m,7)
dense[0]=('F',B['female']-B['male'])
W=weights((B['male']+B['female'])/2)[VI]
np.savez('raw.npz',VI=VI,UV=UV,tri=bi,W=W,P=B['male'][VI],PF=B['female'][VI])
open('simp.bin','wb').write(struct.pack('<II',len(VI),len(bi))+B['male'][VI].astype('<f4').tobytes()+B['female'][VI].astype('<f4').tobytes()+bi.astype('<u4').tobytes()+W.astype('<f4').tobytes())
import pickle; pickle.dump(dict(B=B,dense=dense,fd=fd,tt=tt,la=la,VI=VI,UV=UV,W=W,tri=bi),open('bake.pkl','wb'))
# eyes
for g in B:
    e=sorted({i for gg,v,_ in F if gg=='helper-l-eye' for i in v}); P=B[g][e]; print(g,'eye c',P.mean(0),'r',(P.max(0)-P.min(0))/2, len(e))
    P=B[g][:13380]; f=P[abs(P[:,0])<.004]; f=f[f[:,2]>0]; f=f[f[:,1]>1.5]; print(' nose tip',f[f[:,2].argmax()],'crown',P[:,1].max(),'head w',abs(P[P[:,1]>1.7][:,0]).max())
print('area',0)
