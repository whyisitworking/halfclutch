"""How well do the trees judge if they must answer sooner? (after curve.py)"""
from curve import *
def feats(c):
    """Only what is known c tenths of a second before today's judging: the rest stands still at its last value."""
    w=W.copy(); n=w.shape[2]
    if c: w[:,:,n-c:]=w[:,:,n-c-1:n-c]
    x=np.array([np.r_[np.concatenate([np.r_[p.mean(1),p.min(1),p.max(1),p[:,-1]] for p in (m[:,a:b] for a,b in ((0,50),(50,80),(80,95),(95,100),(100,115)))]),X[i,-(X.shape[1]-180):]] for i,m in enumerate(w)])
    tune.W,tune.X=w,x; return tune.rich().astype(np.float32)
def job(a): c,h=a; f=feats(c); tr=np.where((D!=h)&(Y<3))[0]; te=np.where(D==h)[0]; return a,te,sum(fit(f,tr,te,q,s) for q in bestc(h,2) for s in (0,1))/4
if __name__=='__main__':
    assert np.allclose(feats(0),F,atol=1e-4); P={}
    with ProcessPoolExecutor(9) as ex:
        for (c,h),te,p in ex.map(job,[(c,h) for c in (0,5,10,15,20,25) for h in N]): P.setdefault(c,np.zeros((len(Y),3)))[te]=p
    G={'accelerator':np.isin(K,['pull','press','gas']),'changes up':K=='up','braking':K=='brake'}
    for c,p in P.items():
        q=p.argmax(1); tell(f'judged {1.5-c/10:+.1f} s after the moment',p); print('    mistakes caught:',{n:f"{((q==0)&(Y==0)&m).sum()}/{((Y==0)&m).sum()}, wrong reds {((q==0)&((Y==1)|(Y==2))&m).sum()}" for n,m in G.items()})
    print('always saying "fine" would be right on',round(np.mean(Y[Y<3]==2)*100),'% of the sure ones')
