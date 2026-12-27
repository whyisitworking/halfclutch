import pickle, numpy as np
import sys
from eval import Y, K, D, NEWER
new=pickle.load(open('cache/eval-%s.pkl' % ('old' if 'old' in sys.argv else 'new'),'rb')); q=new.argmax(1); s=Y<3
def line(n,m):
    a=q[m]; y=Y[m]; ok=y<3; red=a==0; g=a==1
    print(f"{n:14s} {m.sum():4d} | right on sure {np.mean(a[ok]==y[ok])*100:3.0f}% | red {red.sum():3d}: mistake {(y[red]==0).sum()} unsure {(y[red]==3).sum()} fine {(y[red]==2).sum()} good {(y[red]==1).sum()} ; caught {(y[red]==0).sum()}/{(y==0).sum()} | green {g.sum():3d}: good {(y[g]==1).sum()} unsure {(y[g]==3).sum()} fine {(y[g]==2).sum()} MISTAKE {(y[g]==0).sum()} ; found {(y[g]==1).sum()}/{(y==1).sum()}")
allm=np.ones(len(Y),bool); line('all',allm); line('A to K',~NEWER); line('L to P',NEWER)
for k in ('up','down','pull','press','brake','held','steady','roll','gas','lift','away'): line(k,K==k)
print('red only above:')
for t in (.4,.5,.55,.6,.7):
    r=(q==0)&(new[:,0]>=t); print(t,r.sum(),'mistakes',(Y[r]==0).sum(),'unsure',(Y[r]==3).sum(),'fine/good',((Y[r]==1)|(Y[r]==2)).sum())
