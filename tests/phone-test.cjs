// Run after ./test.sh with Playwright installed, from the TVLock directory.
const {spawn}=require('node:child_process');
const {createInterface}=require('node:readline');
const {once}=require('node:events');
const assert=require('node:assert/strict');
const pw=require(process.env.PLAYWRIGHT_MODULE || 'playwright');

async function run(browser,mode,engine) {
  const child=spawn('java',['-cp','build/tests','cn.home.tvguard.PhoneHarness',mode],{stdio:['ignore','pipe','inherit']});
  const lines=createInterface({input:child.stdout});
  const ready=once(lines,'line');
  const page=await browser.newPage({viewport:{width:375,height:740},isMobile:true,hasTouch:true});
  page.setDefaultTimeout(4000);
  page.on('pageerror',e=>console.error(e.message));
  let calls=0;
  const posts=[];
  page.on('request',req=>{if(req.method()==='POST')posts.push(req.postDataBuffer())});
  try{
    const [url]=await ready;
    const accepted=once(lines,'line');
    const origin=new URL(url).origin;
    const path=origin+'/authorize';
    const send=(body,from=origin)=>fetch(path,{method:'POST',headers:{'Content-Type':'application/octet-stream','Origin':from},body});
    const submit=async(old,next,confirm=next)=>{
      if(old)await page.fill('#old',old);
      if(next){await page.fill('#next',next);await page.fill('#repeat',confirm);}
      await page.click('button[type=submit]');
    };
    const expect=async text=>page.locator('#status').filter({hasText:text}).waitFor();
    if(mode==='VERIFY'){
      assert.equal((await send(Buffer.alloc(256),'http://invalid.example')).status,403);
      assert.equal(await (await send(Buffer.alloc(256))).text(),'invalid');
      await page.goto(url.split('#')[0]);
      await expect('链接无效');
      await page.goto("about:blank");
      await page.goto(url.replace(/#(.)/, (_,c)=>c==='0'?'#1':'#0'));
      await submit('123456'); await expect('请求已失效');
      assert.equal(posts.length,1);
      await page.goto("about:blank");
    }
    await page.goto(url); await page.locator('form').waitFor();
    assert.equal(page.url(),origin+'/');
    assert.equal(await page.locator('input:visible:not([type=password]):not([type=checkbox])').count(),0);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    await page.screenshot({path:'build/'+engine+'-'+mode+'.png'});
    if(mode!=='VERIFY'){
      await submit(mode==='CHANGE'?'123456':null,'654321','654320');
      await expect('不一致');
    }
    if(mode!=='CREATE'){
      await submit('111111',mode==='VERIFY'?null:'654321'); await expect('密码不正确');calls++;
      await submit('888888',mode==='VERIFY'?null:'654321'); await expect('60 秒');calls++;
    }
    await submit(mode==='CREATE'?null:'123456',mode==='VERIFY'?null:'654321');
    await expect(mode==='VERIFY'?'已授权':'密码已保存');calls++;
    assert.equal(await page.evaluate(()=>localStorage.length),0);
    assert.deepEqual(await accepted,['accepted:'+calls]);
    assert.ok(posts.every(b=>b.length===256 && !b.includes('123456') && !b.includes('654321')));
    await assert.rejects(send(posts.at(-1)));
    console.log(engine,mode,'passed');
  }finally{child.kill();await page.close();}
}
(async()=>{
  for(const engine of process.argv.slice(2).length?process.argv.slice(2):['chromium','webkit']){
    const browser=await pw[engine].launch({headless:true,executablePath:engine==='chromium'?process.env.CHROME_PATH:undefined});
    try{await control(browser,engine);for(const mode of ['VERIFY','CREATE','CHANGE'])await run(browser,mode,engine);await pair(browser,engine);await fallback(browser,engine);await watch(browser,engine);}
    finally{await browser.close();}
  }
})().catch(err=>{console.error(err);process.exitCode=1;});

async function pair(browser,engine){
  const modes=['VERIFY','VERIFY','VERIFY','REVOKE','VERIFY','CHANGE','VERIFY'];
  const child=spawn('java',['-cp','build/tests','cn.home.tvguard.PhoneHarness',...modes],{stdio:['ignore','pipe','inherit']});
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  const read=async()=>{const item=await lines.next(); assert.ok(!item.done);return item.value};
  const phone=await browser.newContext({viewport:{width:375,height:740},isMobile:true,hasTouch:true});
  const other=await browser.newContext();
  phone.setDefaultTimeout(4500);other.setDefaultTimeout(4500);
  let page,origin,first;
  let outgoing=[];
  async function scan(){
    const url=await read();
    if(!origin)origin=new URL(url).origin;
    assert.equal(new URL(url).origin,origin);
    if(page)await page.close();
    page=await phone.newPage();
    page.on('request',r=>{if(r.method()==='POST')outgoing.push(r.postDataBuffer())});
    await page.goto(url);await page.locator('form').waitFor();
    return url;
  }
  const see=async text=>page.locator('#status').filter({hasText:text}).waitFor();
  const submit=async(pin)=>{if(pin)await page.fill('#old',pin);await page.click('[type=submit]')};
  const done=async(n=1)=>assert.equal(await read(),'accepted:'+n);
  const storage=()=>page.evaluate(()=>localStorage.getItem('tvlock.browser.v1'));
  try{
    await scan();assert.equal(await page.isChecked('#bind'),false);
    await page.check('#bind');await submit('111111');await see('不正确');assert.equal(await storage(),null);
    await submit('123456');await see('已授权并绑定');await done(2);
    first=await storage();assert.ok(first && !first.includes('123456:'));
    const url=await scan();
    assert.ok(await page.isVisible('#trusted'));assert.ok(!await page.isVisible('#old'));
    const stranger=await other.newPage();await stranger.goto(url);
    assert.ok(await stranger.isVisible('#old'));assert.ok(!await stranger.isVisible('#trusted'));
    const blocked=await other.newPage();
    await blocked.addInitScript(()=>Object.defineProperty(window,'localStorage',{get(){throw Error('blocked')}}));
    await blocked.goto(url);
    assert.ok(await blocked.isVisible('#old'));assert.ok(!await blocked.isVisible('#bind'));
    assert.equal(outgoing.length,2);
    const replay=await fetch(origin+'/authorize',{method:'POST',headers:{Origin:origin,'Content-Type':'application/octet-stream'},body:outgoing.at(-1)});
    assert.equal(await replay.text(),'expired');
    await page.screenshot({path:'build/'+engine+'-BOUND.png'});
    await submit();await see('已授权');await done();
    await scan();await page.click('#manual');await submit('123456');await see('已授权');await done();
    await scan();assert.ok(await page.isVisible('#old'));assert.ok(!await page.isVisible('#trusted'));
    await submit('123456');await see('已解除');await done();
    await page.evaluate(value=>localStorage.setItem('tvlock.browser.v1',value),first);
    await scan();assert.ok(await page.isVisible('#old'));
    await page.check('#bind');await submit('123456');await see('已授权并绑定');await done();
    await scan();assert.ok(await page.isVisible('#old'));
    await page.fill('#next','654321');await page.fill('#repeat','654321');await submit('123456');
    await see('密码已保存');await done();
    const last=await scan();assert.ok(await page.isVisible('#old'));
    // Simulate a revoked credential presented with the current group.
    await page.evaluate(value=>localStorage.setItem('tvlock.browser.v1',
      document.querySelector('main').dataset.group+':'+value.split(':')[1]),first);
    await page.goto('about:blank');await page.goto(last);await submit();await see('绑定已失效');
    await submit('123456');await see('已授权');await done(2);
    assert.ok(outgoing.every(body=>body.length===256 && !body.includes(first.split(':')[1])));
    console.log(engine,'opt-in, new tab, second browser, replay, one-tap, PIN fallback, revoke, change and stale key passed');
  }finally{child.kill();await phone.close();await other.close();}
}

async function fallback(browser,engine){
  const occupied=require('node:net').createServer(s=>s.end());
  occupied.listen(38741,'127.0.0.1');
  await once(occupied,'listening');
  const child=spawn('java',['-cp','build/tests','cn.home.tvguard.PhoneHarness','VERIFY'],{stdio:['ignore','pipe','inherit']});
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  const page=await browser.newPage();
  page.setDefaultTimeout(4500);
  try{
    const url=(await lines.next()).value;
    assert.notEqual(new URL(url).port,'38741');
    await page.goto(url);
    assert.ok(!await page.isVisible('#bind'));
    await page.fill('#old','123456');await page.click('[type=submit]');
    await page.locator('#status').filter({hasText:'已授权'}).waitFor();
    assert.equal((await lines.next()).value,'accepted:1');
    console.log(engine,'blocked storage and occupied port fallback passed');
  }finally{occupied.close();child.kill();await page.close();}
}

async function watch(browser,engine){
  const child=spawn('java',['-cp','build/tests','cn.home.tvguard.PhoneHarness','MANAGE','MANAGE','TIMEUP','TIMEUP','MANAGE','MANAGE','WAKE','WAKE'],{stdio:['ignore','pipe','inherit']});
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  const read=async()=>{const row=await lines.next();assert.ok(!row.done);return row.value};
  const context=await browser.newContext({viewport:{width:375,height:740},isMobile:true,hasTouch:true});
  context.setDefaultTimeout(4000);
  let page,posts=0;
  async function scan(last){
    if(page)await page.close();
    page=await context.newPage();
    page.on('request',r=>{if(r.method()==='POST')posts++});
    await page.goto(await read());await page.locator('#minutes').waitFor();
    assert.equal(await page.inputValue('#minutes'),last);
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  }
  async function done(value){
    await page.locator('#status.ok').waitFor();
    assert.equal(await read(),'accepted:1:'+value);
  }
  const submit=()=>page.click('[type=submit]');
  try{
    await scan('30');
    assert.ok(!await page.isVisible('#stop'));
    for(const value of ['0','-1','361','1.2','']){
      await page.fill('#minutes',value);await submit();
      assert.match(await page.innerText('#status'),/整数分钟/);
    }
    assert.equal(posts,0);
    await page.fill('#old','123456');await page.check('#bind');
    await page.fill('#minutes','17');await submit();await done('17');
    await scan('17');
    assert.ok(!await page.isVisible('#old'));
    await page.screenshot({path:'build/'+engine+'-MANAGE.png'});
    await page.click('#settings');await done('settings');
    await scan('17');assert.ok(!await page.isVisible('#settings'));
    await page.screenshot({path:'build/'+engine+'-TIMEUP.png'});
    for(const min of ['15','30','45','60']){
      await page.click('#sizes button[value="'+min+'"]');
      assert.equal(await page.inputValue('#minutes'),min);
    }
    await submit();await done('60');
    await scan('60');
    await page.click('#stop');assert.equal(posts,3);
    await page.click('#stop');await done('stop');
    await scan('60');assert.ok(!await page.isVisible('#stop'));
    await page.fill('#minutes','1');await submit();await done('1');
    await scan('1');await page.click('#stop');await page.click('#stop');await done('stop');
    await scan('1');
    assert.equal(await page.innerText('h1'),'开机需家长授权');
    assert.ok(!await page.isVisible('#settings') && await page.isVisible('#trusted'));
    await page.click('#sizes button[value="30"]');await submit();await done('30');
    await scan('30');await page.click('#stop');
    assert.match(await page.innerText('#stop'),/确认授权本次不限时/);
    await page.click('#stop');await done('stop');
    await page.locator('#status').filter({hasText:'下次开机'}).waitFor();
    console.log(engine,'custom, validation, last choice, bound renewal, settings and end timer passed');
  }finally{child.kill();await context.close();}
}

async function control(browser,engine){
  const child=spawn('java',['-cp','build/tests','cn.home.tvguard.ControlHarness'],{stdio:['pipe','pipe','inherit']});
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  const read=async()=>{const row=await lines.next();assert.ok(!row.done);return row.value};
  const context=await browser.newContext({viewport:{width:375,height:770},isMobile:true,hasTouch:true});
  context.setDefaultTimeout(4500);
  const page=await context.newPage();
  const unbound=await browser.newPage();
  const posts=[];
  page.on('pageerror',error=>console.error(error.message));
  page.on('request',r=>{if(r.method()==='POST' && r.url().endsWith('/control'))posts.push(r.postDataBuffer())});
  const view=async(id,text)=>page.locator(id).filter({hasText:text}).waitFor();
  try{
    const url=await read(),origin=new URL(url).origin;
    assert.match(url,/^http:\/\/localhost:38741\/[0-9]{8}$/);
    await page.goto(url);await page.fill('#old','123456');await page.check('#bind');
    await page.click('#settings');await view('#status','已绑定这部手机');
    const revoke=await read();
    assert.equal((await fetch(url,{redirect:'manual'})).status,403);
    await unbound.goto(origin.replace('localhost','127.0.0.1')+'/control');
    assert.equal(await unbound.locator('#fixedLink').getAttribute('href'),origin+'/control');
    await page.goto(origin.replace('localhost','127.0.0.1')+'/control');
    await view('#state','未绑定');
    await page.click('#fixedLink');await view('#clock','不限时');
    await unbound.goto(origin);
    await unbound.locator('#state').filter({hasText:'未绑定'}).waitFor({timeout:4000});
    assert.ok(!await unbound.isVisible('#controls'));
    await page.goto(origin+'/control');await view('#clock','不限时');
    await view('#wake','已关闭');await page.click('#wake');await page.click('#no');await view('#wake','已关闭');
    await page.click('#wake');await page.click('#yes');await view('#wake','已开启');
    await page.reload();await view('#wake','已开启');await view('#clock','不限时');
    await page.click('#apply');await view('#state','剩余观看时间');
    assert.match(await page.innerText('#clock'),/^00:(30:00|29:5\d)$/);
    await page.click('#buttons button[value="15"]');await page.click('#apply');await view('#note','已增加 15');
    assert.match(await page.innerText('#clock'),/^00:(45:00|44:5\d)$/);
    const replay=await fetch(origin+'/control',{method:'POST',headers:{Origin:origin,'Content-Type':'application/octet-stream'},body:posts.at(-1)});
    assert.equal(replay.status,403);
    assert.ok(posts.every(body=>!body.includes('add:')&&!body.includes('status')));
    assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    await page.screenshot({path:'build/'+engine+'-CONTROL.png'});
    await page.click('#lock');await page.click('#no');await view('#state','剩余观看');
    await page.click('#lock');await page.click('#yes');await view('#clock','已锁屏');
    await page.reload();await view('#clock','已锁屏');
    await page.screenshot({path:'build/'+engine+'-LOCKED.png'});
    await page.fill('#amount','17');await page.click('#apply');await view('#state','剩余观看');
    await page.click('#stop');await page.click('#yes');await view('#clock','不限时');
    await view('#wake','已开启');await view('#hint','重新授权');
    await page.click('#wake');await page.click('#yes');await view('#wake','已关闭');
    await unbound.goto(revoke);await unbound.fill('#old','123456');await unbound.click('[type=submit]');
    assert.equal(await read(),'revoked');
    await page.click('#refresh');await view('#state','未绑定');
    assert.ok(!await page.isVisible('#controls'));
    console.log(engine,'paired dashboard, add, replay, lock, resume, stop, revoke passed');
  }finally{child.kill();await context.close();await unbound.close();}
}
