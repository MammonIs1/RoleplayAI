// Synthetic browser fixture, not an app screen. Installed in an empty offline page by 52-probe.
module.exports = function install() {
  document.documentElement.lang='zh-CN';
  document.head.innerHTML=`<meta name="viewport" content="width=device-width,initial-scale=1"><style>
  *{box-sizing:border-box;overflow-wrap:anywhere}body{margin:0;color:var(--ink);background:var(--base);
    --ink:#162d39;--base:#f9f6ee;--accent:#8a4229;--sky:#d5e5e0;--water:#466e78;
    font:18px/1.55 sans-serif;height:100vh;display:flex;flex-direction:column}
  @media(prefers-color-scheme:dark){body{--ink:#ecedf2;--base:#112134;--accent:#ffbc8a;--sky:#243d52;--water:#608a9c}}
  header{display:flex;align-items:center;gap:1em;padding:0 16px;flex:none;font-size:.84em}
  button{border:0;padding:0;text-align:left;background:transparent;color:var(--accent);font:inherit;
    min-height:48px;min-width:48px;cursor:pointer}button:disabled{opacity:1;cursor:default}
  button:focus-visible{outline:2px solid currentColor;outline-offset:-2px}
  main{flex:auto;overflow:auto;overflow-anchor:none;padding:0 18px;position:relative}
  main>*{max-width:620px;margin:0 auto}p{margin:0;padding:.65em 0}
  #origin{display:block;width:100%;padding:6px 0;line-height:1.4}
  #origin strong,#who{display:block;font-size:.86em}#origin span{display:block;color:var(--ink);font-size:1.14em}
  #seam{display:block;height:3px;background:var(--accent);width:68px;transform-origin:left}
  #art{display:block;width:100%;height:68px;background:var(--sky)}#art.late{height:164px}
  #evidence{padding:8px 0}#evidence h2{font-size:1em;margin:.25em 0}
  #actions{display:flex;flex-wrap:wrap;gap:0 1em;font-size:.88em}#actions button{text-decoration:underline}
  table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums;font-size:.88em}
  td{padding:.25em 0;text-align:right;border-bottom:1px solid var(--ink)}td:first-child{text-align:left}
  article{line-height:1.75}article p{text-indent:1em}mark{background:none;color:var(--accent);
    text-decoration:underline;text-underline-offset:.15em}#why,#which{display:block}
  [inert]{color:var(--ink)}:focus:not(button){outline:0}
  </style>`;
  const $=id=>document.getElementById(id), rect=id=>$(id).getBoundingClientRect();
  const cp=t=>Array.from(t).length, cu=(t,p)=>Array.from(t).slice(0,p).join('').length;
  const key=r=>[r.work,r.line,r.who,r.turn,r.edition,r.rev,r.block].join('/');
  function sample(type) {
    const cast=type==='cast';
    const phrase=cast?'明天再来。':'总量少了四分之一。';
    const repeat=cast?'纸上有一行：':'表下有一行：', end='　墨迹还没干。';
    const other=cast?'🚢　栈桥边的招贴。':'📉　上一页的批注。';
    const lead=cast?'船开了。岸上只剩一只藤箱。':'两次排练结束时，记录了电表读数。';
    const records=(cast?[
      ['主线','角色:旅客','阿芜 · 旅客','初稿','票背的留话','只见信封，没听到信里说什么。'],
      ['另线','角色:渡工','阿芜 · 渡工','初稿','票背的留话','当众念了信，旅客听过全文。'],
      ['主线','角色:旅客','阿芜 · 旅客','改稿','票背的留话','听见“明早”，没听清船班。']
    ]:[
      ['礼堂','表:总电表','联排记录 · 礼堂','初稿','本周的复核','上周两小时，本周一小时。每小时从 6 度升到 9 度。'],
      ['小厅','表:分电表','联排记录 · 小厅','初稿','本周的复核','两周都排两小时。每小时从 6 度降到 4.5 度。'],
      ['礼堂','表:总电表','联排记录 · 礼堂','改稿','本周的复核','本周时长未登记，不能比较每小时。']
    ]).map(([line,who,name,edition,where,why])=>{
      const work=cast?'北渡 · 初遇':'剧场用电', turn='11', rev='sealed1', block='body4';
      const text=other+repeat+phrase+end+lead+where+'。'+repeat+phrase+end+why;
      return {work,line,who,name,edition,where,why,turn,rev,block,text};
    });
    // The author marked the second occurrence in the first source, not the first matching string.
    const start=cp(other+repeat+phrase+end+lead+records[0].where+'。'+repeat);
    const ref={id:key(records[0]),start,stop:start+cp(phrase),unit:'codepoint'};
    const before=cast?'船往东去，海鸟迎着风飞。灯塔照亮两段湿漉漉的铁轨，候船室里已经没有人。':
      '两次联排都用了照明和扩声。用相邻两次抄表值相减，得到一次排练期间的总耗电量。';
    const after=cast?'隔水传来汽笛声。她把票收回口袋，沿着旧铁轨走向码头。':
      '要比较每小时，必须再查两次排练的时长。这里只核对电表记录，不改排练安排。';
    return {cast,phrase,repeat,end,records,ref,before,after};
  }
  function resolve(f, ref) {
    if(ref.unit!=='codepoint')return;
    const rows=f.records.filter(r=>key(r)===ref.id);
    if(rows.length!==1)return;
    const r=rows[0], a=cu(r.text,ref.start), b=cu(r.text,ref.stop);
    const edges=[...new Intl.Segmenter('zh',{granularity:'grapheme'}).segment(r.text)].map(s=>s.index);
    edges.push(r.text.length);
    if(!(Number.isInteger(ref.start)&&Number.isInteger(ref.stop)&&ref.start>=0&&ref.stop<=cp(r.text)&&
      a<b&&edges.includes(a)&&edges.includes(b)&&r.text.slice(a,b)===f.phrase))return;
    return {r,a,b};
  }
  function challenges(type){
    const f=sample(type), ref=f.ref, r=f.records[0], wrongUnit=r.text.slice(ref.start,ref.stop);
    const count=f.records.map(row=>row.text.split(f.repeat+f.phrase+f.end).length-1);
    const actual=resolve(f,ref);f.records.reverse();
    const reversed=resolve(f,ref).r===r, latest=key(f.records[0])!==ref.id;
    const changed=['work','line','who','turn','edition','rev','block'].map(k=>
      !!resolve(f,{...ref,id:key({...r,[k]:'missing'})}));
    const invalidUnit=!!resolve(f,{...ref,unit:'byte'});f.records.push({...r});
    return {count,wrongUnit,phrase:f.phrase,delta:actual.a-ref.start,reversed,latest,changed,
      ambiguous:!!resolve(f,ref),invalidUnit};
  }
  let cfg,f,stage,access,position,late,progress,form,anchor;
  const label=r=>`${r.work} / ${r.line} · ${r.edition} / ${r.name}`;
  function portrait() {
    return `<svg id="art" class="${late&&!cfg.reserve?'late':''}" aria-hidden="true" viewBox="0 0 340 68" preserveAspectRatio="xMidYMid slice">
      <path fill="var(--water)" d="M0 41L122 27L215 44L340 21V68H0Z"/>
      <path fill="none" stroke="var(--base)" stroke-width="2" d="M14 52h72m26 4h125M196 48h77"/>
      ${cfg.picture||late?'<g id="portrait" fill="var(--ink)"><circle cx="116" cy="17" r="9"/><path d="M92 46Q115 1 140 46Z"/></g>':''}</svg>`;
  }
  function facts(r){
    const art=f.cast?portrait():`<table><tr><td>上周</td><td>12 度</td></tr><tr><td>本周</td><td>9 度</td></tr></table>`;
    return `<section id="evidence" aria-label="只看">${art}<h2 id="who" tabindex="-1">${label(r)}</h2>
      <div id="fact">${r.why}</div>${stage==='scene'?`<div id="actions"><button id="full">读全文</button>
      <button id="other">${f.cast?'看另线':'看小厅'}</button><button id="edit">看改稿</button></div>`:''}</section>`;
  }
  function show(next=stage) {
    stage=next;progress=null;form='page';
    const resolved=access&&position?resolve(f,f.ref):null;
    const pane=$('pane');pane.scrollTop=0;pane.replaceChildren();
    const back=$('back');back.disabled=stage==='chat';back.textContent=back.disabled?'对话':'‹ 返回';
    if(!access||!resolved||!position){
      stage='lost';form='none';$('state').textContent='已停止查阅';
      pane.innerHTML=`<p id="notice" tabindex="-1">${!access?'已无权查看。':!position?'句位已失效，不能定位。':'找不到当时的版本。'}</p>`;
      back.disabled=false;back.textContent='离开';$('notice').focus();return;
    }
    const {r,a,b}=resolved;
    const away=['other','edit'].includes(stage),target=away?f.records[stage==='other'?1:2]:r;
    $('state').textContent=({chat:r.work,scene:f.cast?'当场 · 只看':'核算 · 只看',
      article:'全文 · 只看',other:'另查 · 不对应原句',edit:'另查 · 不对应原句'})[stage];
    if(away){pane.innerHTML=facts(target);$('who').focus({preventScroll:true});return}
    if(stage==='article'){
      const cut=a-(r.where+'。'+f.repeat).length;
      pane.innerHTML=`<article>${`<p>${f.before}</p>`.repeat(7)}<section id="block"><span>${r.text.slice(0,cut)}</span><span id="which">${r.text.slice(cut,a)}</span><mark id="word" tabindex="-1">${r.text.slice(a,b)}</mark>${f.end}<span id="why">${r.text.slice(b+f.end.length)}</span></section>
      <strong id="credit">${label(r)}</strong>${`<p>${f.after}</p>`.repeat(9)}</article>`;
      const part=rect('credit').bottom-rect('which').top;
      const top=part<=pane.clientHeight?rect('which').top:rect('word').top;
      const slack=part<=pane.clientHeight?(pane.clientHeight-part)/2:0;
      pane.scrollTop=Math.floor(top-rect('pane').top-Math.min(36,slack));
      $('word').focus({preventScroll:true});return;
    }
    const origin=`<button id="origin" ${stage==='scene'?'disabled':''}><strong>${label(r)} · ${r.where}</strong>
      <span>${f.phrase}</span><i id="seam" aria-hidden="true"></i></button>`;
    const context=(id,p)=>`<section id="${id}" ${stage==='chat'?'':'inert aria-hidden="true"'}>${`<p>${p}</p>`.repeat(7)}</section>`;
    pane.innerHTML=context('prior',f.before)+origin+context('next',f.after);
    const h=pane.clientHeight, y=Math.max(0,Math.min(h-rect('origin').height,Math.round(h*cfg.place)));
    pane.scrollTop=Math.ceil(rect('origin').top-rect('pane').top-y);
    anchor=rect('origin').top-rect('pane').top;
    if(stage==='chat'){$('origin').focus({preventScroll:true});return}
    $('origin').insertAdjacentHTML('afterend',facts(r));
    const need=rect('evidence').height,below=h-anchor-rect('origin').height;
    if(cfg.mode!=='page'&&below>=need){form='below';$('next').remove()}
    else if(cfg.mode!=='page'&&anchor>=need){
      form='above';$('prior').remove();$('origin').before($('evidence'));
      $('evidence').style.marginTop=`${anchor-need}px`;pane.scrollTop=0;
    }else{$('prior').remove();$('next').remove();pane.scrollTop=0}
    // In the below case removing the long tail clamps the scroll position. Keep unused space inert.
    if(form==='below'){
      $('evidence').style.marginBottom=`${below-need}px`;
      pane.scrollTop+=rect('origin').top-rect('pane').top-anchor;
    }
    $('who').focus({preventScroll:true});
  }
  function back(){if(['scene','other','edit','article'].includes(stage))show(stage==='scene'?'chat':'scene')}
  function preview(p){
    if(stage!=='scene')return;
    progress=p;const motion=cfg.mode==='motion'&&form!=='page'&&!matchMedia('(prefers-reduced-motion:reduce)').matches;
    $('seam').style.transform=`scaleX(${motion&&p!=null?1-p*.85:1})`;
  }
  function start(options){
    cfg={mode:'page',type:'cast',picture:true,place:.25,size:18,...options};
    f=sample(cfg.type);access=position=true;late=false;
    document.body.style.fontSize=cfg.size+'px';
    document.body.innerHTML='<header><button id="back"></button><span id="state"></span></header><main id="pane"></main>';
    document.body.onclick=e=>{
      const b=e.target.closest('button');if(!b||b.disabled||progress!=null)return;
      if(stage==='lost'&&b.id==='back'){
        stage='exit';document.body.innerHTML='<p>已退出查阅</p>';return;
      }
      if(b.id==='back')back();else show(({origin:'scene',other:'other',edit:'edit',full:'article'})[b.id]);
    };
    show('chat');
  }
  function change(kind){
    if(kind==='revoke')access=false;
    if(kind==='unlink')position=false;
    if(kind==='replace')f.records[0].rev='replacement';
    if(kind==='late')late=true;
    if(kind==='zoom')document.body.style.fontSize='28px';
    show();
  }
  window.lab={start,change,preview,back,challenges,read:()=>['lost','exit'].includes(stage)?{stage}:({stage,form,progress,anchor,
    id:f.ref.id,range:[f.ref.start,f.ref.stop],motion:matchMedia('(prefers-reduced-motion:reduce)').matches})};
};
