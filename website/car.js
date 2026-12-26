// The see-through car (drawn, not decided): the driving seen through the car's body, from three places the driver can
// switch between. What works is drawn in ink; the body, the cabin, the wheels and the road are translucent panels
// without outlines. Metres, from the middle of the front axle: x to the car's right, y ahead, z up. Shaped by hand
// after a Verna; the pedals and the engine are larger than life, and the gearbox's side is assumed.
const CAR=(()=>{
const W=390,H=346;let g,P,list=[],lay=0,cam,mid,u=1,goal=1;
const V={sill:["Low at the door","Kneeling by the open door. The pedals are nearest.",[1.36,-1.9,.8],[.06,-.25,.49],.98],
door:["Driver’s door","From the rear corner of the driver's door, down at the pedals, with the engine beyond.",[1.46,-1.9,1.44],[.05,-.14,.52],.95],
eye:["Driver’s eyes","Down through the dashboard. The pedals lie left to right as your feet know them.",[.32,-1.8,1.6],[.2,-.2,.36],.86],
// straight at the engine, so near that its cylinders stand where the engine drawing has them; that drawing then takes over
engine:["Engine","The engine alone, as drawn before the car.",[.259,-.72,.55],[.259,.38,.55],.653]},O=['sill','door','eye','engine'],MID={sill:-34,door:-42,eye:-42,engine:9.5},LAST=3;
// how much of the car is left on the way to the engine, and how much of the engine drawing has come
const ramp=(a,b)=>{const k=Math.max(0,Math.min(1,(u-a)/(b-a)));return k*k*(3-2*k)},left=()=>1-ramp(2.1,2.7),drawn=()=>ramp(2.72,2.98);

function place(){const i=Math.min(LAST-1,Math.max(0,Math.floor(u))),t=i==2?Math.min(1,(u-2)/.74):u-i,A=V[O[i]],B=V[O[i+1]],m=(a,b)=>a.map((x,j)=>x+(b[j]-x)*t);cam={e:m(A[2],B[2]),t:m(A[3],B[3]),f:A[4]+(B[4]-A[4])*t};mid=215+MID[O[i]]+(MID[O[i+1]]-MID[O[i]])*t}
const sub=(a,b)=>[a[0]-b[0],a[1]-b[1],a[2]-b[2]],dot=(a,b)=>a[0]*b[0]+a[1]*b[1]+a[2]*b[2],cr=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]],nm=a=>{const l=Math.hypot(...a);return a.map(x=>x/l)};
let F,X,U,FL;function look(){F=nm(sub(cam.t,cam.e));X=nm(cr(F,[0,.0001,1]));U=cr(X,F);FL=W/cam.f}
const vw=p=>{const d=sub(p,cam.e);return[dot(d,X),dot(d,U),dot(d,F)]},N=.12,sc=v=>[W/2+v[0]/v[2]*FL,mid-v[1]/v[2]*FL];

const REF=1.75;let al=1,base=null,seq=0; // al: how much of what is drawn next is there; base: its depth, when it is to keep its order
const deep=z=>base==null?z:base-1e-5*seq++;
function line(pts,col,w=1,a=1){if(al<.01||a<=0)return;a*=al;const v=pts.map(vw);let z=0;v.forEach(p=>z+=p[2]);z/=v.length;list.push({k:0,v,col,w:w*Math.max(.55,Math.min(1.5,REF/Math.max(.3,z))),a,z:deep(z),lay})}
// strokes of one width in metres (or, with px, on the screen) laid down as one shape, so that crossings do not darken
function strokes(paths,col,w,a,px){if(al<.01||a<=0)return;const v=paths.map(p=>p.map(vw));if(v.some(p=>p.some(q=>q[2]<N)))return;let z=0;v.forEach(p=>z+=p[0][2]/v.length);list.push({k:3,v,col,w:px?w:w*FL/z,a:a*al,z:deep(z),lay})}
function face(pts,fill,col,w=1,a=1,fa=1){if(al<.01)return;a*=al;fa*=al;const v=pts.map(vw);if(v.some(p=>p[2]<N))return;let z=0;v.forEach(p=>z+=p[2]);list.push({k:1,v,fill,col,w,a,fa,z:deep(z/v.length),lay})}
// one translucent panel: its pieces are filled as one shape, so no seams show; darker the more it is seen edge on
function panel(quads,a,col){const vs=[];let z=0,tn=0,c=0;for(const Q of quads){const v=Q.map(vw);if(v.some(p=>p[2]<N))continue;const n=cr(sub(v[2],v[0]),sub(v[v.length-1],v[1])),l=Math.hypot(...n)||1;let m=[0,0,0];v.forEach(p=>m=m.map((x,j)=>x+p[j]/v.length));const ml=Math.hypot(...m);tn+=1-Math.abs(dot(n,m))/l/ml;z+=m[2];c++;let w=v.map(sc),ar=0;w.forEach((p,i)=>{const o=w[(i+1)%w.length];ar+=p[0]*o[1]-o[0]*p[1]});if(ar<0)w.reverse();vs.push(w)}if(c)list.push({k:2,v:vs,fill:col||P.i,fa:Math.min(.9,a*(.55+1.3*Math.pow(tn/c,1.5))),z:z/c,lay})}
function hoop(pts,inn,a){const n=pts.length,Q=[];for(let i=0;i<n;i++){const j=(i+1)%n;Q.push([pts[i],pts[j],inn[j],inn[i]])}panel(Q,a)}

function flush(){const rest=left();for(const o of list)if(o.k==2)o.fa*=rest;list.sort((a,b)=>a.lay-b.lay||b.z-a.z);g.lineJoin=g.lineCap='round';let faded=0;for(const o of list){if(!faded&&o.lay>1){faded=1;shellOver();g.globalAlpha=1;for(const[y0,y1]of[[0,70],[H,H-70]]){const G=g.createLinearGradient(0,y0,0,y1);G.addColorStop(0,P.p);G.addColorStop(1,P.clear);g.fillStyle=G;g.fillRect(0,Math.min(y0,y1),W,70)}}g.beginPath();
 if(o.k==3){for(const p of o.v)p.forEach((q,i)=>i?g.lineTo(...sc(q)):g.moveTo(...sc(q)));g.lineCap='butt';g.lineJoin='round';g.globalAlpha=o.a;g.strokeStyle=o.col;g.lineWidth=o.w;g.stroke();g.lineCap='round'}else if(o.k==2){for(const w of o.v){w.forEach((p,i)=>i?g.lineTo(...p):g.moveTo(...p));g.closePath()}g.globalAlpha=o.fa;g.fillStyle=o.fill;g.fill()}else if(o.k){o.v.forEach((p,i)=>{const s=sc(p);i?g.lineTo(...s):g.moveTo(...s)});g.closePath();if(o.fill){g.globalAlpha=o.fa;g.fillStyle=o.fill;g.fill()}if(o.col){g.globalAlpha=o.a;g.strokeStyle=o.col;g.lineWidth=o.w;g.stroke()}}
 else{let on=0;for(let i=1;i<o.v.length;i++){let a=o.v[i-1],b=o.v[i];if(a[2]<N&&b[2]<N){on=0;continue}if(a[2]<N||b[2]<N){const t=(N-a[2])/(b[2]-a[2]),m=a.map((x,j)=>x+(b[j]-x)*t);if(a[2]<N){a=m;on=0}else b=m}if(!on)g.moveTo(...sc(a));g.lineTo(...sc(b));on=1}
 g.globalAlpha=o.a;g.strokeStyle=o.col;g.lineWidth=o.w;g.stroke()}}g.globalAlpha=1;list=[]}

function sp(p,n=6){const o=[];for(let i=0;i<p.length-1;i++){const a=p[i-1]||p[i],b=p[i],d=p[i+1],e=p[i+2]||d;for(let k=0;k<n;k++){const t=k/n;o.push(b.map((_,j)=>.5*(2*b[j]+(d[j]-a[j])*t+(2*a[j]-5*b[j]+4*d[j]-e[j])*t*t+(3*b[j]-a[j]-3*d[j]+e[j])*t*t*t)))}}o.push(p[p.length-1]);return o}
// ---- the body: a sedan after the 2011-17 Verna, as one smooth skin. Each station along the car is a rounded section; what
// faces the light is pale, what turns away is darker, and the whole skin is laid over the picture as one sheet
const PT=.31,along=(c,y)=>{for(let i=0;i<c.length-1;i++)if(y<=c[i][0]&&y>=c[i+1][0]){const t=(c[i][0]-y)/(c[i][0]-c[i+1][0]);return c[i][1]+(c[i+1][1]-c[i][1])*t}return y>c[0][0]?c[0][1]:c[c.length-1][1]};
const DECK=sp([[.9,.58],[.885,.655],[.83,.72],[.7,.775],[.4,.85],[0,.915],[-.3,.95],[-.5,.965],[-1.2,.97],[-2.2,1],[-2.9,1.045],[-3.25,1.06],[-3.42,1.03],[-3.5,.93],[-3.54,.62]],8),
 ROOF=sp([[-.42,.95],[-.62,1.075],[-.95,1.27],[-1.22,1.395],[-1.6,1.46],[-2.05,1.445],[-2.4,1.36],[-2.75,1.19],[-3.05,1.05]],8);
const half=y=>y>.02?.855*Math.pow(Math.max(0,1-Math.pow((y-.02)/.885,3)),1/2.4):y<-2.75?.855*Math.pow(Math.max(0,1-Math.pow((-2.75-y)/.80,3.4)),1/3):.855;
const foot=y=>{for(const w of[0,-2.57]){const d=y-w;if(Math.abs(d)<.375)return PT+Math.sqrt(.1407-d*d)}return .21+(y>.4?(y-.4)*.1:0)};
const MIDZ=.63,pw=(x,e)=>Math.sign(x)*Math.pow(Math.abs(x),e);
// v: 0 the middle of the bonnet, 1 the widest line, 2 the sill
const skin=(y,v)=>{const w=half(y);if(v<=1){const a=(1-v)*Math.PI/2;return[w*pw(Math.cos(a),.42),y,MIDZ+Math.max(.0,along(DECK,y)-MIDZ)*pw(Math.sin(a),.5)]}const k=v-1,z0=Math.min(foot(y),.688),top=Math.max(MIDZ,z0);return[w*(1-.05*k*k),y,top+(z0-top)*k]};
const cabin=(y,v)=>{const a=(1-v)*Math.PI/2,b=along(DECK,y)-.02,s=pw(Math.sin(a),.62),lean=1-.27*s,r=Math.max(b,along(ROOF,y)),w=Math.min(.80,half(y)-.045)*(y>-.7?1-.10*(y+.7)/.28:y<-2.6?1-.10*(-2.6-y)/.45:1);return[w*pw(Math.cos(a),.36)*lean,y,b+(r-b)*s]};
const YS=[.9,.89,.87,.84,.8,.74,.66,.56,.46,.376,.374,.34,.29,.22,.14,.05,-.05,-.14,-.22,-.29,-.34,-.374,-.376,-.45,-.7,-1,-1.3,-1.6,-1.9,-2.19,-2.196,-2.23,-2.28,-2.35,-2.43,-2.52,-2.62,-2.71,-2.79,-2.86,-2.91,-2.944,-2.946,-3.05,-3.17,-3.28,-3.37,-3.44,-3.49,-3.52,-3.54],
 YC=[-.42,-.5,-.6,-.72,-.85,-1,-1.12,-1.22,-1.4,-1.6,-1.68,-1.9,-2.1,-2.28,-2.4,-2.55,-2.7,-2.85,-3.0];
const VS=[0,.18,.36,.5,.6,.68,.75,.81,.87,.93,1,1.25,1.5,1.75,2],VC=[0,.25,.45,.58,.67,.75,.82,.9,1];
// [corners, glass]: the right half; the left is its mirror
const SKIN=[];for(let i=0;i<YS.length-1;i++)for(let j=0;j<VS.length-1;j++){const a=YS[i],b=YS[i+1],m=(a+b)/2,v=(VS[j]+VS[j+1])/2;if(m<-.43&&m>-2.96&&v<.87)continue; // the cabin is open below its roof
 const lamp=m>.42&&m<.84&&v>.75&&v<.95?1:m<-3.1&&m>-3.5&&v>.6&&v<1?1:0,door=m<-.45&&m>-2.7?1:0; // both doors on the driver's side are left out, where one looks in
 SKIN.push([[skin(a,VS[j]),skin(b,VS[j]),skin(b,VS[j+1]),skin(a,VS[j+1])],lamp,door])}
for(let i=0;i<YC.length-1;i++)for(let j=0;j<VC.length-1;j++){const a=YC[i],b=YC[i+1],m=(a+b)/2,v=(VC[j]+VC[j+1])/2,post=v>.58&&v<.75,mid=m<-1.6&&m>-1.68,front=m>-1.17,back=m<-2.4,glass=front?v<.62||v>.75:back?v<.6:v>.75&&!mid;SKIN.push([[cabin(a,VC[j]),cabin(b,VC[j]),cabin(b,VC[j+1]),cabin(a,VC[j+1])],glass&&!(post&&front)?1:0,m>-2.7&&v>.75?1:0])}
const FACES=[...SKIN.map(([q,g_,d])=>[q,g_,d]),...SKIN.map(([q,g_])=>[q.map(a=>[-a[0],a[1],a[2]]).reverse(),g_,0])].map(([q,gl,d])=>{const n=cr(sub(q[2],q[0]),sub(q[3],q[1])),l=Math.hypot(...n)||1,c=[0,1,2].map(j=>q.reduce((s,p)=>s+p[j],0)/4),o=[c[0],0,c[2]-.6];let m=n.map(x=>x/l);const y=c[1]>.5?1:c[1]<-3.2?-1:0;if(m[0]*o[0]+m[2]*o[2]+m[1]*y*.5<0)m=m.map(x=>-x);return{q,gl,d,n:m,c}});
const SUN=nm([.35,.25,1]);const sheets=[null,null];let sheetOf='';
function hexa(h){return h[0]=='#'?[1,3,5].map(i=>parseInt(h.slice(i,i+2),16)):h.match(/[\d.]+/g).slice(0,3).map(Number)}
// drawn whole on a sheet of its own, so that no seam shows, only when the view or the colours change, and then laid over: first the skin seen from inside, then from outside
function shellOver(){const rest=left();if(rest<=0)return;const D=g.getTransform().a||2,is=[u.toFixed(4),P.p,P.i,P.b,D].join(),same=is==sheetOf;sheetOf=is;
 const p=hexa(P.p),i=hexa(P.i),b=hexa(P.b),night=p[0]<i[0];
 for(const inner of[1,0]){const sheet=sheets[inner]||=document.createElement('canvas').getContext('2d'),cv=sheet.canvas;if(!same){if(cv.width!=W*D){cv.width=W*D;cv.height=H*D}sheet.setTransform(1,0,0,1,0,0);sheet.clearRect(0,0,cv.width,cv.height);sheet.setTransform(D,0,0,D,0,0);sheet.lineJoin='round';sheet.lineWidth=.9;const L_=[];
  for(const f of FACES){const e=sub(cam.e,f.c),l=Math.hypot(...e),d=dot(f.n,e)/l;if((d<0?1:0)!=inner||!inner&&f.d)continue;const v=f.q.map(vw);if(v.some(a=>a[2]<N))continue;L_.push([l,f,Math.abs(d),v])}
  L_.sort((a,b)=>b[0]-a[0]);for(const[,f,d,v]of L_){const lit=Math.max(0,dot(f.n,SUN)),edge=Math.pow(1-d,2.2);let k=night?.16+.34*lit+.5*edge:.12+.5*(1-lit)+.3*edge;if(f.gl)k*=.6;k=Math.min(1,k);const m=f.gl?i.map((x,j)=>x*.45+b[j]*.55):i;
   sheet.fillStyle=sheet.strokeStyle=`rgb(${p.map((x,j)=>Math.round(x+(m[j]-x)*k)).join()})`;sheet.beginPath();v.forEach((a,n)=>{const s=sc(a);n?sheet.lineTo(...s):sheet.moveTo(...s)});sheet.closePath();sheet.fill();sheet.stroke()}}
  g.globalAlpha=(inner?.09:.3)*rest;g.drawImage(cv,0,0,W,H);g.globalAlpha=1}}
const tint=(a,b,k)=>{const p=hexa(a),q=hexa(b);return`rgb(${p.map((x,j)=>Math.round(x+(q[j]-x)*k)).join()})`};
const circ=(x,y,z,r,n=20,a0=0)=>Array.from({length:n},(_,i)=>{const a=a0+i/n*2*Math.PI;return[x,y+r*Math.cos(a),z+r*Math.sin(a)]});
const ch=(x,y,z,r,n=16)=>Array.from({length:n},(_,i)=>{const a=i/n*2*Math.PI;return[x+r*Math.cos(a),y+r*Math.sin(a),z]});
const cl=p=>[...p,p[0]];

function shell(a,b,al){lay=1;const[x,y,z]=a,[X,Y,Z]=b;panel([[[x,y,z],[X,y,z],[X,y,Z],[x,y,Z]]],al);panel([[[x,Y,z],[X,Y,z],[X,Y,Z],[x,Y,Z]]],al);panel([[[x,y,z],[x,Y,z],[x,Y,Z],[x,y,Z]]],al);panel([[[X,y,z],[X,Y,z],[X,Y,Z],[X,y,Z]]],al);panel([[[x,y,Z],[X,y,Z],[X,Y,Z],[x,Y,Z]]],al);lay=2}
function cyl(x,y,z0,z1,r,fill,col,w,al,fa,n=14){for(let i=0;i<n;i++){const a=i/n*2*Math.PI,b=(i+1)/n*2*Math.PI,p=[x+r*Math.cos(a),y+r*Math.sin(a)],q=[x+r*Math.cos(b),y+r*Math.sin(b)];face([[...p,z0],[...q,z0],[...q,z1],[...p,z1]],fill,fill,.6,fa,fa)}for(const z of[z0,z1])face(ch(x,y,z,r,n),fill,col,w,al,fa)}
function gearw(x0,x1,y,z,r,fill,col,a0,on){const n=18;for(let i=0;i<n;i++){const a=i/n*2*Math.PI,b=(i+1)/n*2*Math.PI;face([[x0,y+r*Math.cos(a),z+r*Math.sin(a)],[x1,y+r*Math.cos(a),z+r*Math.sin(a)],[x1,y+r*Math.cos(b),z+r*Math.sin(b)],[x0,y+r*Math.cos(b),z+r*Math.sin(b)]],fill,on?fill:col,.5,.9,1)}for(const x of[x0,x1])face(circ(x,y,z,r,n),fill,col,1,1,1)}
// a gear that turns idly: a pale disc, no lines
function ghost(x0,x1,y,z,r){const a=circ(x0,y,z,r),b=circ(x1,y,z,r);hoop(a,b,.07);panel([cam.e[0]>x0?b:a],.11)}
// ---- what the drive says
const LEVER={1:[-1,1],2:[-1,-1],3:[0,1],4:[0,-1],5:[1,1],6:[1,-1]},RATIO=[[95,160],[57,84],[34,45],[24,31]]; // engine speed for each km/h, as in Ticks.kt
const told=(d,i)=>{const v=d[2][i];return v>7&&!d[5][i]?1+RATIO.findIndex(([a,b])=>d[0][i]>a*v&&d[0][i]<b*v):0};
// the gear at reading i; with the clutch down the one that comes next, which only a past drive can know
function gearAt(d,i){const n=d[0].length;if(told(d,i))return told(d,i);if(d[5][i]){for(let j=i;j<Math.min(n,i+100);j++)if(told(d,j))return told(d,j);return 0}
 if(d[2][i]<=3)return 0;if(d[2][i]<=11)return 1;for(let j=i;j>=0;j--)if(told(d,j))return told(d,j);return 0}
const now={gear:0,clutch:0,brake:0,pedal:0,load:0,rpm:0},st={clutch:0,brake:0,lever:[0,0],crank:0,swept:0,hot:0,wheel:0,dist:0};
// d: a clip's columns (rpm, effort, km/h, coolant, pedal, clutch, brake), i: the reading, on: connected. crank: the engine
// drawing's, in turns, swept: how far it went in this frame, hot: how red it is
function tick(d,i,dt,on,crank,swept,hot){i=Math.max(0,Math.min(d[0].length-1,i|0));const v=on?d[2][i]:0,k=1-Math.exp(-dt*14);
 now.rpm=on?d[0][i]:0;now.gear=on?gearAt(d,i):0;now.clutch=on?d[5][i]:0;now.brake=on?d[6][i]:0;now.pedal=on?d[4][i]/100:0;now.load=on?Math.max(0,(d[1][i]-10)/70):0;
 st.clutch+=(now.clutch-st.clutch)*k;st.brake+=(now.brake-st.brake)*k;const to=LEVER[now.gear]||[0,0];st.lever=st.lever.map((a,j)=>a+(to[j]-a)*(1-Math.exp(-dt*8)));
 st.crank=(crank+1)*2*Math.PI;st.swept=swept*2*Math.PI;st.hot=hot;st.wheel+=dt*v/3.6/.3;st.dist+=dt*v/3.6;if(goal!=null){const k=1-Math.exp(-dt*(goal>2||u>2?4.5:7));u+=(goal-u)*k;if(Math.abs(goal-u)<.002)u=goal}}
// ---- the drawing
// the engine stands further ahead than in the real car, for depth. The pedals are where a real car has them: between
// the front axle (0) and the steering wheel (-.92), ahead of the seat; their pads are larger than life, to be seen
const EY=.38,PY=-.5,LY=-.93,ZC=.418,THROW=.07,ROD_=.2,CYL=[.46,.32,.18,.04],PHASE=[0,Math.PI,Math.PI,0],TURN=[0,3,1,2]; // firing 1-3-4-2
const OY=EY-.13,OZ=.378,GX=[-.19,-.248,-.306,-.364,-.422,-.48],GR=[.034,.048,.063,.074,.083,.09],GD=Math.hypot(EY-OY,ZC-OZ);
// a piece of the road, cut off where it passes under the eye instead of vanishing whole
function ground(x0,x1,y0,y1,a){const v=[[x0,y0,0],[x1,y0,0],[x1,y1,0],[x0,y1,0]].map(vw),o=[];v.forEach((p,i)=>{const q=v[(i+1)%4];if(p[2]>=N)o.push(p);if((p[2]<N)!=(q[2]<N)){const t=(N-p[2])/(q[2]-p[2]);o.push(p.map((c,j)=>c+(q[j]-c)*t))}});if(o.length>2&&al>.01)list.push({k:1,v:o,fill:P.i,col:null,w:1,a:0,fa:a*al,z:o.reduce((s,p)=>s+p[2],0)/o.length,lay})}
// one dashed line, under the middle of the car
function road(){lay=0;const a=st.dist%2,b=st.dist%3;
 for(let y=-10;y<22;y++){const q=y-a,k=1-Math.abs(q+.1)/17;if(k>0)ground(-1.75,1.75,q,q+1,(y&1?.05:.02)*k)}
 lay=.5;for(let y=-3;y<8;y++){const q=y*3-b;ground(-.06,.06,q,q+1.5,Math.max(0,.17-Math.abs(q)*.008))}}
// the side of a wheel that is seen decides what it shows: spokes from outside, the plain back with its brake disc from inside
function wheel(x,y,pull){const from=cam.e[0]>x?1:-1,near=x+.09*from,far=x-.09*from,outside=from==Math.sign(x),n=30;hoop(circ(far,y,.3,.3,n),circ(near,y,.3,.3,n),.035);
 hoop(circ(far,y,.3,.3,n),circ(far,y,.3,.205,n),.025);hoop(circ(near,y,.3,.3,n),circ(near,y,.3,.205,n),.1);
 if(outside)for(let i=0;i<5;i++){const w=-st.wheel+i*1.2566,p=(r,d)=>[near,y+r*Math.cos(w+d),.3+r*Math.sin(w+d)];panel([[p(.03,-.9),p(.2,-.13),p(.2,.13),p(.03,.9)]],.1)}
 else{panel([circ(far,y,.3,.205,n)],.05);panel([circ(x,y,.3,.13,n)],.06);panel([circ(x+.02*from,y,.3,.045,n)],.1)}
 if(pull>.05)line(cl(circ(near,y,.3,.31,26)),P.r,1+pull*2.5,.3+.35*pull)}
function body(){lay=1;
 // the steering wheel: its top leans away from the driver, towards the windscreen. From the driver's eyes it is only a thin, faint rim
 const e=Math.max(0,Math.min(1,u-1)),rim=r=>Array.from({length:36},(_,i)=>{const a=i/36*2*Math.PI;return[.37+r*Math.cos(a),-.92+r*.42*Math.sin(a),.93+r*.9*Math.sin(a)]}),q=(x,s)=>[.37+x,-.92+s*.42,.93+s*.9];hoop(rim(.187),rim(.163+.016*e),.075-.02*e);
 if(e<.98){const a=1-e;panel([rim(.05)],.05*a);panel([[q(-.165,.012),q(-.04,.025),q(-.04,-.025),q(-.165,-.012)],[q(.165,.012),q(.04,.025),q(.04,-.025),q(.165,-.012)],[q(-.014,-.04),q(.014,-.04),q(.012,-.165),q(-.012,-.165)]],.05*a);panel([[[.345,-.9,.93],[.395,-.9,.93],[.395,-.62,.8],[.345,-.62,.8]]],.03*a)}
 panel([[[-.72,-.4,.95],[.72,-.4,.95],[.7,-.66,.9],[-.7,-.66,.9]],[[-.7,-.66,.9],[.7,-.66,.9],[.7,-.6,.72],[-.7,-.6,.72]]],.025); // dashboard
 panel([[[.145,-1.2,.42],[.605,-1.2,.42],[.605,-1.66,.4],[.145,-1.66,.4]],[[.145,-1.2,.42],[.605,-1.2,.42],[.605,-1.2,.3],[.145,-1.2,.3]]],.025);panel([[[.145,-1.66,.4],[.605,-1.66,.4],[.565,-1.86,1],[.185,-1.86,1]]],.025); // the driver's seat
 panel([ch(0,LY,.5,.1,28)],.06)}
// ---- the engine: the parts and measures of the engine drawing, in the round. On the way into it the round shapes go flat,
// and what is too fine for the car (the walls' thickness, the injectors) comes, so that the drawing meets its like
let flatNow=1;const px=n=>n/543; // the engine drawing's units, in metres
// a flat piece in the plane across the crankshaft, with a thickness: only the sides that are seen
function slab(poly,x0,x1){const e=cam.e,mid=poly.reduce((s,q)=>[s[0]+q[0]/poly.length,s[1]+q[1]/poly.length],[0,0]);
 poly.forEach((q,i)=>{const r=poly[(i+1)%poly.length];let n=[r[1]-q[1],q[0]-r[0]];if(n[0]*(q[0]-mid[0])+n[1]*(q[1]-mid[1])<0)n=[-n[0],-n[1]];if(n[0]*(e[1]-q[0])+n[1]*(e[2]-q[1])>0)face([[x0,...q],[x1,...q],[x1,...r],[x0,...r]],P.m,P.i,.87)});
 for(const x of[x0,x1])if((x-(x0+x1)/2)*(e[0]-x)>0)face(poly.map(q=>[x,...q]),P.m,P.i,.87)}
// a round bar along the crankshaft
function bar(x0,x1,y,z,r){const d=nm([0,cam.e[1]-y,cam.e[2]-z]),n=[-d[2]*r,d[1]*r];face([[x0,y+n[0],z+n[1]],[x1,y+n[0],z+n[1]],[x1,y-n[0],z-n[1]],[x0,y-n[0],z-n[1]]],P.m,P.i,.87);const x=cam.e[0]>x1?x1:cam.e[0]<x0?x0:null;if(x!=null)face(circ(x,y,z,r,12).map(q=>[q[0],y+(q[1]-y)*flatNow,q[2]]),P.m,P.i,.87)}
function engine(ld){lay=2;shell([-.035,EY-.1,.3],[.535,EY+.1,.735],.03);shell([-.035,EY-.1,.742],[.535,EY+.1,.84],.05);const cyc=st.crank/(2*Math.PI)%2,on=now.rpm>40,hot=st.hot;
 const near=ramp(2,2.74),flat=1-ramp(2.25,2.74),d=ramp(2.3,2.7),mixd=(a,b)=>a+(b-a)*near;flatNow=flat;
 const thr=mixd(.07,px(29)),rod=mixd(.2,px(118)),jr=mixd(.0155,px(6)),R=px(27.8),foot=mixd(.5,.536),wall=tint(P.i,P.r,hot*.9),crown=tint(P.i,P.r,hot*mixd(.9,.72));
 const pin=a=>{const y=thr*Math.sin(a),z=ZC+thr*Math.cos(a);return[EY+y*flat,z,z+Math.sqrt(rod*rod-y*y)]};
 // the pipes: faint and without outlines in the car; near the engine they get their outlines and fill
 lay=1.5;base=9;seq=0;const xl=-.13,xr=.569,ze=mixd(.812,.908),zi=mixd(.79,.82),ye=EY+.075*(1-near),yi=EY-.085*(1-near),X=CYL.map(x=>x);
 const out=[[[xl,ye,ze],[xr,ye,ze],[xr,yi,zi]],...X.map(x=>[[x+px(14),ye,ze],[x+px(14),EY,.735]])],inn=[[[xl,yi,zi],[xr,yi,zi],[xr,mixd(yi,EY),mixd(zi+.001,.871)]],...X.map(x=>[[x-px(14),yi,zi],[x-px(14),EY,.735]])];
 const pipe=(q,fill,faint,a)=>{strokes(q,faint,px(17),a*(1-d));strokes(q,P.i,px(17),d);strokes(q,fill,px(14.4),d)};
 pipe(out,tint(P.p,P.r,hot*.52),tint(P.i,P.r,hot),.11+.14*hot);pipe(inn,P.p,P.i,.11);
 if(d>0){strokes([[[xr,EY,.901],[xr,EY,.827]]],P.p,px(14.4),d);strokes([[[xr,EY,.901],[xr,EY,.864]]],tint(P.p,P.r,hot*.52),px(14.4),d)}
 lay=2;
 CYL.forEach((x,i)=>{const a=st.crank+PHASE[i],[y,z,pz]=pin(a),top=pz+px(16),low=top-px(35),q=((cyc-TURN[i]*.5)%2+2)%2;
  base=vw([x,EY,.55])[2];seq=0;
  // where the cylinder is seen from: its near side runs from b-90 to b+90 degrees
  let b=Math.atan2(cam.e[1]-EY,cam.e[0]-x);b+=(-Math.PI/2-b)*near;const T=[-Math.sin(b),Math.cos(b)*flat];
  const arc=(z,r,from,n=8)=>Array.from({length:n+1},(_,j)=>{const w=b+from+j/n*Math.PI;return[x+r*Math.cos(w),EY+r*Math.sin(w)*flat,z]}),H_=Math.PI/2;
  const band=(z0,z1,r,fill,fa=1)=>face([...arc(z0,r,-H_),...arc(z1,r,-H_).reverse()],fill,null,1,0,fa),column=(z0,z1,r,fill,fa)=>face([...arc(z0,r,-H_),...arc(z1,r,H_)],fill,null,1,0,fa);
  const at=(s,z,y=EY)=>[x+T[0]*s,y+T[1]*s,z];
  // the crankshaft: the bar to the next cylinder, two webs with their counterweights, and the pin between them
  const last=i==3;bar(last?x-px(49):CYL[i+1]+px(23),x-px(23),EY,ZC,jr);if(last)bar(x-px(58),x-px(49),EY,ZC,px(20));
  const wide=mixd(.03,px(8)),r1=thr+px(8),r2=-px(32),webAt=o=>{const sa=Math.sin(o),ca=Math.cos(o),w=(r,s)=>[EY+(r*sa+s*ca)*flat,ZC+r*ca-s*sa];return[w(r1,-px(8)),w(r1,px(8)),w(0,wide*.8),w(r2,wide),w(r2,-wide),w(0,-wide*.8)]};
  // turning fast, they are drawn pale at three places of the frame's turn, as in a photograph
  const many=Math.min(1,Math.max(0,(st.swept-.25)/.35));for(let j=many>0?2:0;j>=0;j--){const o=a-st.swept*.85*j/3,[y,z,pz]=pin(o),web=webAt(o);al=j?.45*many:1-.45*many;
   slab(web,x-px(23),x-px(15));face([at(-px(4),pz),at(px(4),pz),at(px(6),z,y),at(-px(6),z,y)],P.p,P.i,.87);bar(x-px(15),x+px(15),y,z,mixd(.0135,px(6)));slab(web,x+px(15),x+px(23))}al=1;
  if(!i){bar(x+px(23),x+px(49),EY,ZC,jr);bar(x+px(49),x+px(58),EY,ZC,px(20))}
  // the walls: two lines that redden with work; near the engine their thickness, hatched
  if(d>0)for(const s of[-1,1]){const p=n=>x+s*px(n);face([[p(29),EY,.536],[p(36),EY,.536],[p(36),EY,.735],[p(29),EY,.735]],null,P.i,.87,d);
   strokes(Array.from({length:21},(_,k)=>{const h=.735-px(5*k);return s<0?[[p(36),EY,h-px(7)],[p(29),EY,h]]:[[p(29),EY,h-px(7)],[p(36),EY,h]]}),P.s,.7,d,1);
   line([[p(36),EY,.735],[p(22),EY,.735]],P.i,1.07,d)}
  line(cl(ch(x,EY,.735,.054).map(q=>[q[0],EY+(q[1]-EY)*flat,q[2]])),wall,.9+hot*.7,.7*(1-d));for(const s of[-.054,.054])line([at(s,.735),at(s,foot)],wall,.9+hot*1.5,(.55+.35*hot)*(1-d*(1-hot)));
  if(hot>.03)column(top,.735,R,P.r,.06*hot*(1-d));
  if(on&&q<.5)column(top,.735,R,P.r,(.1+.75*ld)*Math.max(.3,1-q*1.5)*.7);
  // while the picture is taken a fast piston moves: solid where it was all the time, pale where it was for a part
  let lo=pz,hi=pz;const n=st.swept>.12?4:0;for(let j=1;j<=n;j++){const[,,w]=pin(a-st.swept*.85*j/n);lo=Math.min(lo,w);hi=Math.max(hi,w)}
  if(hi-lo>.004)column(lo-px(19),hi+px(16),R,P.i,.2);
  // the piston: a crown that reddens, three rings and the pin that holds the rod
  band(low,top,R,P.i);const e=px(5+hot*mixd(4,6.75));band(top-e,top,R,crown);if(cam.e[2]>top&&flat>.02)face(ch(x,EY,top,R,16).map(q=>[q[0],EY+(q[1]-EY)*flat,q[2]]),crown,P.p,.6,.7*flat,1);
  for(const n of[5,9.5,14])line(arc(top-px(n),R,-H_),P.p,.87,mixd(.6,1));
  const c=[x+R*Math.cos(b),EY+R*Math.sin(b)*flat],k=px(4.6);face(Array.from({length:10},(_,j)=>{const w=j/10*2*Math.PI;return[c[0]+T[0]*k*Math.cos(w),c[1]+T[1]*k*Math.cos(w),pz-px(6)+k*Math.sin(w)]}),P.p,null,1,0,1);
  // two valves: the inlet opens as the piston draws in, the exhaust as it pushes out. Between them, near the engine, the injector
  for(const[s,from]of[[-14,1],[14,.5]]){const k=on&&q>from&&q<from+.5?Math.sin((q-from)*2*Math.PI)*mixd(.02,px(7)):0,v=(u_,h)=>[x+px(s)+T[0]*px(u_),EY+T[1]*px(u_),.735+px(h)-k];line([v(0,20),v(0,0)],P.i,1);face([v(-8,-2),v(8,-2),v(2,3),v(-2,3)],P.i,P.i,.4)}
  if(d>0)face([[x-px(1.6),EY,.735-px(3)],[x+px(1.6),EY,.735-px(3)],[x+px(1.6),EY,.735+px(17)],[x-px(1.6),EY,.735+px(17)]],on&&q<.25?P.r:P.i,null,1,0,d)});
 base=null}
function gearbox(){lay=2;const c=.045*st.clutch,open=st.clutch>.5;shell([-.56,EY-.24,.2],[-.13,EY+.13,.55],.03);
 gearw(-.075,-.05,EY,ZC,.125,P.m,P.i);gearw(-.108-c,-.09-c,EY,ZC,.1,open?P.p:P.i,P.i,0,!open);
 line([[-.12-c,EY,ZC],[-.54,EY,ZC]],P.i,1.6,.35);line([[-.14,OY,OZ],[-.54,OY,OZ]],P.i,1.6,.35);
 GX.forEach((x,i)=>{const on=now.gear==i+1&&st.clutch<.6;for(const[y,z,r]of[[EY,ZC,GR[i]],[OY,OZ,GD-GR[i]]])on?gearw(x-.016,x+.016,y,z,r,P.i,P.p,0,on):ghost(x-.016,x+.016,y,z,r)});
 line([[-.66,0,.3],[.66,0,.3]],P.i,1.8,.35);line([[-.14,OY,OZ],[-.14,0,.3]],P.i,1.2,.3)}
// the red line: the engine's work on its way to the wheels, thicker with load, cut where the clutch is
function power(ld){if(now.rpm<40)return;const w=1.5+6*ld,a=.35+.6*ld;lay=2.5;line([[.565,EY,ZC],[-.06,EY,ZC]],P.r,1+2.4*ld,.5+.4*ld);lay=2;if(st.clutch<.5&&now.gear){const x=GX[now.gear-1];lay=3;line([[-.09,EY,ZC],[x,EY,ZC],[x,OY,OZ],[-.14,OY,OZ],[-.14,0,.3]],P.r,w,a);line([[-.66,0,.3],[.66,0,.3]],P.r,w,a)}}
// a short stem, and a pad; what is pressed fills with ink: the accelerator as far as it is pressed, the other two only up or down
function pedal(x,w,h,yc,zc,v){lay=3;const t=.6-.1*v,y=yc+.055*v,z=zc-.015*v,S=Math.sin(t),C=Math.cos(t),q=(s,k,d=0)=>[x+s*w,y+k*h*S+d*C,z+k*h*C-d*S];line([q(0,.6,.02),[x,yc+.085,zc+h*.8+.085]],P.i,2.6);
 lay=4;const pad=(d,k,fill,l)=>face([q(-1,-1,d),q(1,-1,d),q(1,k,d),q(-1,k,d)],fill,P.i,l);pad(.018,1,P.i,1);pad(0,1,P.p,1.8);if(v>.02){lay=5;pad(-.002,-1+2*v,P.i,1)}}
function draw(ctx,colours){g=ctx;P=colours;place();look();const ld=now.load,drive=now.gear&&!now.clutch?ld:0;g.fillStyle=P.p;g.fillRect(0,0,W,H);g.save();g.beginPath();g.rect(0,0,W,H);g.clip();
 al=1-ramp(2.3,2.68);road();wheel(-.75,0,drive);wheel(-.75,-2.57,0);wheel(.75,-2.57,0);wheel(.75,0,drive);body();al=1;engine(ld);al=1-ramp(2.3,2.68);gearbox();power(ld);
 lay=3;const knob=[st.lever[0]*.065,LY+st.lever[1]*.075,.74];line([[0,LY,.46],knob],P.i,3.4);
 pedal(.17,.054,.042,PY,.275,st.clutch);pedal(.37,.058,.042,PY,.275,st.brake);pedal(.543,.035,.08,PY+.035,.25,now.pedal);al=1;flush();
 const at=vw(knob),[x,y]=sc(at),off=now.clutch;if(at[2]<N){g.globalAlpha=1;g.restore();return}g.globalAlpha=1;g.beginPath();g.arc(x,y,13,0,7);g.fillStyle=off?P.p:P.i;g.fill();g.strokeStyle=P.i;g.lineWidth=1.8;g.stroke();g.fillStyle=off?P.i:P.p;g.font='600 17px "Barlow Condensed","Avenir Next Condensed",sans-serif';g.textAlign='center';g.textBaseline='middle';g.fillText(off?'·':now.gear||'N',x,y+.5);
 // where one looks from, and a dot for each place
 g.globalAlpha=1;g.restore()}
const at_=()=>Math.max(0,Math.min(LAST,Math.round(u)));
// a finger on the car takes the view along; a tap goes to the next
function hold(el,active,changed){let d=null;el.addEventListener('pointerdown',e=>{if(!active())return;d={x:e.clientX,u,far:0};goal=null;el.setPointerCapture(e.pointerId)});
 el.addEventListener('pointermove',e=>{if(!d)return;const k=e.clientX-d.x;d.far=Math.max(d.far,Math.abs(k));const n=d.u-k/230;u=n<0?n*.25:n>LAST?LAST+(n-LAST)*.25:n;changed()});
 const end=e=>{if(!d)return;const k=e.clientX-d.x,b=Math.max(0,Math.min(LAST,Math.round(d.u)));goal=e.type=='pointerup'&&d.far<8?(b+1)%(LAST+1):Math.max(0,Math.min(LAST,Math.abs(k)>40?b-Math.sign(k):b));d=null;changed()};el.addEventListener('pointerup',end);el.addEventListener('pointercancel',end)}
return{views:O.map(k=>V[k][0]),keys:O,tick,draw,hold,go(i,atOnce){goal=i;if(atOnce)u=i},get at(){return goal??at_()},get drawn(){return drawn()},get still(){return goal!=null&&Math.abs(goal-u)<.002}}})();
