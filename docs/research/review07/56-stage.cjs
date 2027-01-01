// Geometry and pixel witnesses, NOT artwork, an app renderer or a GPU benchmark.
// NODE_PATH and CHROME_BIN as in 52-probe.cjs. No remote resources.
const {chromium} = require('playwright-core');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const assert = require('node:assert/strict');

async function inspect(only2d) {
  const w=320, h=200, focal=320, eyeY=1.2;
  const seats=[-2,-1,0,1,2], heights=[1.2,1.4,1.6];
  // metre: [xLeft, yBottom, xRight, yTop, zDepth]. Thin, parallel, opaque.
  const letter=[-.4,1.4,.4,1.8,8], screen=top=>[-.5,0,.5,top,4];
  const canvas=()=>document.body.appendChild(Object.assign(document.createElement('canvas'), {width:w,height:h}));
  const plan=canvas().getContext('2d',{willReadFrequently:true});
  const flat=canvas().getContext('2d',{willReadFrequently:true});
  const gl=only2d?null:canvas().getContext('webgl2',{antialias:false,depth:true,alpha:false});
  const check=(ok,msg)=>{if(!ok) throw Error(msg)};
  const red=p=>{let n=0;for(let i=0;i<p.length;i+=4)if(p[i]>0)n++;return n};
  const bytes=c=>c.getImageData(0,0,w,h).data;
  const same=(a,b)=>a.length===b.length&&a.every((v,i)=>v===b[i]);
  function overhead(seat,top) {
    plan.fillStyle='#000'; plan.fillRect(0,0,w,h);
    const x=a=>160+a*40, z=a=>180-a*20;
    for(const [l,,r,,d] of [letter,screen(top)]){
      plan.fillStyle=d===letter[4]?'#f00':'#00f';
      plan.fillRect(x(l),z(d)-2,x(r)-x(l),4);
    }
    plan.fillStyle='#fff';plan.fillRect(x(seat)-3,z(0)-3,6,6);
    return bytes(plan);
  }
  // Stronger 2D comparator: at the screen plane, intersect the ray bundle
  // from this eye to the four edges with the opaque screen rectangle.
  function covered(seat,top) {
    const [l,b,r,t,d]=screen(top), f=d/letter[4];
    const X=x=>seat+(x-seat)*f, Y=y=>eyeY+(y-eyeY)*f;
    const fraction=(a,z,m,n)=>Math.max(0,Math.min(z,n)-Math.max(a,m))/(z-a);
    return fraction(X(letter[0]),X(letter[2]),l,r)*fraction(Y(letter[1]),Y(letter[3]),b,t);
  }
  function two(seat,top,opacity=1) {
    flat.fillStyle='#000';flat.fillRect(0,0,w,h);
    for(const [l,b,r,t,d] of [letter,screen(top)]) {
      const X=x=>w/2+(x-seat)*focal/d, Y=y=>h/2-(y-eyeY)*focal/d;
      const edges=[X(l),Y(t),X(r),Y(b)];
      check(edges.every(e=>Math.abs(e-Math.round(e))<1e-6),'fixture needs aligned edges');
      const [x,y,end,base]=edges.map(Math.round);
      flat.fillStyle=d===letter[4]?'#f00':`rgba(0,0,255,${opacity})`;
      flat.fillRect(x,y,end-x,base-y);
    }
    return red(bytes(flat));
  }
  let program, buffer;
  function prepareDepth(){
    check(gl.getParameter(gl.DEPTH_BITS)>0,'no depth');
    program=gl.createProgram();
    function attach(type,source){
      const s=gl.createShader(type);gl.shaderSource(s,source);gl.compileShader(s);
      check(gl.getShaderParameter(s,gl.COMPILE_STATUS),gl.getShaderInfoLog(s));
      gl.attachShader(program,s);gl.deleteShader(s);
    }
    attach(gl.VERTEX_SHADER,`#version 300 es
      layout(location=0) in vec2 corner;
      uniform vec4 edges;
      uniform vec2 eye, scale;
      uniform float d;
      void main(){
        vec2 p=mix(edges.xy,edges.zw,corner)-eye;
        gl_Position=vec4(scale*p,1.1*d-2.0,d);
      }`);
    attach(gl.FRAGMENT_SHADER,`#version 300 es
      precision highp float;
      uniform vec4 color;
      out vec4 pixel;
      void main(){pixel=color;}`);
    gl.linkProgram(program);check(gl.getProgramParameter(program,gl.LINK_STATUS),gl.getProgramInfoLog(program));
    gl.useProgram(program);
    buffer=gl.createBuffer();gl.bindBuffer(gl.ARRAY_BUFFER,buffer);
    gl.bufferData(gl.ARRAY_BUFFER,new Float32Array([0,0,1,0,0,1,1,1]),gl.STATIC_DRAW);
    gl.vertexAttribPointer(0,2,gl.FLOAT,false,0,0);gl.enableVertexAttribArray(0);
    const loc=k=>gl.getUniformLocation(program,k);
    gl.uniform2f(loc('scale'),2*focal/w,2*focal/h);
    gl.clearColor(0,0,0,1);gl.depthFunc(gl.LESS);gl.disable(gl.DITHER);
    gl.enable(gl.BLEND);gl.blendFunc(gl.SRC_ALPHA,gl.ONE_MINUS_SRC_ALPHA);
    return (seat,top,opacity=1,frontFirst=false,depth=true)=>{
      if(depth)gl.enable(gl.DEPTH_TEST);else gl.disable(gl.DEPTH_TEST);
      gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
      gl.uniform2f(loc('eye'),seat,eyeY);
      for(const q of frontFirst?[screen(top),letter]:[letter,screen(top)]) {
        gl.uniform4fv(loc('edges'),q.slice(0,4));gl.uniform1f(loc('d'),q[4]);
        gl.uniform4fv(loc('color'),q===letter?[1,0,0,1]:[0,0,1,opacity]);
        gl.drawArrays(gl.TRIANGLE_STRIP,0,4);
      }
      const pixels=new Uint8Array(w*h*4);
      gl.readPixels(0,0,w,h,gl.RGBA,gl.UNSIGNED_BYTE,pixels);
      const err=gl.getError(), bits=gl.getParameter(gl.DEPTH_BITS), lost=gl.isContextLost(), n=red(pixels);
      check(err===gl.NO_ERROR&&!lost&&bits>0,`seat=${seat} top=${top} red=${n} err=${err} bits=${bits} lost=${lost}`);
      return n;
    };
  }
  const reference=seats.map(s=>overhead(s,heights[0]));
  const output=[]; let changed=0;
  for(const top of heights){
    const visible=[],through=[];
    for(const [i,s] of seats.entries()){
      check(same(reference[i],overhead(s,top)),'footprint changed');
      const expect=Math.round(512*(1-covered(s,top)));
      const original=two(s,top), translucent=two(s,top,.4);
      check(original===expect && translucent===512,'canvas disagrees');
      if(original!==translucent)changed++;
      visible.push(original);through.push(translucent);
    }
    output.push({top,visible,through});
  }
  const depth={status:only2d?'skipped':'unavailable'};
  if(gl)try {
    const three=prepareDepth();
    const control=new Uint8Array(w*h*4);
    gl.clearColor(1,0,0,1);gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
    gl.readPixels(0,0,w,h,gl.RGBA,gl.UNSIGNED_BYTE,control);
    depth.clearRed=red(control);depth.clearBits=gl.getParameter(gl.DEPTH_BITS);
    check(depth.clearRed===w*h && depth.clearBits>0,'clear');
    gl.clearColor(0,0,0,1);
    let wrong=0;
    for(const {top,visible,through} of output)for(const [i,s] of seats.entries()){
      const back=three(s,top), front=three(s,top,1,true);
      check(back===visible[i] && front===visible[i],`seat=${s} top=${top} expected=${visible[i]} back=${back} front=${front}`);
      check(three(s,top,.4)===through[i],'blending disagrees');
      if(three(s,top,1,true,false)!==visible[i])wrong++;
    }
    check(wrong===6,'wrong depth negative control');
    depth.status='verified';depth.wrongWithoutDepth=wrong;
  } catch(e) {
    depth.status='rejected';depth.reason=String(e);
  } finally {
    if(buffer)gl.deleteBuffer(buffer);if(program)gl.deleteProgram(program);
  }
  const exposesGPU=!!navigator.gpu;
  const adapter=exposesGPU&&!only2d?!!(await navigator.gpu.requestAdapter()):null;
  return {seats,depth,exposesGPU,adapter,output,changed};
}

(async()=>{
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'stage56-'));
  const file=path.join(dir,'frame.html');
  fs.writeFileSync(file,'<!doctype html><meta charset="utf-8"><title>坐席</title>',{flag:'wx'});
  let browser;
  try {
    browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
    const p=await browser.newPage({offline:true});
    if(process.env.STAGE_DIAG)p.on('console',m=>console.error(m.text()));
    const requests=[];p.on('request',r=>requests.push(r.url()));
    await p.goto(pathToFileURL(file).href);
    const only2d=process.argv.includes('--2d');
    const result=await p.evaluate(inspect,only2d);
    assert.deepEqual(requests,[pathToFileURL(file).href]);
    assert.deepEqual(result.output.map(o=>o.visible),[
      [512,512,512,512,512],[512,384,256,384,512],[512,256,0,256,512]
    ]);
    assert.equal(result.changed,6);
    if(!only2d&&result.depth.status!=='verified')console.error('WebGL2 NOT validated; use only Canvas 2D:',result.depth);
    if(process.argv.includes('--require-depth'))assert.equal(result.depth.status,'verified');
    console.log(browser.version(),JSON.stringify(result));
  } finally {
    await browser?.close();fs.unlinkSync(file);fs.rmdirSync(dir);
  }
})().catch(e=>{console.error(e);process.exitCode=1});
