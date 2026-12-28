import numpy as np, json, os
D=os.environ.get('MH_DATA','makehuman/makehuman/data')
def load_obj():
    V=[];VT=[];F=[];g=None
    for l in open(D+'/3dobjs/base.obj'):
        if l.startswith('v '): V.append([float(x) for x in l.split()[1:4]])
        elif l.startswith('vt '): VT.append([float(x) for x in l.split()[1:3]])
        elif l.startswith('g '): g=l.split()[1]
        elif l.startswith('f '):
            c=[p.split('/') for p in l.split()[1:]]
            F.append((g,[int(p[0])-1 for p in c],[int(p[1])-1 for p in c]))
    return np.array(V),np.array(VT),F
N=19158
_c={}
def tgt(p):
    if p in _c: return _c[p]
    d=np.zeros((N,3))
    f=D+'/targets/'+p+'.target'
    for l in open(f):
        if l[0]=='#' or not l.strip(): continue
        a=l.split(); d[int(a[0])]=[float(a[1]),float(a[2]),float(a[3])]
    _c[p]=d
    return d
SK=json.load(open(D+'/rigs/default.mhskel'))
def joint(V,name):
    return V[SK['joints'][name]].mean(0)
def bone(V,b): return joint(V,SK['bones'][b]['head'])
def macro(g,age='young',mus=0,wt=0,eth=(1/3,1/3,1/3),prop=0.6,height=0):
    d=np.zeros((N,3))
    for e,w in zip(('african','asian','caucasian'),eth):
        if w: d+=w*tgt(f'macrodetails/{e}-{g}-{age}')
    mw={'averagemuscle':1-abs(mus)}; mw['maxmuscle' if mus>0 else 'minmuscle']=abs(mus)
    ww={'averageweight':1-abs(wt)}; ww['maxweight' if wt>0 else 'minweight']=abs(wt)
    for m,a in mw.items():
        for w,b in ww.items():
            if a*b==0: continue
            d+=a*b*tgt(f'macrodetails/universal-{g}-{age}-{m}-{w}')
            if prop: d+=a*b*prop*tgt(f'macrodetails/proportions/{g}-{age}-{m}-{w}-idealproportions')
            if height: d+=a*b*abs(height)*tgt(f"macrodetails/height/{g}-{age}-{m}-{w}-{'maxheight' if height>0 else 'minheight'}")
    return d
