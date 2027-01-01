// A local, scripted comparison, not RoleplayAI or a venue simulator. See 57-seats.md.
const {chromium} = require('playwright-core');
const assert = require('node:assert/strict');

function mount(view) {
  const $=id=>document.getElementById(id);
  const long='靠岸以后，渡工收起了旗。灯往岸边移了两尺。';
  document.body.innerHTML=`<style>
    body{margin:0 auto;max-width:320px;color:#fcf0d3;background:#10232d;font:16px/1.55 sans-serif}
    article{padding:0 12px}p{margin:8px 0} h2{font:22px serif;margin:8px 0}
    dialog{border:0;padding:0;background:#10232d;color:inherit;width:320px;max-width:100%;max-height:100%}
    dialog::backdrop{background:#10232d}button{font:inherit;color:inherit;background:none;min-height:48px;
    min-width:52px;border:1px solid #839797;padding:3px 8px} [aria-pressed=true]{color:#10232d;background:#ffd68d}
    canvas{max-width:100%;height:auto;vertical-align:middle} #seats{display:flex;justify-content:space-between}
    [hidden]{display:none!important}:disabled{color:#bbc4c9}#claim{color:#ffd68d}#line{border-inline-start:3px solid #ffd68d;padding-inline:12px}
  </style><article><h2>北渡　／　排演稿　七</h2>${`<p>${long}</p>`.repeat(10)}
    <section id="line"><p id="claim">全场看清信封上的名字。</p><button id="open">查视线</button></section>
    ${`<p>${long}</p>`.repeat(10)}</article>
    <dialog id="check" aria-labelledby="title"><h2 id="title"></h2>
      <p id="context"></p><canvas id="map" width="320" height="72" aria-hidden="true"></canvas>
      <div id="seats" role="group" aria-label="只换座，不改布置"></div>
      <canvas id="stage" width="320" height="200" aria-hidden="true"></canvas>
      <p id="detail" role="status"></p><p id="all"></p>
      <button id="change"></button> <button id="back">回原句，不改</button>
      <p id="preview"></p><button id="adopt">只改排演稿这句</button>
    </dialog>`;
  const seats=['左二','左一','中间','右一','右二'];
  const scene={id:1,h:1.6}, base=$('claim').textContent;
  let seat, trial, visit=0;
  const valid=()=>scene.id===1 && scene.h===1.6 && $('claim').textContent===base;
  const height=()=>trial?1.2:scene.h;
  const map=$('map').getContext('2d'), g=$('stage').getContext('2d');
  // Point targets and the rectangular footprint of each mark in metres.
  const marks=[[-.35,-.05],[.05,.35]];
  function mask(s){
    const x=t=>(s+t)/2,bottom=(1.2+1.4)/2,top=(1.2+1.8)/2;
    // Only the two fixture heights. Reject partial clipping rather than call it a whole mark.
    return marks.map(([a,b])=>{
      if(height()<bottom || x(b)<-.5 || x(a)>.5)return true;
      if(height()>=top && x(a)>=-.5 && x(b)<=.5)return false;
      throw Error('unsupported intersection');
    });
  }
  function report(s){
    const [name,stamp]=mask(s);
    return `${seats[s+2]}：${name?(stamp?'两处都露出':'露左名，屏风挡右印'):(stamp?'露右印，屏风挡左名':'屏风挡住名和印')}`;
  }
  function line(c,x,y,X,Y,color='#fae7b9'){
    c.beginPath();c.moveTo(x,y);c.lineTo(X,Y);c.strokeStyle=color;c.stroke();
  }
  function rect(c,x,y,w,h,col){c.fillStyle=col;c.fillRect(x,y,w,h)}
  function diagram(){
    const x=t=>160+66*t;
    rect(map,0,0,320,72,'#10232d');
    for(let i=-2;i<=2;i++)rect(map,x(i)-6,61,12,6,i===seat?'#ffd68d':'#6f848a');
    for(const side of [-.4,.4])line(map,x(seat),60,x(side),6);
    rect(map,x(-.4),2,x(.4)-x(-.4),5,'#fc8564');rect(map,x(-.5),31,66,5,'#82c1ca');
  }
  // A handmade 云 and a square seal, identical source drawing on a 32 by 16 grid.
  function envelope(x,y,k){
    g.save();g.translate(x,y);g.scale(k,k);rect(g,0,0,32,16,'#a33222');
    const ink='#fff3c1',stamp='#ffb577';
    for(const [a,b,w,h] of [[4,3,8,1],[2,6,12,1],[5,7,2,2],[4,9,2,2],[3,11,9,1],[10,9,2,2],[12,11,1,2]])rect(g,a,b,w,h,ink);
    for(const [a,b,w,h] of [[18,2,12,1],[18,13,12,1],[18,3,1,10],[29,3,1,10],[22,5,4,6]])rect(g,a,b,w,h,stamp);
    g.restore();
  }
  function paint(){
    diagram();rect(g,0,0,320,200,'#071922');
    if(view==='平剖'){
      const Y=h=>93-h*45;
      line(g,20,93,300,93,'#647d83');rect(g,17,Y(1.2)-3,6,6,'#fff');
      for(const h of [1.4,1.8])line(g,20,Y(1.2),300,Y(h));
      rect(g,298,Y(1.8),4,18,'#fc8564');rect(g,158,Y(height()),4,45*height(),'#82c1ca');
      g.fillStyle='#e5d1ac';g.font='14px sans-serif';g.fillText('眼 1.2',8,80);g.fillText(`屏 ${height()}`,169,80);
      g.fillText('信 1.4–1.8 m',214,16);
      envelope(80,110,5);
      mask(seat).forEach((show,i)=>{if(!show){
        const x=80+i*80;rect(g,x,110,80,80,'#285a6b');
        for(let j=0;j<80;j+=10)line(g,x+j,110,x+j,190,'#518290');
      }});
    } else {
      // Independent pinhole projection; no mask() in this branch.
      const X=(x,z)=>Math.round(160+(x-seat)*320/z),Y=(y,z)=>Math.round(100-(y-1.2)*320/z);
      envelope(X(-.4,8),Y(1.8,8),1);
      rect(g,X(-.5,4),Y(height(),4),80,Y(0,4)-Y(height(),4),'#285a6b');
    }
  }
  function render(){
    const ok=valid(), draw=ok && !!map && !!g;
    $('title').textContent='北渡　／　'+(draw?view:'逐席说明');
    $('map').hidden=$('stage').hidden=!draw;
    $('seats').hidden=$('change').hidden=$('adopt').hidden=!ok;
    for(const b of $('seats').children){b.disabled=!ok;b.setAttribute('aria-pressed',+b.value===seat)}
    $('change').textContent=trial?'撤销试降':'试降至 1.2 米';
    $('context').textContent=ok?`眼高 1.2 米，屏风距 4 米，高 ${height()} 米${trial?'（试排）':''}。信封距 8 米，左名右印。`:'';
    $('detail').textContent=ok?report(seat)+'。未测字能否读清。':scene.h===null?'缺屏风高度，不能判断。':'场次或原稿已变，不能沿用。';
    $('all').textContent=ok?[-2,-1,0,1,2].map(report).join('；'):'';
    const blocked=ok?seats.filter((_,i)=>!mask(i-2)[0]):[];
    const prefix=trial?`若屏风降至 ${height()} 米`:`屏风高 ${height()} 米时`;
    $('preview').textContent=ok?prefix+'，所查五席'+(blocked.length?`中，${blocked.join('和')}看不到名字。`:'的名字位置均无遮挡。'):'';
    if(draw)paint();else for(const c of [g,map])c?.clearRect(0,0,320,200);
  }
  for(const [i,s] of seats.entries()){
    const b=document.createElement('button');b.textContent=s;b.value=i-2;
    b.onclick=()=>{if(valid()){seat=i-2;render()}};$('seats').append(b);
  }
  $('open').onclick=()=>{
    const turn=++visit;trial=false;seat=0;render();$('check').showModal();
    $('adopt').onclick=()=>{if(turn===visit && valid() && $('check').open){
      $('claim').textContent=$('preview').textContent;$('check').close();
    }};
  };
  $('change').onclick=()=>{if(valid()){trial=!trial;render()}};
  $('back').onclick=()=>$('check').close();
  window.vary=how=>{if(how==='missing')scene.h=null;else scene.id++;render()};
  window.physical=()=>scene.h;
  $('line').scrollIntoView({block:'center'});
}

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
  const observations=[], faults=[];
  try{
    for(const view of ['平剖','坐席'])for(const images of [true,false]){
      const p=await browser.newPage({offline:true,viewport:{width:320,height:640}});
      p.on('pageerror',e=>faults.push(e.message));p.on('request',r=>faults.push(r.url()));
      if(!images)await p.evaluate(()=>HTMLCanvasElement.prototype.getContext=()=>null);
      const tap=sel=>p.locator(sel).click({timeout:3000}), text=id=>p.locator('#'+id).innerText();
      const at=i=>tap(`#seats button:nth-child(${i+3})`);
      async function shot(){return p.evaluate(()=>{
        const c=document.querySelector('#stage');if(c.hidden)return null;
        const d=c.getContext('2d').getImageData(0,0,320,200).data,counts=[0,0];
        for(let j=0;j<d.length;j+=4){
          const n=d[j]*65536+d[j+1]*256+d[j+2];if(n===0xfff3c1)counts[0]++;if(n===0xffb577)counts[1]++;
        }return {counts,pixels:c.toDataURL()};
      })}
      await p.evaluate(mount,view);
      const orig=await text('claim'),y=async()=>Math.round((await p.locator('#claim').boundingBox()).y);
      const home=await y();await tap('#open');
      const all=await text('all'), initial=await shot();
      assert.equal(all,'左二：两处都露出；左一：露左名，屏风挡右印；中间：屏风挡住名和印；右一：露右印，屏风挡左名；右二：两处都露出');
      await at(-1);const left=await shot();await p.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>r()))));
      assert.deepEqual(await shot(),left);await at(1);const right=await shot();await at(-1);assert.deepEqual(await shot(),left);
      await tap('#change');const low=await shot();assert.equal((await text('all')).split('两处都露出').length,6);
      await tap('#change');assert.deepEqual(await shot(),left);assert.equal(await text('all'),all);
      if(images){
        assert.deepEqual(initial.counts,[0,0]);assert.ok(low.counts.every(n=>n>0));
        assert.deepEqual(left.counts,[low.counts[0],0]);assert.deepEqual(right.counts,[0,low.counts[1]]);
      }else assert.deepEqual([initial,left,right,low],[null,null,null,null]);
      await tap('#change');await p.evaluate(()=>{window.oldClick=document.querySelector('#adopt').onclick});
      await p.keyboard.press('Escape');assert.equal(await text('claim'),orig);assert.equal(await y(),home);
      assert.equal(await p.evaluate(()=>document.activeElement.id),'open');
      await tap('#open');await p.evaluate(()=>oldClick());assert.equal(await text('claim'),orig);
      assert.deepEqual(await shot(),initial);await tap('#back');assert.equal(await y(),home);
      const results=[];
      for(const trial of [false,true]){
        await p.evaluate(mount,view);await tap('#open');if(trial)await tap('#change');await tap('#adopt');
        const msg=await text('claim');assert.equal(msg,trial?'若屏风降至 1.2 米，所查五席的名字位置均无遮挡。':'屏风高 1.6 米时，所查五席中，中间和右一看不到名字。');
        assert.equal(await p.evaluate(()=>physical()),1.6);assert.equal(await y(),home);results.push(msg);
      }
      for(const how of ['missing','other']){
        await p.evaluate(mount,view);await tap('#open');await at(1);await tap('#change');
        await p.evaluate(how=>{const late=document.querySelector('#adopt').onclick;vary(how);late()},how);
        assert.match(await text('detail'),how==='missing'?/缺屏风高度/:/场次或原稿已变/);
        assert.equal(await text('all'),'');assert.equal(await text('preview'),'');assert.equal(await shot(),null);
        assert.equal(await p.locator('#adopt').isVisible(),false);await tap('#back');assert.equal(await text('claim'),orig);
      }
      observations.push({view,images,home,ink:[initial,left,right,low].map(f=>f?.counts),results});await p.close();
    }
    assert.deepEqual(faults,[]);console.log(browser.version(),JSON.stringify(observations));
  }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
