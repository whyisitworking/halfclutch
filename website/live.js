// The live screen as the app has it now (D71 to D76), and its Coach page: the two buttons, the words, the engine or the
// see-through car, the thin line, and the row whose Record opens into the bar. Sizes, words and formulas are the app's own:
// LiveSizes.kt, LiveWords.kt, ThinLine.kt, Pen.kt. build.py puts this file into index.html where page.html says LIVE.
const NOWS=(()=>{
const IC={scan:'<path d="M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M4 12h16"/>',hist:'<path d="M4 4v5h5M4.6 9A8.5 8.5 0 1 1 3.5 13M12 8v5l3.5 2"/>',whistle:'<path d="M3.5 8H14a6 6 0 1 1-5.7 8L7.5 13h-4z"/><circle cx="14" cy="14" r="1.8"/><path d="M12 4.5V2.5M16.5 5l1.2-1.7M20 7.5l1.8-1"/>',
 coach:'<path d="M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM15.5 9a4.5 4.5 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11"/>',polish:'<path d="M11 3.5l2 5.5 5.5 2-5.5 2-2 5.5-2-5.5-5.5-2 5.5-2zM18.5 15.500v5M16 18h5"/>',notes:'<path d="M4 5h16v11h-8.500l-4 3.500V16H4zM8 9h8M8 12h5"/>'};
const svg=(k,n=24)=>`<svg width="${n}" height="${n}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">${IC[k]}</svg>`;
const MODES=[['Feedback','coach','I’ll talk you through the drive','I’ll talk you through it','I talk you through the drive: what could be better, and what went well.'],['Polish','polish','Only when a mistake comes back','I’ll speak up if a habit is back','I stay quiet, and speak only when a mistake keeps coming back.'],['Passive','notes','I’ll take notes and say nothing','I’ll take notes','I say nothing and take notes. The dots show up after the drive.']];
const LESSONS=[['Throttle control','Squeeze the pedal in, and ease it out.'],['Brake control','Lift off early, then brake softly.'],['Fuel-saving habits','Lift right off when you want to slow.'],['Clutch control','Clutch up as soon as the gear is in.'],['Smooth gear changes','Let the revs drop, then the clutch up.'],['Warm-up','Drive off gently until it’s warm.']];
const q=s=>$('nw').querySelector(s),still=matchMedia('(prefers-reduced-motion: reduce)').matches;
let auto=false,mode=0,focus=LESSONS.map(()=>true),clock=0,told=null,savedAt='',flash='',flashTo=0,p=0,was=false,shown='',dimTo=0,hold=0,holding=0;
// ---- what stands at the top: what was just pressed or begun, for 5 s, then how things stand
const NOLESSON='No lesson is on, so I’ll be quiet',quietNow=()=>mode<2&&!focus.some(Boolean);
const tell=(title,under)=>told={title,under,to:clock+5,key:clock};
function words(){if(told&&clock<told.to)return told;told=null;
 if(rec){const n=focus.filter(Boolean).length;return{title:'',under:mode==2?'Taking notes':n==0||n==6?'This drive':n==1?'Working on '+LESSONS[focus.indexOf(true)][0].toLowerCase():`Working on ${n} skills`}}
 if(savedAt)return{title:'Drive saved.',under:mode==2?'Tap to see my notes':savedAt+'. Tap to see how it went',tap:1};
 return{title:'No engine problems.',under:'Engine checked just now',tap:1}}
function sentence(){const w=words(),k=w.title+'|'+w.under+'|'+(w.key||0);if(k==shown)return;const first=!shown;shown=k;$('nu').textContent=w.under;const t=$('nt');t.disabled=!w.tap;
 if(!w.title){t.classList.add('gone');return}t.classList.remove('gone');const moves=w.key!=null&&!still&&!first;
 t.innerHTML=w.title.split(' ').map((x,i)=>`<i style="${moves?`animation-delay:${i*70}ms`:'animation:none'}">${x}</i>`).join(' ')+(w.tap?'<svg width="13" height="24" viewBox="0 0 13 24" fill="none" stroke="var(--soft)" stroke-width="2.6" aria-hidden="true"><path d="M2.500 5 9.500 12l-7 7"/></svg>':'');
 let z=30;t.style.fontSize=z+'px';while(z>15&&t.scrollWidth>t.clientWidth)t.style.fontSize=--z+'px';if(moves)dimTo=clock+2.6}
function buttons(){const a=$('na'),m=$('nm');a.hidden=rec;a.className='tb2'+(auto?' in':'');a.setAttribute('aria-checked',auto);a.innerHTML=`<span><svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true"><circle cx="10" cy="10" r="8" fill="none" stroke="currentColor" stroke-width="2"/>${auto?'<circle cx="10" cy="10" r="4.500" fill="var(--red)"/>':''}</svg>Auto-record ${auto?'on':'off'}</span>`;
 m.className='tb2'+(mode<2?' in':'');m.setAttribute('aria-label',`Coach: ${MODES[mode][0]}. Tap to change`);m.innerHTML=`<span>${svg(MODES[mode][1],20)}${MODES[mode][0]}</span>`}
// ---- the thin line: the last minute, 600 rpm at its foot and 3,000 at its top, a flag at each marked moment
function line(){const e=$('nl'),w=e.clientWidth,h=84;if(!w)return;if(e.width!=w*DPR){e.width=w*DPR;e.height=h*DPR}const x=e.getContext('2d');x.setTransform(DPR,0,0,DPR,0,0);x.clearRect(0,0,w,h);
 const d=CL[cl][1][0],lead=CL[cl][2],pen=w-24,Y=v=>h-20-C((v-600)/2400)*(h-38),X=t=>pen-(T-t)*pen/60,at=t=>t<0?lead[C(Math.floor((t+60)*5),0,lead.length-1)]:d[C(Math.floor(t*SUB),0,d.length-1)];
 const pts=[];let y=0;for(let i=Math.floor((T-61.5)*10);i<=T*10;i++){const t=i/10;if(t<-60)continue;const v=at(t);y=y?y+(v-y)*.4:v;pts.push([t,y])}
 const g=x.createLinearGradient(0,0,w*.25,0),i=hex(P.ink).map(Math.round).join();g.addColorStop(0,`rgba(${i},0)`);g.addColorStop(1,`rgba(${i},1)`);x.strokeStyle=g;x.lineWidth=2;x.lineJoin='round';x.beginPath();pts.forEach(a=>x.lineTo(X(a[0]),Y(a[1])));x.lineTo(pen,Y(y));x.stroke();
 x.fillStyle=x.strokeStyle=P.ink;x.beginPath();x.arc(pen,Y(y),4.5,0,TAU);x.fill();
 for(const m of marks){const a=X(m.t),n=pts.find(z=>z[0]>=m.t)||pts[pts.length-1];if(a<-12||m.t>T)continue;const f=Y(n[1]),top=Math.max(3,f-32);x.beginPath();x.moveTo(a,f);x.lineTo(a,top);x.stroke();x.beginPath();x.moveTo(a,top);x.lineTo(a+12,top+5);x.lineTo(a,top+10);x.fill()}}
// ---- the row: the red dot leaves Record, draws a line to the left as the icons go, and swells into the bar with Stop
const late=x=>1-Math.pow(1-C(x),4),part=(a,b)=>S((p-a)/(b-a)),see=(e,o)=>{e.style.opacity=o;e.style.visibility=o<.01?'hidden':''};
function row(){const W0=$('nr').clientWidth,X=i=>24+(W0-48)*i/3,k=still?0:part(0,.5),g=still?1:late((p-.46)/.34),dx=L(W0-24,36,k),dy=still?26:p<.5?L(26,66,late(p/.18)):L(66,36,g),h=still?72:L(3,72,g),x=still?0:p<.5?dx:L(36,0,g);
 const ink=q('.ink');Object.assign(ink.style,{left:x+'px',top:72-h+'px',width:W0-x+'px',height:h+'px',borderRadius:Math.min(4,h/2)+'px'});see(ink,still?S(p):C(p/.04));
 [...$('nr').querySelectorAll('.ic')].forEach((e,i)=>{const o=still?S(p):i==3?C(p/.16):C((X(i)-dx+30)/44);e.style.left=X(i)-32+'px';see(e,1-o);e.style.transform=still?'':`translateY(${o*8}px)`;e.style.pointerEvents=p>.02?'none':''});
 const z=part(.5,.72),dot=q('.dot');Object.assign(dot.style,{left:dx-7+'px',top:dy-7+'px',borderRadius:L(50,12,z)+'%',transform:`scale(${L(1,20/14,z)})`,background:z>0?mix(P.rr,P.pr,z):P.red});see(dot,still?1-S(p):1);
 const ring=q('.ring');ring.style.left=W0-37+'px';see(ring,1-C(p/.12));const a=still?S(p):part(.64,.86);see(q('.time'),a);see(q('.sep'),a*.35);const lit=q('.lit');see(lit,a*(still||p<.98?1:.55+.45*Math.cos(recT*3.2)));
 const mk=q('.mk'),st=q('.sp');see(mk,still?S(p):part(.68,.9));st.style.visibility=p>.9?'':'hidden';mk.style.pointerEvents=p>.9?'':'none';q('.time').textContent=mmss(recT);
 const l=hold?'Listening…':clock<flashTo?flash:'Mark moment',s=hold?'Tap when you’re done':clock<flashTo?'':'Hold to speak';if(mk.dataset.k!=l){mk.dataset.k=l;mk.innerHTML=`<b>${l}</b>${s?`<small>${s}</small>`:''}`}}
const say=t=>{flash=t;flashTo=clock+1.7};
// ---- the Coach page: three modes, and the lessons as what it talks about
function page(){$('ncb').innerHTML=`<p class="np">How should I coach you?</p><div class="seg" role="radiogroup" aria-label="Mode">${MODES.map((m,i)=>`<button role="radio" aria-checked="${i==mode}" data-m="${i}">${svg(m[1])}${m[0]}</button>`).join('')}</div><p class="ns">${MODES[mode][4]}</p><h3>What I talk about</h3>${focus.some(Boolean)?'':'<p class="ns">Pick at least one, or I’ll have nothing to say.</p>'}${LESSONS.map((l,i)=>`<button class="ls" role="switch" aria-checked="${focus[i]}" data-l="${i}"><i></i><span><b>${l[0]}</b><small>${l[1]}</small></span></button>`).join('')}`}
function start(){$('nw').innerHTML=`<div class="nbar"><button id="na" role="switch" aria-label="Auto-record"></button><i></i><button id="nm"></button></div><button id="nt" aria-live="polite"></button><p id="nu"></p><canvas id="nc" role="img"></canvas><p id="nv" hidden><span></span><i></i><i></i><i></i><i></i></p><canvas id="nl" role="img" aria-label="Engine speed over the last minute"></canvas><div id="nr">${[['scan','Scan'],['hist','History'],['whistle','Coach']].map(a=>`<button class="ic">${svg(a[0])}${a[1]}</button>`).join('')}<button class="ic"><span></span>Record</button><div class="ink"></div><button class="mk"></button><span class="time"></span><i class="sep"></i><i class="ring"></i><i class="dot"></i><i class="lit"></i><button class="sp" aria-label="Stop recording"></button></div>`;
 $('na').onclick=()=>{auto=!auto;buttons();auto?tell('Auto-record is on.','Drives record themselves'):tell('Auto-record is off.','Press Record to keep a drive')};
 $('nm').onclick=()=>{mode=(mode+1)%3;buttons();tell(MODES[mode][0]+'.',quietNow()?NOLESSON:MODES[mode][2])};
 $('nt').onclick=()=>savedAt?$('hist').click():$('scn').click();
 const ic=[...$('nr').querySelectorAll('.ic')];ic[0].onclick=()=>$('scn').click();ic[1].onclick=()=>$('hist').click();ic[2].onclick=()=>{page();$('ph').classList.add('ncoach')};
 ic[3].onclick=()=>{rec=true;recT=0;marks=[];savedAt='';tell('Just drive.',quietNow()?NOLESSON:MODES[mode][3])};
 q('.sp').onclick=()=>{savedAt=mmss(recT);rec=false;told=null;hold=0};
 const mk=q('.mk');mk.onpointerdown=()=>{if(!hold)holding=setTimeout(()=>{hold=1;holding=0;marks.push({t:T})},420)};mk.onpointerleave=()=>clearTimeout(holding);
 mk.onclick=()=>{clearTimeout(holding);if(hold==1){hold=2;return}if(hold){hold=0;say('Words saved');return}marks.push({t:T});say('Moment saved')};
 $('ncx').onclick=()=>$('ph').classList.remove('ncoach');
 $('ncb').onclick=e=>{const b=e.target.closest('button');if(!b)return;const s=b.dataset.m?`[data-m="${b.dataset.m}"]`:`[data-l="${b.dataset.l}"]`;if(b.dataset.m)mode=+b.dataset.m;else focus[+b.dataset.l]=!focus[+b.dataset.l];page();buttons();$('ncb').querySelector(s).focus({preventScroll:true})};
 buttons()}
// every frame, also while the drive is paused: only the words and the row move then
function tick(dt){clock+=dt;if(rec!=was){was=rec;buttons()}const to=rec?1:0,d=(still?.16:to?.68:.51);if(p!=to)p=C(p+(to?1:-1)*dt/d);sentence();row();$('nc').style.opacity=clock<dimTo?.42:1;
 const v=$('nv');v.hidden=!VIEW;if(VIEW){const n=CAR.at;v.firstChild.textContent=CAR.views[n];[...v.querySelectorAll('i')].forEach((e,i)=>e.className=i==n?'at':'')}}
return{start,tick,line,fresh(){savedAt='';told=null;hold=0}}})();
