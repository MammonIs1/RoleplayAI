'use strict';
const assert = require('node:assert/strict');
const {chromium} = require('playwright-core');
const scenes = JSON.parse(require('node:fs').readFileSync(0,'utf8'));
const sizes = [[390,844,18],[320,568,24],[640,360,20]];

// Synthetic examples only. No real save, URL, clipboard, IPC or request path.
function draw({skin, dir, font, order, data}) {
  const root=document.documentElement;
  root.lang='zh-CN';root.dir=dir;root.dataset.skin=skin;root.style.fontSize=font+'px';
  const el=(tag,cls='',text='')=>{
    const e=document.createElement(tag);e.className=cls;e.textContent=text;return e;
  };
  const lit=['浅色','深色'], edition={A:'晴昼 · 边签',B:'蓝夜 · 渡灯',C:'画报 · 套印'}[skin];
  const main=el('main');document.body.replaceChildren(main);
  const home={i:0,dark:0};let trial, revision=0;
  const describe=s=>`${data[s.i].name} · ${lit[s.dark]}`;
  function key(label,fn) {
    const version=revision,b=el('button','',label);b.type='button';
    b.onclick=()=>{if(revision===version)fn();};return b;
  }
  function paint(s) {
    root.dataset.dark=s.dark?'yes':'no';
    const {color}=data[s.i];root.style.setProperty('--a',color);
    const base=getComputedStyle(root).getPropertyValue('--base').trim();
    const rgb=hex=>hex.slice(1).match(/../g).map(c=>parseInt(c,16));
    const wash=rgb(base).map((c,i)=>Math.round(.84*c+.16*rgb(color)[i]));
    root.style.setProperty('--wash',`rgb(${wash.join(',')})`);
  }
  function close(save) {
    if(save)Object.assign(home,trial);trial=null;revision++;paint(home);
    const again=key('再试',open);
    main.replaceChildren(el('h1','',`模拟偏好：${describe(home)}`),again);
    again.focus();
  }
  function open() {
    revision++; trial={...home};
    const head=el('header');head.append(el('span','',edition),el('span','','离线演示 · 不写设置'));
    const title=el('h1'), controls=el('div','controls'), article=el('article'), foot=el('footer');
    article.tabIndex=-1;article.setAttribute('aria-label','聊天样张');
    function group(name,kind,labels) {
      const fs=el('fieldset'), box=el('div');box.setAttribute('role','radiogroup');box.setAttribute('aria-label',name);
      const radios=labels.map((text,i)=>{
        const b=key('',()=>{trial[kind]=i;refresh();});
        b.setAttribute('role','radio'); b.setAttribute('aria-label',text);
        if(kind==='i'){
          const p=el('i','swatch');p.style.setProperty('--c',data[i].color);p.setAttribute('aria-hidden','true');b.append(p);
        }
        b.append(el('span','',text));
        b.onkeydown=event=>{
          const right=dir==='rtl'?-1:1, step={ArrowRight:right,ArrowLeft:-right,ArrowUp:-1,ArrowDown:1};
          const k=event.key, n=labels.length;
          const j=k==='Home'?0:k==='End'?n-1:Object.hasOwn(step,k)?(i+step[k]+n)%n:null;
          if(j!==null){event.preventDefault();radios[j].focus();radios[j].click();}
        };
        box.append(b);return b;
      });
      fs.append(el('legend','',name),box);controls.append(fs);return radios;
    }
    const colors=group('试强调色','i',data.map(x=>x.name)), lights=group('试底色','dark',lit);
    function refresh() {
      paint(trial);
      title.textContent=`试色：${describe(trial)}`;
      for(const [radios,current] of [[colors,trial.i],[lights,trial.dark]]) radios.forEach((b,i)=>{
        b.tabIndex=i===current?0:-1;b.setAttribute('aria-checked',String(i===current));
      });
      const sample=data[trial.i].marks[trial.dark];
      const note=el('p','notice');note.append(el('b','','下次发送'),'仅随下一条新消息发送，不用于重试或备用模型');
      const proof=el('div','proof');proof.append(el('cite','','引自 · 北渡公告'),el('b','','△ 暂停航行'));
      const table=el('table');
      for(const [index,row] of [['渡口','时间','通行'],['北渡','09:30','不开船'],['南渡','11:30','待定']].entries()) {
        const tr=table.insertRow();
        for(const value of row){
          const c=el(index?'td':'th','',value);if(!index)c.scope='col';
          if(index)c.style.setProperty('--sample',index===1?'#f6f6f7':'#d4a94a');tr.append(c);
        }
      }
      const caption=el('p','note','色签保留原色，文字用正文字色。');
      const fig=el('figure');fig.append(el('figcaption','','早 · 只比较同色的两线'));
      for(const [name,,values] of [sample.lines[0],sample.lines[8]]) {
        const track=el('div','track');track.style.setProperty('--length',values[0]*10+'%');
        track.append(el('span','',name),el('i'),el('b','',String(values[0])));fig.append(track);
      }
      const low=['提示','引用','状态','不'].filter((_,i)=>[sample.notice,sample.cite,sample.warning,sample.prefix][i]<4.5);
      const why=el('p','note',low.length?'原版对比低：'+low.join('、'):'这四处原色过线');
      article.replaceChildren(note,proof,table,caption,fig,why);
    }
    const swap=key('看样张',()=>{
      const showing=controls.hidden;
      controls.hidden=!showing;
      if(showing) {
        swap.textContent='看样张';foot.prepend(swap);colors[trial.i].focus();
      } else {
        // Read at full size, return to the same radio, never apply or move a pending apply target.
        swap.textContent='回色板';title.after(swap);swap.focus();window.scrollTo(0,0);
      }
    });
    foot.append(swap,key('取消',()=>close(false)),key('模拟采用',()=>close(true)));
    title.setAttribute('aria-live','polite');
    main.replaceChildren(head,title,...(order==='names'?[controls,article]:[article,controls]),foot);
    refresh();window.scrollTo(0,0);
  }
  open();
}

function measure() {
  const get=selector=>document.querySelector(selector), all=selector=>[...document.querySelectorAll(selector)];
  const rect=e=>e.getBoundingClientRect(), inside=r=>r.left>=-1&&r.right<=innerWidth+1&&r.top>=-1&&r.bottom<=innerHeight+1;
  const keys=all('button').filter(e=>e.getClientRects().length), boxes=keys.map(rect), swatches=all('[role=radio]').slice(0,8);
  const targets=boxes.every((a,i)=>a.width>=48&&a.height>=48&&boxes.slice(i+1).every(b=>
    a.right<=b.left||b.right<=a.left||a.bottom<=b.top||b.bottom<=a.top));
  const range=document.createRange();
  const lines=e=>{range.selectNodeContents(e);return [...range.getClientRects()];};
  const full=sel=>all(sel).every(e=>inside(rect(e))&&lines(e).every(inside));
  const clear=all('main *').every(e=>rect(e).left>=-1&&rect(e).right<=innerWidth+1
    &&(e.clientWidth===0||e.scrollWidth<=e.clientWidth+1));
  function lum(color) {
    const values=color.match(/[\d.]+/g).map(Number);
    if(values.length!==3) throw new Error('expected opaque ink '+color);
    return values.reduce((s,c,i)=>{c/=255;return s+[.2126,.7152,.0722][i]*(c<=.04045?c/12.92:((c+.055)/1.055)**2.4);},.05);
  }
  function ratio(e) {
    const a=lum(getComputedStyle(e).color);let bg=e;
    while(getComputedStyle(bg).backgroundColor==='rgba(0, 0, 0, 0)') bg=bg.parentElement;
    const b=lum(getComputedStyle(bg).backgroundColor);return Math.max(a,b)/Math.min(a,b);
  }
  const text=all('main *').filter(e=>[...e.childNodes].some(n=>n.nodeType===3&&n.textContent.trim()));
  const palette=swatches.every(b=>rect(b).width>=48&&inside(rect(b))), example=full('.notice,.proof,table');
  return {targets,clear,palette,example,both:palette&&example,all:full('article,footer,[role=radio]'),
    windowed:example&&full('h1,main>button'),focus:document.activeElement.innerText,
    visible:swatches.filter(b=>inside(rect(b))).length,min:Math.min(...text.map(ratio),ratio(get('[aria-checked=true] .swatch'))),
    selected:all('[aria-checked=true]').map(b=>b.innerText),values:all('td,.track b').map(c=>c.textContent),
    reason:get('article p:last-child').textContent};
}

async function run(){
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  const results=[], errors=[]; let checks=0, min=99, paths=0,snapshots=0;
  try {
    for(const [width,height,font] of sizes){
      const ctx=await browser.newContext({viewport:{width,height},hasTouch:true,offline:true,reducedMotion:'reduce',
        serviceWorkers:'block',acceptDownloads:false});
      await ctx.route('**/*',r=>{errors.push('network');return r.abort();});
      const page=await ctx.newPage();page.setDefaultTimeout(4000);page.on('pageerror',e=>errors.push(e.message));
      await page.addStyleTag({path:require('node:path').join(__dirname,'stage.css')});
      const radio=(name,checked)=>page.getByRole('radio',{name,checked,exact:true});
      const action=name=>page.getByRole('button',{name,exact:true});
      for(const skin of 'ABC') for(const dir of ['ltr','rtl']) for(const order of ['names','proof']){
        const label=[width,skin,dir,order];
        await page.evaluate(draw,{font,dir,skin,order,data:scenes});
        if(process.argv.includes('--shape')){
          await page.evaluate(()=>{
            for(const label of ['金','深色','看样张'])
              [...document.querySelectorAll('button')].find(b=>b.textContent===label).click();
          });
          const r=await page.evaluate(measure);
          assert(r.clear&&r.targets&&r.focus==='回色板'&&r.windowed,JSON.stringify([label,r]));
          snapshots++;continue;
        }
        async function verify(i,dark,top=false){
          if(top)await page.evaluate(()=>scrollTo(0,0));
          const r=await page.evaluate(measure), name=scenes[i].name;
          assert(r.clear&&r.targets&&r.min>=4.5,JSON.stringify([label,r]));
          assert.deepEqual(r.values,['北渡','09:30','不开船','南渡','11:30','待定','1','9']);
          assert.deepEqual(r.selected,[name,['浅色','深色'][dark]]);
          assert.equal(await radio(name,true).count(),1);
          assert.equal(r.reason.includes('不'),!dark);
          min=Math.min(min,r.min);checks++;return r;
        }
        await verify(0,0);
        for(const d of [0,1]){
          await radio(['浅色','深色'][d]).tap();
          for(const [i,scene] of scenes.entries()) {
            await radio(scene.name).tap();const r=await verify(i,d,i===7);
            if(i===7)results.push({width,skin,dir,order,d,...r});
          }
        }
        await action('看样张').tap();
        const windowed=await page.evaluate(measure);
        assert(windowed.clear&&windowed.targets&&windowed.focus==='回色板'&&windowed.windowed,label.join(':'));
        assert.equal(await page.getByRole('radio').count(),0);
        assert.equal(await page.locator('h1').innerText(),'试色：金 · 深色');
        await action('回色板').tap();assert(await radio('金').evaluate(e=>e===document.activeElement));
        await page.keyboard.press(dir==='rtl'?'ArrowRight':'ArrowLeft');await verify(6,1);
        await page.keyboard.press('End');await verify(7,1);
        await page.evaluate(()=>{window.oldSave=[...document.querySelectorAll('button')].find(b=>b.textContent==='模拟采用');});
        await action('取消').tap();await page.evaluate(()=>window.oldSave.click());
        assert.equal(await page.locator('h1').innerText(),'模拟偏好：珊瑚红 · 浅色');
        await action('再试').tap();await verify(0,0);
        await radio('金').tap();await radio('深色').tap();await action('模拟采用').tap();
        assert.equal(await page.locator('h1').innerText(),'模拟偏好：金 · 深色');
        await action('再试').tap();await verify(7,1);paths++;
      }
      await ctx.close();
    }
    assert.deepEqual(errors,[]);
    if(process.argv.includes('--shape')){assert.equal(snapshots,36);console.log('geometry',snapshots);return;}
    for(const [width] of sizes)for(const order of ['names','proof']){
      const rows=results.filter(x=>x.width===width&&x.order===order);
      console.log(width,order,rows.length,...['palette','example','both','all'].map(k=>k+'='+rows.filter(x=>x[k]).length),
        'swatches='+rows.map(x=>x.visible).join(','));
    }
    console.log('paths',paths,'checks',checks,'sample and return',paths,'minimum',min.toFixed(3),'browser',browser.version());
  } finally {await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
