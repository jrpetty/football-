// gcc -O3 -shared -fPIC raster.c -o raster.so
#include <math.h>
#include <string.h>
// Paint triangles in texture space, interpolating k numbers per corner.
void raster(int n, int nt, const int* tri, const float* uv, const float* at, int k, const int* corner, float* out, unsigned char* cov) {
  for (int t = 0; t < nt; t++) {
    const float *a = uv + corner[t*3]*2, *b = uv + corner[t*3+1]*2, *c = uv + corner[t*3+2]*2;
    float ax=a[0]*n, ay=(1-a[1])*n, bx=b[0]*n, by=(1-b[1])*n, cx=c[0]*n, cy=(1-c[1])*n;
    float D=(bx-ax)*(cy-ay)-(cx-ax)*(by-ay);
    if (fabsf(D)<1e-9f) continue;
    int x0=(int)floorf(fminf(ax,fminf(bx,cx))), x1=(int)ceilf(fmaxf(ax,fmaxf(bx,cx)));
    int y0=(int)floorf(fminf(ay,fminf(by,cy))), y1=(int)ceilf(fmaxf(ay,fmaxf(by,cy)));
    if(x0<0)x0=0; if(y0<0)y0=0; if(x1>n)x1=n; if(y1>n)y1=n;
    const float *A=at+(long)tri[t*3]*k,*B=at+(long)tri[t*3+1]*k,*C=at+(long)tri[t*3+2]*k;
    const float e=-1e-4f;
    for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++){
      float X=x+.5f,Y=y+.5f;
      float u=((X-ax)*(cy-ay)-(cx-ax)*(Y-ay))/D, v=((bx-ax)*(Y-ay)-(X-ax)*(by-ay))/D;
      if(u<e||v<e||u+v>1-e) continue;
      long i=(long)y*n+x; float w=1-u-v;
      for(int j=0;j<k;j++) out[i*k+j]=A[j]*w+B[j]*u+C[j]*v;
      cov[i]=1;
    }
  }
}
// Grow the painted area outwards so mip-maps never pull in the empty ground.
void dilate(int n, int k, float* im, unsigned char* cov, int steps, unsigned char* tmp) {
  for (int s=0;s<steps;s++){
    memcpy(tmp,cov,(long)n*n);
    for(int y=0;y<n;y++)for(int x=0;x<n;x++){ long i=(long)y*n+x; if(tmp[i])continue; int c=0; float a[16]={0};
      for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){int X=x+dx,Y=y+dy; if(X<0||Y<0||X>=n||Y>=n)continue; long q=(long)Y*n+X; if(!tmp[q])continue; c++; for(int j=0;j<k;j++)a[j]+=im[q*k+j];}
      if(c){for(int j=0;j<k;j++)im[i*k+j]=a[j]/c; cov[i]=1;} }
  }
}
