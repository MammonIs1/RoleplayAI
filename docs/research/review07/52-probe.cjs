// node 52-probe.cjs with NODE_PATH and CHROME_BIN as for 51-probe.cjs. No application data.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');
const install=require('./52-scene.cjs');

// Exercise controls without claiming hit testing. A smaller touch + pixel sample follows.
function check({width,height,dark,reduced,picture}){
  const $=id=>document.getElementById(id),box=id=>$(id).getBoundingClientRect();
  const see=id=>box(id).top>=box('pane').top&&box(id).bottom<=box('pane').bottom;
  function must(cond,why){if(!cond)throw Error(`${width}x${height} ${why} ${JSON.stringify(lab.read())}`)}
  function press(id,stage){$(id).click();must(lab.read().stage===stage,id)}
  const shot=()=>[...document.querySelectorAll('#origin,#who,#fact,#actions button,#back')].map(el=>{
    const {x,y,width,height}=el.getBoundingClientRect();return [el.id,el.textContent,x,y,width,height];
  });
  const scene=()=>({focus:document.activeElement.id,form:lab.read().form,top: $('pane').scrollTop,shot:shot()});
  const eq=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
  const track=()=>['origin','word','which','why','credit','back'].map(id=>$(id)?.textContent);
  const reports=[];
  for(const type of ['cast','meter'])for(const place of [.16,.48,.72]){
    const expected=type==='cast'?['明天再来。','主线 · 初稿','阿芜 · 旅客','只见信封','当众念了信','听见“明早”']:
      ['总量少了四分之一。','礼堂 · 初稿','联排记录 · 礼堂','从 6 度升到 9 度','降到 4.5 度','不能比较每小时'];
    let first,still,whole;
    for(const mode of ['page','inline','motion']){
      lab.start({type,place,mode,picture});
      must(lab.read().motion===reduced&&matchMedia('(prefers-color-scheme:dark)').matches===dark,'media');
      const initial=lab.read(), y=box('origin').top, text=$('origin').innerText;
      must(see('origin')&&text.includes(expected[0])&&text.includes(expected[1]),'origin');
      press('origin','scene');const base=scene();
      const center=()=>box('full').top+box('full').height/2;
      const action=center(),pair=see('origin')&&see('evidence');
      const diff=Math.abs(box('origin').top-y),retained=base.form!=='page';
      must(base.focus==='who'&&(!retained||(diff<1&&see('origin')&&see('evidence'))),'fit');
      must(!!$('portrait')===(type==='cast'&&picture),'avatar');
      must($('who').innerText.includes(expected[1])&&$('who').innerText.includes(expected[2])&&
        $('fact').innerText.includes(expected[3]),'stage');
      // Above preserves the quote's y but puts actions before it. Compare contents separately from order.
      const order=shot().map(s=>s[0]);
      must((order.indexOf('full')<order.indexOf('origin'))===(base.form==='above'),'order');
      const contents=shot().map(s=>s.slice(0,2)).sort((a,b)=>a[0].localeCompare(b[0]));
      if(mode==='page')first=contents;else must(eq(first,contents),'different content');
      if(mode==='inline')still=base;
      if(mode==='motion')must(eq(base,still),'changed resting geometry');
      const widths=[];
      for(const p of [.2,.8,.8,.2,1]){
        lab.preview(p);widths.push(Math.round(box('seam').width*10)/10);
        $('full').click();must(eq(base,scene())&&lab.read().progress===p,'preview committed or moved');
      }
      must(eq(widths,mode==='motion'&&retained&&!reduced?[56.4,21.8,21.8,56.4,10.2]:[68,68,68,68,68]),'seam');
      lab.preview(null);must(eq(base,scene())&&box('seam').width===68,'cancel');
      for(const [id,fragment] of [['other',expected[4]],['edit',expected[5]]]){
        press(id,id);must(!$('origin')&&!$('seam')&&$('fact').innerText.includes(fragment)&&
          $('state').innerText.includes('不对应'),'wrong alternative');
        press('back','scene');must(eq(base,scene()),'did not return to source');
      }
      press('full','article');
      function read(){
        const word=$('word'),block=$('block'),pre=document.createRange();
        pre.selectNodeContents(block);pre.setEndBefore(word);
        must(word.innerText===expected[0]&&Array.from(pre.toString()).length===initial.range[0]&&
          pre.toString().includes(expected[0])&&$('credit').innerText.includes(expected[1])&&
          $('why').innerText.includes(expected[3])&&document.activeElement===word,'wrong occurrence');
        const all=['which','word','why','credit'].every(see);
        const fits=box('credit').bottom-box('which').top<=$('pane').clientHeight-1;
        must(see('word')&&(!fits||all),'lost word or group');
        must($('pane').scrollWidth===$('pane').clientWidth,'article width');
        return all;
      }
      const normal=read(),version=track();lab.change('zoom');const large=read();
      must(eq(version,track()),'zoom changed text');
      press('back','scene');const after=lab.read().form;
      const order2=shot().map(s=>s[0]);
      must((order2.indexOf('full')<order2.indexOf('origin'))===(after==='above'),'order after reflow');
      // Compare returning to the title vs restoring ordinary browser focus to the action that opened the article.
      const delta=Math.round(center()-action), pair2=see('origin')&&see('evidence'),visible=see('full');
      must(document.activeElement===$('who'),'unexpected focus');
      $('full').focus();const focused=see('full'),quote=see('origin');
      const geo={pair,pair2,delta,visible,focused,quote};
      if(mode==='page')whole=geo;
      press('back','chat');must($('origin').innerText===text&&lab.read().id===initial.id&&
        document.activeElement===$('origin')&&see('origin'),'wrong return');
      press('origin','scene');lab.preview(.8);lab.back();
      must(lab.read().stage==='chat'&&lab.read().progress===null&&$('origin').innerText===text,'back commit');
      if(mode==='inline')reports.push({type,place,form:base.form,after,normal,large,whole,inset:geo});
    }
  }
  return reports;
}

function interventions(){
  const $=id=>document.getElementById(id), point=()=>{
    const b=$('full').getBoundingClientRect();return [b.x+b.width/2,b.y+b.height/2];
  };
  const picks=[];let lost=0;
  for(const place of [.16,.48,.72])for(const reserve of [false,true]){
    lab.start({mode:'inline',place,picture:false,reserve});$('origin').click();
    const old=point(),before=lab.read().form;lab.change('late');
    const now=point(),target=document.elementFromPoint(...old)?.closest('button')?.id;
    picks.push([place,reserve,before,lab.read().form,Math.round(now[1]-old[1]),target||'-']);
  }
  for(const type of ['cast','meter'])for(const mode of ['page','inline','motion']){
    for(const state of ['preview','article','other'])for(const failure of ['unlink','replace','revoke']){
      lab.start({mode,type});$('origin').click();
      if(state==='preview')lab.preview(.8);else $(state==='article'?'full':'other').click();
      lab.change(failure);lab.back();lab.preview(null); // A stale completion cannot expose the old view.
      const notice={unlink:'句位',replace:'版本',revoke:'无权'}[failure];
      if(lab.read().stage!=='lost'||lab.read().id||!$('notice')?.innerText.includes(notice)||document.activeElement!==$('notice')||
        /阿芜|总量|明天再来|北渡|电表|礼堂|旅客/.test(document.body.innerHTML)||$('seam'))throw Error('stale');
      $('back').click();if(lab.read().stage!=='exit')throw Error('trapped');lost++;
    }
  }
  return {picks,lost};
}

async function pixels(page,options){
  const {type,mode}=options,tap=async id=>page.locator('#'+id).tap();
  await page.evaluate(o=>lab.start(o),options);await tap('origin');
  const snap=async p=>{
    await page.evaluate(p=>lab.preview(p),p);
    return (await page.screenshot({type:'png'})).toString('base64');
  };
  const rest=await snap(null), hold=await snap(.8), again=await snap(.8), cancel=await snap(null);
  assert.ok(hold===again&&cancel===rest,'unstable hold or cancel');
  const result=await page.evaluate(async ([rest,hold])=>{
    const data=async s=>{
      const blob=new Blob([Uint8Array.from(atob(s),c=>c.charCodeAt(0))],{type:'image/png'});
      const image=await createImageBitmap(blob),c=new OffscreenCanvas(image.width,image.height);
      const ctx=c.getContext('2d');ctx.drawImage(image,0,0);image.close();
      return ctx.getImageData(0,0,c.width,c.height);
    };
    const a=await data(rest),b=await data(hold),box=document.getElementById('seam').getBoundingClientRect();
    let changed=0,outside=0;
    for(let i=0;i<a.data.length;i+=4){
      if([0,1,2,3].every(j=>a.data[i+j]===b.data[i+j]))continue;
      const x=i/4%a.width,y=Math.floor(i/4/a.width);changed++;
      if(x<Math.floor(box.left)||x>=Math.ceil(box.right)||y<Math.floor(box.top)||y>=Math.ceil(box.bottom))outside++;
    }
    return {changed,outside,reduce:matchMedia('(prefers-reduced-motion:reduce)').matches};
  },[rest,hold]);
  assert.equal(result.outside,0);assert.equal(result.changed>0,mode==='motion'&&!result.reduce);
  await tap('full');await tap('back');await tap('back');
  assert.equal(await page.evaluate(()=>lab.read().stage),'chat');
  console.log('pixels',type,mode,result);return rest;
}

async function main(){
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true,
    args:['--disable-background-networking','--disable-gpu','--disable-dev-shm-usage']});
  try{
    console.log('Chromium',browser.version());
    const page=await browser.newPage({offline:true,hasTouch:true,isMobile:true,deviceScaleFactor:1});
    page.setDefaultTimeout(4800);const errors=[];
    page.on('request',()=>errors.push('unexpected request'));page.on('pageerror',e=>errors.push(e.message));
    await page.evaluate(install);
    for(const type of ['cast','meter']){
      const x=await page.evaluate(type=>lab.challenges(type),type);
      assert.deepEqual(x.count,[2,2,2]);assert.ok(x.reversed&&x.latest&&x.delta===1&&x.wrongUnit!==x.phrase);
      assert.ok(!x.changed.some(Boolean)&&!x.invalidUnit&&!x.ambiguous);console.log('locator',type,x.wrongUnit,x.delta);
    }
    let runs=0;
    for(const [width,height] of [[320,568],[390,844],[780,400],[320,278]]){
      await page.setViewportSize({width,height});let ref;
      for(const dark of [false,true])for(const reduced of [false,true])for(const picture of [false,true]){
        await page.emulateMedia({colorScheme:dark?'dark':'light',reducedMotion:reduced?'reduce':'no-preference'});
        const rows=await page.evaluate(check,{width,height,dark,reduced,picture});runs+=3*rows.length;
        if(ref)assert.deepEqual(rows,ref);else ref=rows;
      }
      console.log(width,height,ref.map(r=>`${r.type[0]}${r.place} ${r.form[0]}→${r.after[0]} ${+r.normal}${+r.large}`).join(' | '));
      for(const mode of ['whole','inset']){
        const data=ref.map(row=>row[mode]);
        const count=['pair','pair2','visible','focused','quote'].map(k=>data.filter(x=>x[k]).length);
        console.log('geometry',mode,count,'delta',data.map(x=>x.delta));
      }
      if(height>=568){
        const x=await page.evaluate(interventions);assert.equal(x.lost,54);
        assert.ok(x.picks.filter(v=>v[1]).every(v=>!v[4]&&v[5]==='full'));
        console.log('lost',x.lost,'late',JSON.stringify(x.picks));
      }
    }
    await page.setViewportSize({width:390,height:844});
    for(const type of ['cast','meter'])for(const reduced of [false,true]){
      await page.emulateMedia({colorScheme:type==='cast'?'light':'dark',reducedMotion:reduced?'reduce':'no-preference'});
      const a=await pixels(page,{type,mode:'inline'}),b=await pixels(page,{type,mode:'motion'});
      assert.ok(a===b,'different initial pixels');
    }
    assert.deepEqual(errors,[]);console.log('routes',runs,'no page errors or requests');
  }finally{await browser.close()}
}
main().catch(e=>{console.error(e);process.exitCode=1});
