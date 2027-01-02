'use strict';
// Trusted local fixture only. This checks the explicit lifecycle, not discovery, Android, or真人 performance.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const url=pathToFileURL(path.join(__dirname,'interrupt.html')).href;
const styles=['day','night','press'];
const sizes=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const out={browser:'',rows:[],actions:0,errors:[],loads:0};
let browser,page;

async function visible(id){return page.locator(id).isVisible()}
async function text(sel='main'){return page.locator(sel).innerText()}
async function click(id){await page.locator(id).click();out.actions++}
async function setUp(style='day',view='a',[w,h,font]=sizes[0]){
  await page.setViewportSize({width:w,height:h});
  await page.goto(url);
  await page.selectOption('#style',style);
  await page.selectOption('#size',String(font));
  await page.selectOption('#view',view);
  await page.waitForTimeout(20);
}
async function layout(label){
  const r=await page.evaluate(()=>{
    const main=document.querySelector('main'),m=main.getBoundingClientRect(),bad=[];
    if(main.scrollWidth>main.clientWidth+1||document.documentElement.scrollWidth>innerWidth+1)bad.push('overflow');
    for(const el of document.querySelectorAll('button,select,textarea')){const b=el.getBoundingClientRect();if(b.width<47.99||b.height<47.99||b.left<-.5||b.right>innerWidth+.5)bad.push(`${el.id}:bounds`)}
    return {bad,view:document.body.dataset.view,fallback:document.body.dataset.fallback,mainHeight:m.height};
  });
  assert.deepEqual(r.bad,[],`${label}: layout`);return r;
}
async function leaveResume(){
  await click('#leave');assert((await text()).includes('未建立可回访点'));assert.equal(await page.locator('#resume').isDisabled(),true);
  await click('#keep');assert((await text()).includes('已留下这一处'));
  await click('#leave');assert.equal(await page.locator('#start').isDisabled(),true);
  await click('#resume');assert.equal(await page.locator('#start').isDisabled(),false);
}
async function lifecycle(style,view){
  await setUp(style,view,sizes[0]);await layout(`${style}/${view}/start`);
  await leaveResume();await click('#start');assert((await text()).includes('正在核对'));
  await click('#step20');assert((await text()).includes('20%'));
  await click('#step80');assert((await text()).includes('80%'));
  await click('#finish');assert((await text()).includes('仍在核对，尚未采用'));assert((await page.locator('#target').innerText())==='待定');
  await click('#confirm');assert((await text()).includes('已核对，尚未采用'));assert.equal(await page.locator('#accept').isDisabled(),false);
  await click('#accept');assert.equal(await page.locator('#target').innerText(),'20:30');assert((await text()).includes('新范围 [13,18)'));assert.equal(await page.locator('#accept').isDisabled(),true);
  await click('#undo');assert.equal(await page.locator('#target').innerText(),'待定');assert((await text()).includes('原范围 [13,15)'));
  return {style,view,acceptedRange:'[13,18)',restoredRange:'[13,15)'};
}
async function cancellation(style){
  await setUp(style,'b',sizes[0]);await click('#keep');await click('#start');await click('#step20');
  const before=await page.locator('#draft').boundingBox();await click('#cancel');
  assert.equal(await page.locator('#target').innerText(),'待定');assert.equal(await page.locator('#accept').isDisabled(),true);
  const after=await page.locator('#draft').boundingBox();assert.equal(Math.round(before.height),Math.round(after.height));
  const seam=await page.locator('#seam').evaluate(el=>({visibility:getComputedStyle(el).visibility,opacity:getComputedStyle(el).opacity,height:el.getBoundingClientRect().height}));
  assert.equal(seam.visibility,'hidden');assert(seam.height>=2);
  await click('#start');await page.keyboard.press('Escape');assert((await text()).includes('系统返回／Escape'));assert.equal(await page.locator('#target').innerText(),'待定');
  return {style,view:'b',cancelled:true,stableHeight:Math.round(before.height)};
}
async function invalidation(style){
  await setUp(style,'b0',sizes[0]);await click('#keep');await click('#start');await click('#finish');await click('#confirm');await click('#accept');
  assert.equal(await page.locator('#target').innerText(),'20:30');await click('#revoke');
  assert.equal(await page.locator('#target').innerText(),'20:30');assert.equal(await page.locator('#undo').isDisabled(),true);assert(!(await text()).includes('20:00 可进'));
  await click('#restore');assert.equal(await page.locator('#target').innerText(),'20:30');assert.equal(await page.locator('#start').isDisabled(),true);assert.equal(await page.locator('#undo').isDisabled(),true);
  await setUp(style,'b0',sizes[0]);await click('#keep');await click('#start');await click('#step20');await click('#change');
  assert((await text()).includes('原选区已变化'));assert.equal(await page.locator('#evidence').count(),0);assert.equal(await page.locator('#start').isDisabled(),true);assert.equal(await page.locator('#target').innerText(),'待定');
  await click('#restore');assert.equal(await page.locator('#source').isVisible(),true);
  await click('#keep');await click('#start');await click('#step20');await click('#revoke');
  assert.equal(await page.locator('#evidence').count(),0);assert(!(await text()).includes('20:00 可进'));assert((await text()).includes('依据不可用，请重新核对'));assert.equal(await page.locator('#undo').isDisabled(),true);
  await click('#restore');assert.equal(await page.locator('#target').innerText(),'待定');
  return {style,invalidation:true,sourceClean:true};
}
async function narrow(){
  await setUp('night','a',sizes[1]);await page.selectOption('#view','b');await page.waitForTimeout(30);
  const r=await layout('narrow');assert.equal(r.view,'a');assert.equal(r.fallback,'true');assert((await text()).includes('已退回整页静态安全态'));
  return {width:320,forcedA:true,noEffect:!(await page.locator('#seam').isVisible())};
}
async function resizeCancel(){
  await setUp('day','b',sizes[0]);await click('#keep');await click('#start');await page.setViewportSize({width:640,height:360});await page.waitForTimeout(30);assert((await text()).includes('换窗：预览已取消'));assert.equal(await page.locator('#accept').isDisabled(),true);
  await setUp('day','a',sizes[0]);await click('#keep');await click('#start');await page.setViewportSize({width:320,height:568});await page.waitForTimeout(30);assert((await text()).includes('换窗：预览已取消'));assert.equal(await page.locator('#accept').isDisabled(),true);return {wideChange:true,shrunkA:true};
}
(async()=>{
  browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  out.browser=browser.version();page=await browser.newPage({offline:true,reducedMotion:'reduce',serviceWorkers:'block'});page.setDefaultTimeout(4000);
  page.on('request',r=>r.url()===url?out.loads++:out.errors.push(`unexpected request ${r.url()}`));page.on('pageerror',e=>out.errors.push(String(e)));
  await page.route('**/*',r=>r.request().url()===url?r.continue():r.abort());
  for(const style of styles){for(const view of ['a','b0','b'])out.rows.push(await lifecycle(style,view));out.rows.push(await cancellation(style));out.rows.push(await invalidation(style));}
  out.rows.push(await narrow());
  out.rows.push(await resizeCancel());
  assert.deepEqual(out.errors,[]);console.log(JSON.stringify(out,null,2));
})().catch(async e=>{console.error(e.stack||e);if(browser)await browser.close();process.exitCode=1}).finally(async()=>{if(browser)await browser.close()});
