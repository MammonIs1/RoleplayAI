'use strict';
const assert = require('node:assert/strict');
const {chromium} = require('playwright-core');
const scene = JSON.parse(require('node:fs').readFileSync(0, 'utf8'));
const sizes = [[390,844,18],[320,568,24],[640,360,20]];

// No external destinations, no URL carried into the proof, no original stored in the result.
function start({scene,skin,dir,font,layout,conflict}) {
  const root=document.documentElement;
  root.lang='zh-CN';root.dir=dir;root.dataset.skin=skin;root.style.fontSize=font+'px';
  const make=(tag,txt='')=>{const e=document.createElement(tag);e.textContent=txt;return e;};
  const main=make('main');document.body.replaceChildren(main);
  let generation=0, revision=7, output=null, route='home';
  const edition={A:'边签',B:'渡灯',C:'套印'}[skin];
  const names=['照阅读版排','纸张清样'];
  function button(name,fn) {
    const g=generation, b=make('button',name);
    b.onclick=()=>{if(g===generation)fn();};return b;
  }
  function home(status='北渡 09:30') {
    route='home';generation++;
    const block=make('div'), b=button('核表图',()=>open(layout));block.className='home';
    block.append(make('h1',status),b);main.replaceChildren(block);b.focus();
  }
  function cell(el,r,c) {
    const t=scene.rows[r][c];el.dataset.key=`${r}:${c}`;
    if(r===2&&c===2){
      const [a,b]=scene.strike;
      el.append(t.slice(0,a),make('s',t.slice(a,b)),t.slice(b));
    }else if(r===1&&c===3){el.append(t.slice(0,-1),make('b',t.slice(-1)));}
    else if(r===2&&c===3){el.append(make('code',t));}
    else el.textContent=t;
    if(c===1||c===3)el.dir='ltr';
    return el;
  }
  function open(kind) {
    generation++;route='proof';const seen=revision;
    const head=make('header'), body=make('article'), scope=make('aside'), crop=make('section'), foot=make('footer');
    const exit=button('回原句',()=>home()), swap=button('换排法',()=>open(1-kind));
    head.append(exit,make('h1',names[kind]),swap);
    scope.append(make('span',`${edition} · 两行五列 · 不带网址`));
    if(conflict)scope.append(make('b','第六格未入表：'+scene.note));
    crop.setAttribute('aria-label','图内范围');crop.tabIndex=0;
    if(!kind){
      const table=make('table'), thead=make('thead'), tbody=make('tbody');
      table.append(thead,tbody);
      scene.rows.forEach((row,r)=>{
        const tr=make('tr');
        row.forEach((_,c)=>{
          const el=cell(make(!r||!c?'th':'td'),r,c);if(!r||!c)el.scope=!r?'col':'row';tr.append(el);
        });
        (r?tbody:thead).append(tr);
      });crop.append(table);
    }else{
      crop.className='paper';
      for(const r of [1,2]){
        const dl=make('dl');
        scene.rows[r].forEach((_,c)=>{
          const pair=make('div');pair.append(cell(make('dt'),0,c),cell(make('dd'),r,c));dl.append(pair);
        });crop.append(dl);
      }
    }
    body.append(scope,crop);
    foot.append(make('span','离线试排 · 不写文件'));
    if(conflict)foot.append(make('strong','有更正，先停下'));
    else{
      const apply=button('模拟取图',()=>{
        if(seen!==revision){home('已换稿，请重核');return;}
        output=[...crop.querySelectorAll('[data-key]')].map(e=>[e.dataset.key,e.textContent]);
        home('已模拟 · 未保存');
      });apply.className='apply';foot.append(apply);
    }
    main.replaceChildren(head,body,foot);exit.focus();
  }
  window.probe={change:()=>revision++, state:()=>({output,route,revision})};
  document.onkeydown=e=>{if(e.key==='Escape'&&route==='proof')home();};
  home();
}

function inspect() {
  const q=s=>document.querySelector(s), all=s=>[...document.querySelectorAll(s)];
  const crop=q('section'), body=q('article'), box=e=>e.getBoundingClientRect();
  function seen(el,inside=false) {
    const r=document.createRange();r.selectNodeContents(el);
    return [...r.getClientRects()].every(t=>{
      const a=box(body), b=box(crop);
      return t.left>=Math.max(0,inside?b.left:0)-1&&t.right<=Math.min(innerWidth,inside?b.right:innerWidth)+1&&
        t.top>=a.top-1&&t.bottom<=a.bottom+1;
    });
  }
  const cells=all('[data-key]'), first=cells.slice(0,10);
  const buttons=all('button').map(box);
  const valid=buttons.every((b,i)=>b.left>=0&&b.top>=0&&b.bottom<=innerHeight&&b.right<=innerWidth&&
    b.width>=48&&b.height>=48&&buttons.slice(0,i).every(a=>a.right<=b.left||b.right<=a.left||a.bottom<=b.top||b.bottom<=a.top));
  return {values:cells.map(e=>[e.dataset.key,e.textContent]),title:q('h1').textContent,
    fontSizes:[...new Set(cells.map(e=>parseFloat(getComputedStyle(e).fontSize)))],
    targets:valid,focus:document.activeElement.textContent,scope:q('aside').textContent,
    clear:document.documentElement.scrollWidth<=innerWidth&&body.scrollWidth<=body.clientWidth&&
      document.documentElement.scrollHeight<=innerHeight&&cells.every(e=>e.scrollWidth<=e.clientWidth+1),
    warning:seen(q('aside')),spill:crop.scrollWidth-crop.clientWidth,
    strike:q('s').textContent,bold:q('section b').textContent,code:q('code').textContent,
    north:first.every(e=>seen(e,true)),all:cells.every(e=>seen(e,true)),
    visible:cells.filter(e=>seen(e,true)).map(e=>e.dataset.key)};
}

async function run(){
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  const errors=[],rows=[];let paths=0,checks=0;
  try{
    for(const [width,height,font] of sizes){
      const ctx=await browser.newContext({viewport:{width,height},hasTouch:true,offline:true,reducedMotion:'reduce',
        serviceWorkers:'block',acceptDownloads:false});
      await ctx.route('**/*',r=>{errors.push('network');return r.abort();});
      const page=await ctx.newPage();page.on('pageerror',e=>errors.push(e.message));page.setDefaultTimeout(4000);
      await page.setContent('<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"></head><body></body></html>');
      await page.addStyleTag({path:require('node:path').join(__dirname,'stage.css')});
      const key=name=>page.getByRole('button',{name,exact:true});
      for(const skin of 'ABC')for(const dir of ['ltr','rtl'])for(const layout of [0,1])for(const conflict of [true,false]){
        const label=[width,skin,dir,layout,conflict];
        await page.evaluate(start,{scene,skin,dir,font,layout,conflict});
        const enter=async()=>key('核表图').tap();
        async function back(text){
          assert.equal(await page.locator('h1').textContent(),text);
          assert(await key('核表图').evaluate(e=>e===document.activeElement));
          const state=await page.evaluate(()=>window.probe.state());assert.equal(state.route,'home');return state.output;
        }
        const expected=kind=>kind?[1,2].flatMap(r=>scene.rows[r].flatMap((v,c)=>[['0:'+c,scene.rows[0][c]],[r+':'+c,v]])):
          scene.rows.flatMap((row,r)=>row.map((v,c)=>[r+':'+c,v]));
        async function check(kind){
          const r=await page.evaluate(inspect);
          assert(r.targets&&r.clear&&r.warning,JSON.stringify([label,kind,r]));
          assert.deepEqual(r.fontSizes,[font]);
          assert.deepEqual(r.values,expected(kind));assert.equal(r.strike,'停航');assert.equal(r.bold,'米');assert.equal(r.code,'2.6 m');
          assert.equal(r.title,['照阅读版排','纸张清样'][kind]);assert.equal(r.focus,'回原句');
          assert.equal(r.scope.includes(scene.note),conflict);assert.equal(await key('模拟取图').count(),conflict?0:1);
          assert.equal(await page.locator('a,[href],[src]').count(),0);
          checks++;return r;
        }
        await enter();const r=await check(layout);rows.push({width,layout,conflict,...r});
        const keys=new Set(r.visible);
        for(const which of ['1:2','1:4','2:4']){
          await page.locator(`[data-key="${which}"]`).evaluate(e=>e.scrollIntoView({block:'center',inline:'center'}));
          const p=await page.evaluate(inspect);assert(p.targets&&p.clear&&p.visible.includes(which));
          p.visible.forEach(k=>keys.add(k));
        }
        assert(keys.has('1:2')&&keys.has('1:4')&&keys.has('2:4'));
        await key('换排法').tap();await check(1-layout);
        if(!conflict)await key('模拟取图').evaluate(e=>{window.stale=e;});
        await page.keyboard.press('Escape');
        if(!conflict)await page.evaluate(()=>window.stale.click());
        assert.equal(await back('北渡 09:30'),null);
        await enter();await key('回原句').tap();assert.equal(await back('北渡 09:30'),null);
        if(!conflict){
          await enter();await page.evaluate(()=>window.probe.change());await key('模拟取图').tap();
          assert.equal(await back('已换稿，请重核'),null);
          await enter();await key('模拟取图').tap();assert.deepEqual(await back('已模拟 · 未保存'),expected(layout));
        }
        paths++;
      }
      await ctx.close();
    }
    assert.deepEqual(errors,[]);
    for(const [width] of sizes)for(const layout of [0,1])for(const conflict of [true,false]){
      const set=rows.filter(r=>r.width===width&&r.layout===layout&&r.conflict===conflict);
      console.log(width,layout,conflict,'n='+set.length,'north='+set.filter(r=>r.north).length,'both='+set.filter(r=>r.all).length,
        'spill='+set.map(r=>r.spill).join(','),'northSeen='+set.map(r=>r.visible.filter(k=>k.startsWith('1:')).length).join(','),
        'where='+set.map(r=>r.visible.filter(k=>k.startsWith('1:')).map(k=>k[2]).join('')).join(','));
    }
    console.log('paths',paths,'checks',checks,'browser',browser.version());
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
