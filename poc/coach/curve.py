"""What does each extra drive add, and does a neural network catch up? Every score is on a drive the model never saw. (after tune.py go)"""
import sys,os,time,glob,pickle; sys.argv=['x']; os.chdir(os.path.dirname(os.path.abspath(__file__)))
import numpy as np, tune
from run5 import ap
from concurrent.futures import ProcessPoolExecutor
S_='cache/'
if not os.path.exists(S_+'curve.npz'):   # delete it when there are new marks
    import eval as E; w,x=E.cuts_all(); tune.W,tune.X=w,x; np.savez(S_+'curve.npz',W=w.astype(np.float32),X=x.astype(np.float32),F=tune.rich().astype(np.float32),Y=E.Y,D=E.D,K=E.K)
z=np.load(S_+'curve.npz'); W,X,F,Y,D,K=(z[k] for k in 'WXFYDK'); N=list('ABCDEFGHI')   # the drives the settings were chosen on
k_=np.isin(D,N); W,X,F,Y,D,K=(a[k_] for a in (W,X,F,Y,D,K)); KI=np.eye(len(set(K)))[np.unique(K,return_inverse=True)[1]]
CF=tune.configs(48); SS=pickle.load(open('cache/tune.pkl','rb'))[1]
def fit(FF,tr,te,c,seed): tune.FE={'plain':FF,'rich':FF}; tune.Y=Y; return tune.run(tr,te,c,seed)
def bestc(h,n=3): return [CF[i] for i in np.argsort(-SS[:,N.index(h)])[:n]]
def sub(h,k,r):
    o=[x for x in N if x!=h]; return list(np.random.default_rng(1000*r+N.index(h)).permutation(o)[:k])
def tree(a): h,k,r=a; tr=np.where(np.isin(D,sub(h,k,r))&(Y<3))[0]; te=np.where(D==h)[0]; return a,te,sum(fit(F,tr,te,c,s) for c in bestc(h,2) for s in (0,1))/4
# ---- networks
import torch,torch.nn as nn,torch.nn.functional as Fn
torch.set_num_threads(1)
class Enc(nn.Module):
    def __init__(s,h=32): super().__init__(); s.a=nn.Conv1d(9,h,7,2,3); s.b=nn.Conv1d(h,h,5,2,2); s.c=nn.Conv1d(h,h,5,2,2); s.d=nn.Conv1d(h,h,3,1,1)
    def forward(s,x): x=Fn.relu(s.a(x)); x=Fn.relu(s.b(x)); x=Fn.relu(s.c(x)); x=Fn.relu(s.d(x))+x; return torch.cat([x.mean(2),x.amax(2),x[:,:,-1]],1)
def series():
    import live as L; o={}
    for f in glob.glob('cache/*-live.npz'):
        d=dict(np.load(f)); s=np.stack([d[k]/v for k,v in L.SCALE.items()]); o[os.path.basename(f)[:-9]]=np.vstack([s,np.clip(d['rpm']/np.maximum(d['speed'],4)/60,0,3)]).astype(np.float32)
    return o
def pre(h,seed=0):
    """What comes in the next 3 s, learnt from all driving but the drive kept out: no judgements needed."""
    A,B=[],[]
    for n,s in series().items():
        if n==h: continue
        for t in range(115,s.shape[1]-30,6):
            if s[0,t-30:t+30].max()*40<3: continue
            A.append((n,t))
    ser=series(); torch.manual_seed(seed); e=Enc(); hd=nn.Sequential(nn.Linear(96,64),nn.ReLU(),nn.Linear(64,15)); o=torch.optim.AdamW([*e.parameters(),*hd.parameters()],2e-3)
    xs=torch.tensor(np.stack([ser[n][:,t-115:t] for n,t in A])); ys=torch.tensor(np.stack([np.concatenate([ser[n][:5,t+10*i:t+10*i+10].mean(1)-(ser[n][:5,t-1] if 1 else 0) for i in range(3)]) for n,t in A])); ys=ys/ys.std(0)
    for ep in range(4):
        for i in torch.randperm(len(xs)).split(128): l=Fn.smooth_l1_loss(hd(e(xs[i])),ys[i]); o.zero_grad(); l.backward(); o.step()
    return e,len(xs),float(l)
def net(e,tr,te,seed,ep=50,lr=2e-3):
    torch.manual_seed(seed); e=e or Enc(); hd=nn.Sequential(nn.Dropout(.3),nn.Linear(96+KI.shape[1],48),nn.ReLU(),nn.Dropout(.3),nn.Linear(48,3)); o=torch.optim.AdamW([dict(params=e.parameters(),lr=lr/2),dict(params=hd.parameters())],lr,weight_decay=.03)
    w_=torch.tensor(W); k_=torch.tensor(KI,dtype=torch.float32); y=torch.tensor(Y); n=np.bincount(Y[tr],minlength=3); cw=torch.tensor((len(tr)/3/n)**.5,dtype=torch.float32); T=torch.tensor(tr)
    for _ in range(ep):
        for i in T[torch.randperm(len(T))].split(48):
            x=w_[i]*(1+.05*torch.randn(len(i),9,1))+.03*torch.randn(len(i),9,115); l=Fn.cross_entropy(hd(torch.cat([e(x),k_[i]],1)),y[i],weight=cw,label_smoothing=.05); o.zero_grad(); l.backward(); o.step()
    e.eval(); hd.eval()
    with torch.no_grad(): return Fn.softmax(hd(torch.cat([e(w_[te]),k_[te]],1)),1).numpy()
def nets(a):
    h,k,seed=a; tr=np.where(np.isin(D,sub(h,k,0))&(Y<3))[0]; te=np.where(D==h)[0]; r={'net':net(None,tr,te,seed)}
    if k==8:
        import copy; e,n,l=pre(h,seed);
        with torch.no_grad(): em=np.concatenate([e(torch.tensor(W[i:i+256])).numpy() for i in range(0,len(W),256)])
        r['net, first taught on unjudged driving']=net(copy.deepcopy(e),tr,te,seed)
        r['trees + what the net saw']=sum(fit(np.c_[F,em],tr,te,c,seed) for c in bestc(h,2))/2; r['trees alone']=sum(fit(F,tr,te,c,seed) for c in bestc(h,2))/2
    return a,te,r
def tell(n,P):
    q=P.argmax(1); s=Y<3; red=q==0; print(f"{n:42s} score {ap(P,Y):.3f} | right on sure {np.mean((q==Y)[s])*100:.0f}% | of mistakes caught {(red&(Y==0)).sum()}/{(Y==0).sum()} | red wrong {(red&((Y==1)|(Y==2))).sum()}",flush=True)
if __name__=='__main__':
    t=time.time()
    with ProcessPoolExecutor(9) as ex:
        R={}
        for (h,k,r),te,p in ex.map(tree,[(h,k,r) for k in (1,2,4,6,8) for r in range(4 if k<8 else 2) for h in N],chunksize=2): R.setdefault((k,r),np.zeros((len(Y),3)))[te]=p
        for k in (1,2,4,6,8):
            v=[ap(R[q],Y) for q in R if q[0]==k]; ok=[np.mean((R[q].argmax(1)==Y)[Y<3])*100 for q in R if q[0]==k]; print(f'trees, taught on {k} drives: score {np.mean(v):.3f} ({min(v):.3f}-{max(v):.3f}), right on sure {np.mean(ok):.0f}%',flush=True)
        print(round(time.time()-t),'s'); Q={}
        for (h,k,s),te,r in ex.map(nets,[(h,k,s) for k in (8,4,2) for s in (0,1) for h in N]):
            for n,p in r.items(): Q.setdefault((k,n),np.zeros((len(Y),3)))[te]+=p/2
        for (k,n),p in Q.items(): tell(f'{k} drives: {n}',p)
        a,b=Q[(8,'trees alone')],Q[(8,'net, first taught on unjudged driving')]; tell('8 drives: trees and that net, averaged',(a+b)/2)
        pickle.dump((R,Q),open(S_+'curve.pkl','wb')); print(round(time.time()-t),'s')
