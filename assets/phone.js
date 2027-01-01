(function () {
  'use strict';
  const $ = id => document.getElementById(id);
  const {mode,n,e,group,bind,minutes,left,enabled} = document.querySelector('main').dataset;
  const form = document.querySelector('form'), button = document.querySelector('button[type=submit]');
  const notice = $('status'), intro = $('intro');
  const link = /^#([0-9a-f]{40})\.([0-9a-f]{24})$/.exec(location.hash);
  history.replaceState(null,'','/');
  window.addEventListener('hashchange', () => { if (location.hash) location.reload(); });
  function finish(message,ok) {
    form.reset();
    form.hidden = true;
    intro.hidden = true;
    notice.className = ok ? 'ok' : '';
    notice.textContent = message;
  }
  window.addEventListener('pagehide', () => finish('请重新扫描电视上的二维码。'));
  if (!window.forge || !window.crypto || !window.crypto.getRandomValues) {
    finish('加载失败，请使用 Safari 或 Chrome 重新扫码。'); return;
  }
  if (!link || forge.md.sha256.create().update(n).digest().toHex().slice(0,24) !== link[2]) {
    finish('链接无效，请重新扫描电视上的二维码。'); return;
  }
  const pub = forge.pki.setRsaPublicKey(new forge.jsbn.BigInteger(n,16), new forge.jsbn.BigInteger(e,16));
  const waking=mode==='WAKE', wake=document.querySelector('main').dataset.wake==='yes';
  const expired = mode === 'TIMEUP', timer = expired || waking || mode === 'MANAGE';
  const verify = timer || mode === 'VERIFY', create = mode === 'CREATE', revoke = mode === 'REVOKE';
  const setPin = create || mode === 'CHANGE';
  const storageKey = 'tvlock.browser.v1';
  let canBind = verify && bind === 'yes', key = '';
  if (canBind) {
    try {
      const stored = (localStorage.getItem(storageKey) || '').split(':');
      if (stored[0] === group && /^[0-9a-f]{64}$/.test(stored[1])) key = stored[1];
      localStorage.setItem('tvlock.probe','1');
      localStorage.removeItem('tvlock.probe');
    } catch (_) { canBind = false; key = ''; }
  }
  const validDuration = text => /^[1-9][0-9]{0,2}$/.test(text) && Number(text)<=360;
  function resetStop() {
    $('stop').textContent = wake?'本次不限时，直到待机或关机':'结束限时，恢复正常观看';
    $('stop').classList.remove('confirm');
  }
  function paintDuration() {
    resetStop();
    const value=$('minutes').value;
    for(const item of document.querySelectorAll('#sizes button'))
      item.setAttribute('aria-pressed', String(item.value===value));
    const start=waking?'授权观看':expired?'再给':enabled==='yes'?'重新计时':'授权观看';
    button.textContent = validDuration(value) ? start+' '+value+' 分钟' : '请选择观看时长';
  }
  if(timer) {
    document.body.classList.add('timer');
    $('duration').hidden=false;
    $('minutes').value=minutes;
    $('minutes').oninput=paintDuration;
    $('minutes').onfocus=()=>$('minutes').select();
    for(const item of document.querySelectorAll('#sizes button')) item.onclick=()=>{
      $('minutes').value=item.value; paintDuration();
    };
    $('settings').hidden=expired || waking;
    $('settings').onclick=()=>authorize('settings');
    $('stop').hidden=enabled!=='yes';
    $('stop').onclick=()=>{
      if($('stop').classList.contains('confirm')) { authorize('stop'); return; }
      $('stop').classList.add('confirm');
      $('stop').textContent=wake?'确认授权本次不限时':'确认结束，之后不再限时';
    };
  }
  function display() {
    $('original').hidden = create || !!key;
    $('change').hidden = !setPin;
    $('remember').hidden = !canBind || !!key;
    $('trusted').hidden = $('manual').hidden = !key;
    button.textContent = setPin ? '保存新密码' : revoke ? '确认解除全部绑定' : '授权本次访问';
    intro.textContent = verify ? '仅授权当前功能，退出后会重新加锁。' :
      create ? '首次使用，请设置仅家长知道的密码。' :
      revoke ? '输入家长密码后，所有手机都将失去免密授权。' :
      '修改密码后，所有手机都需要重新绑定。';
    if(timer) {
      paintDuration();
      intro.textContent=waking?'请家长授权后再观看。'+(wake?'下次开机或唤醒需重新授权。':''):
        expired?'电视已锁屏。选择新的观看时长，或授权不限时观看。':
        enabled==='yes'?'扫码时还剩约 '+left+' 分钟。重新计时会替换剩余时间。':
        '当前不限时。确认授权后开始计时，到点暂停并锁屏。';
    }
    if(verify && !canBind) notice.textContent = '当前页面暂不支持绑定，请用家长密码授权。';
    form.hidden = false;
  }
  $('manual').onclick = () => {
    if (button.disabled) return;
    key = ''; canBind = false; display(); notice.textContent = '';
  };
  display();
  form.addEventListener('submit',event=>{
    event.preventDefault();
    const value=$('minutes').value;
    if(timer && !validDuration(value)) {
      notice.textContent='请填写 1 到 360 之间的整数分钟。'; return;
    }
    authorize(timer?value:'');
  });
  async function authorize(choice) {
    if (button.disabled || form.hidden) return;
    const old = create || key ? '' : $('old').value, next = setPin ? $('next').value : '';
    const valid = v => /^[0-9]{6}$/.test(v);
    if ((!create && !key && !valid(old)) || (setPin && !valid(next))) {
      notice.textContent = '请输入 6 位数字。'; return;
    }
    if (setPin && next !== $('repeat').value) {
      notice.textContent = '两次输入的新密码不一致。'; return;
    }
    resetStop();
    const controls=form.querySelectorAll('button,input');
    for(const el of controls) el.disabled=true;
    notice.textContent = '正在等待电视确认…';
    try {
      const random = () => String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32)));
      const binding = canBind && !key && $('bind').checked ? forge.util.bytesToHex(random()) : '';
      let proof = '';
      if(key) {
        const mac = forge.hmac.create();
        mac.start('sha256',key);
        mac.update('TVLock/v2/'+mode+'/'+link[1]+'/'+choice);
        proof = mac.digest().toHex();
      }
      const encrypted = pub.encrypt([link[1],mode,old,next,binding,proof,choice].join(':'),'RSA-OAEP',{
        md:forge.md.sha256.create(), mgf1:{md:forge.md.sha1.create()},seed:random()
      });
      $('old').value = $('next').value = $('repeat').value = '';
      const res = await fetch('/authorize',{method:'POST',headers:{'Content-Type':'application/octet-stream'},
        credentials:'omit',cache:'no-store',body:Uint8Array.from(encrypted,c => c.charCodeAt(0))});
      const result = await res.text();
      if (result === 'ok') {
        if(key || binding) $('dashboard').hidden=false;
        const success=choice==='stop'?(wake?'本次不限时，下次开机或唤醒需重新授权。':'限时已结束，电视已恢复正常观看。'):
          validDuration(choice)?'已授权观看 '+choice+' 分钟，计时已开始。':
          verify?'已授权，请回到电视继续操作。':revoke?'已解除全部手机绑定。':'密码已保存，请回到电视。';
        if (binding) {
          try {
            localStorage.setItem(storageKey,group+':'+binding);
            if(localStorage.getItem(storageKey)!==group+':'+binding) throw Error();
          } catch (_) { finish('已授权，但浏览器无法保存绑定。请用普通浏览模式重试。'); return; }
          finish(timer?success+'已绑定这部手机。':'已授权并绑定。下次用同一浏览器扫码即可一键授权。',true);
        } else {
          if(!verify) { try { localStorage.removeItem(storageKey); } catch (_) {} }
          finish(success,true);
        }
      } else if (result === 'unbound') {
        key = ''; display(); notice.textContent = '绑定已失效，请用家长密码重新授权。';
      } else if (result === 'full') {
        $('bind').checked = false;
        notice.textContent = '已绑定 8 个浏览器。请先用密码授权，再到电视家长锁解除全部绑定。';
      } else if (result === 'wrong') notice.textContent = '密码不正确，请重新输入。';
      else if (/^wait:[0-9]+$/.test(result)) notice.textContent = '连续输错，请在 ' + result.slice(5) + ' 秒后重试。';
      else if (result === 'busy') notice.textContent = '电视正在验证，请稍后重试。';
      else if (result === 'expired') finish('本次请求已失效，请重新扫码。');
      else finish('电视未能完成验证，请重新扫码。');
    } catch (_) {
      finish('连接中断或二维码已过期，请查看电视并重新扫码。');
    } finally { for(const el of controls) el.disabled=false; }
  }
})();
