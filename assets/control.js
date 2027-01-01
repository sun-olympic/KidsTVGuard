(function(){
  'use strict';
  const $=id=>document.getElementById(id);
  const bytes=s=>Uint8Array.from(s,c=>c.charCodeAt(0));
  const binary=b=>String.fromCharCode(...new Uint8Array(b));
  const storageKey='tvlock.browser.v1';
  const stable=document.querySelector('main').dataset.stable;
  if(stable){
    $('fixedLink').href=stable;
    $('fixedLink').hidden=false;
    $('fixedLink').textContent='打开固定网址 · '+new URL(stable).hostname;
    $('bookmark').textContent='当前通过 IP 访问。固定网址需单独验证一次，之后换 IP 可继续使用。';
  }else if(location.hostname.endsWith('.local')){
    $('bookmark').textContent='请收藏固定网址 '+location.origin+'/control，电视更换 IP 后请继续使用本浏览器。';
  }
  let state='', revision='', end=0, synced=0, busy=false, confirm='', invalid=false, wake=false;
  const valid=v=>/^[1-9][0-9]{0,2}$/.test(v) && +v<=360;
  function note(message,error=false){
    $('note').textContent=message;
    $('note').className=error?'error':'';
  }
  function unavailable(unbound,message){
    state=revision=confirm='';
    $('controls').hidden=$('ask').hidden=true;
    $('state').textContent=unbound?'此浏览器未绑定':'暂时无法同步';
    $('clock').textContent='—';
    $('hint').textContent=unbound?'请用之前绑定的浏览器打开':'请确认电视开机且网络可用';
    note(message,true);
  }
  function paint(){
    const v=$('amount').value;
    for(const b of $('buttons').children)b.setAttribute('aria-pressed',String(b.value===v));
    const verb=state==='active'?'增加':state==='locked'?'解锁并授权':'开始限时';
    $('apply').textContent=valid(v)?verb+' '+v+' 分钟':'请输入 1 至 360 分钟';
    $('apply').disabled=!valid(v);
  }
  function timer(){
    if(!state || document.hidden)return;
    if(performance.now()-synced>14000){
      unavailable(false,'连接中断，正在尝试重新同步。');return;
    }
    if(state!=='active')return;
    const sec=Math.max(0,Math.ceil((end-performance.now())/1000));
    const two=n=>String(n).padStart(2,'0');
    $('clock').textContent=[Math.floor(sec/3600),Math.floor(sec/60)%60,sec%60].map(two).join(':');
    if(!sec && !busy)sync();
  }
  function render(data,action){
    const [result,version,next,ms,last,policy,pending]=data.split(':');
    if(!['off','active','locked'].includes(next) || !/^\d+$/.test(version) || !/^\d+$/.test(ms))throw Error();
    const changed=state!==next, newer=revision!==version;
    if(newer)confirm='';
    state=next;revision=version;synced=performance.now();end=synced+Number(ms);
    const active=state==='active', locked=state==='locked';
    wake=policy==='1';
    $('policy').hidden=policy===undefined;
    $('wake').setAttribute('aria-checked',String(wake));
    $('wake').textContent=wake?'已开启':'已关闭';
    $('policyHint').textContent=wake?'待机或关机时结束本次授权。':'开启后，下次开机或唤醒时锁屏。';
    $('stop').textContent=wake?'本次不限时，直到待机或关机':'结束限时，恢复正常观看';
    $('state').textContent=pending==='1'?'开机需家长授权':active?'剩余观看时间':locked?'本次观看已暂停':'电视正在正常使用';
    $('clock').textContent=active?'':locked?'已锁屏':'不限时';
    $('hint').textContent=active?'已与电视同步 · 加时保留原有时间':locked?'选择时长或授权不限时观看':wake?'下次开机或唤醒需重新授权':'开始限时后，到点自动锁屏';
    $('title').textContent=active?'增加观看时间':locked?'重新授权观看':'设置观看时长';
    if(changed){
      $('buttons').textContent='';
      for(const n of active?[5,10,15,30]:[15,30,45,60]){
        const b=document.createElement('button');b.value=String(n);b.textContent=(active?'+ ':'')+n;
        b.onclick=()=>{$('amount').value=b.value;paint();};
        $('buttons').appendChild(b);
      }
      $('amount').value=active?'10':last;
    }
    $('controls').hidden=!!confirm;$('ask').hidden=!confirm;
    $('lock').hidden=locked;
    $('stop').hidden=state==='off';
    if(result==='stale')note('电视状态已更改，请核对后再操作。',true);
    else if(result==='limit')note('加时后剩余时间不能超过 360 分钟。',true);
    else if(result!=='ok')note('操作未完成，请重试。',true);
    else if(action.startsWith('wake:'))note(wake?'已开启，下次开机或唤醒时生效。':'已关闭开机授权，当前观看状态不变。');
    else if(action!=='status')note(action==='lock'?'电视已锁屏':action==='stop'?(wake?'已授权本次不限时':'限时已结束'):active && action.startsWith('add:')?'已增加 '+action.split(':')[1]+' 分钟':'已开始计时');
    else if(newer)note('');
    paint();timer();
  }
  async function request(action,signal){
    let stored;
    try{stored=localStorage.getItem(storageKey);}catch(_){}
    if(!stored || !/^[a-f0-9-]+:[a-f0-9]{64}$/.test(stored))throw Error('binding');
    const key=forge.util.hexToBytes(stored.split(':')[1]);
    const opts={credentials:'omit',cache:'no-store',signal};
    const nonce=await fetch('/challenge',opts);
    if(!nonce.ok)throw Error('network');
    const id=await nonce.text();
    if(!/^[a-f0-9]{32}$/.test(id))throw Error('network');
    const iv=binary(crypto.getRandomValues(new Uint8Array(12)));
    const c=forge.cipher.createCipher('AES-GCM',key);
    c.start({iv,additionalData:'TVLock/request/'+id,tagLength:128});
    c.update(forge.util.createBuffer(action==='status'?'status':revision+':'+action));
    if(!c.finish())throw Error();
    const res=await fetch('/control',{...opts,method:'POST',headers:{'Content-Type':'application/octet-stream'},
      body:bytes(id+iv+c.output.getBytes()+c.mode.tag.getBytes())});
    if(res.status===403)throw Error('binding');
    if(!res.ok)throw Error();
    const body=binary(await res.arrayBuffer());
    const d=forge.cipher.createDecipher('AES-GCM',key);
    d.start({iv:body.slice(0,12),additionalData:'TVLock/response/'+id+'/'+forge.util.bytesToHex(iv),
      tagLength:128,tag:forge.util.createBuffer(body.slice(-16))});
    d.update(forge.util.createBuffer(body.slice(12,-16)));
    if(!d.finish())throw Error();
    return d.output.getBytes();
  }
  async function sync(action='status'){
    if(document.hidden || (action!=='status' && !state))return;
    if(busy){
      if(action!=='status')note('正在同步，请稍后重新确认。',true);
      return;
    }
    busy=true;
    const controller=new AbortController(), timeout=setTimeout(()=>controller.abort(),6500);
    const changing=action!=='status';
    if(changing){
      confirm='';
      $('controls').hidden=$('ask').hidden=true;
      note('正在等待电视确认…');
    }
    try{
      const data=await request(action,controller.signal);
      invalid=false;
      if(!document.hidden)render(data,action);
    }catch(err){
      invalid=err.message==='binding';
      unavailable(invalid,invalid?'请用原浏览器打开收藏的固定网址。首次使用请打开电视家长锁，输入电视显示的临时网址，验证密码并勾选绑定。':
        changing?'未收到确认，请刷新核对后再操作。':'请检查网络后刷新。');
    }finally{clearTimeout(timeout);busy=false;}
  }
  function ask(action){
    if(!state)return;
    confirm=action;
    const prompts={
      lock:['现在暂停观看并锁屏？本次剩余时间将结束。','确认锁屏'],
      stop:wake?['本次不限时观看，待机或关机后需重新授权。','确认授权']:['确认关闭限时并恢复不限时观看？','确认结束'],
      'wake:1':['从下次开机或唤醒起，必须用家长手机授权才能观看。请确保电视和手机能连接家庭网络。','确认开启'],
      'wake:0':['关闭后，下次开机或唤醒不再额外要求授权。当前锁屏或计时不变。','确认关闭']
    };
    [$('question').textContent,$('yes').textContent]=prompts[action];
    $('controls').hidden=true;$('ask').hidden=false;
  }
  $('amount').oninput=paint;
  $('amount').onfocus=()=>$('amount').select();
  $('apply').onclick=()=>{
    const v=$('amount').value;
    if(valid(v))sync((state==='active'?'add:':'start:')+v);
  };
  $('lock').onclick=()=>ask('lock');
  $('wake').onclick=()=>ask(wake?'wake:0':'wake:1');
  $('stop').onclick=()=>ask('stop');
  $('yes').onclick=()=>{if(confirm)sync(confirm);};
  $('no').onclick=()=>{confirm='';$('ask').hidden=true;$('controls').hidden=!state;};
  $('refresh').onclick=()=>sync();
  document.addEventListener('visibilitychange',()=>{
    if(document.hidden){$('controls').hidden=$('ask').hidden=true;confirm='';}
    else sync();
  });
  window.addEventListener('pageshow',()=>sync());
  window.addEventListener('storage',()=>sync());
  setInterval(timer,500);
  setInterval(()=>{if(!invalid)sync();},5000);
  sync();
})();
