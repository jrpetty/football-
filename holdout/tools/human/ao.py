import pickle,numpy as np,struct
from pose import *
D_=pickle.load(open('bake.pkl','rb'));P=D_['B']['male'];tri=D_['VI'][D_['tri']]
EY=tri.tolist()
for g,v,_ in F:
    if g in('helper-l-eye','helper-r-eye','helper-upper-teeth','helper-lower-teeth'):
        EY.append(v[:3]); 
        if len(v)==4: EY.append([v[0],v[2],v[3]])
EY=np.array(EY)
open('ao.bin','wb').write(struct.pack('<II',N,len(EY))+P.astype('<f4').tobytes()+EY.astype('<u4').tobytes())
b=P[:13380]
m=b[(abs(b[:,0])<.003)&(b[:,2]>.03)&(b[:,1]>1.53)]; ids=np.where((abs(b[:,0])<.003)&(b[:,2]>.03)&(b[:,1]>1.53))[0]
o=np.argsort(-m[:,1])
for i in o: print(ids[i],m[i].round(4), 'jaw %.2f'%WG[ids[i],20],end=' | ')
