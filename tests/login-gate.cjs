const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync('res/raw/login_gate.js','utf8');
function node(value='',attrs={},shown=true){return {innerText:value,textContent:value,...attrs,getAttribute:n=>attrs[n]||null,getBoundingClientRect:()=>({width:shown?200:0,height:shown?40:0})};}
function read(body,controls=[],fields=[],path='/profile/transactions',ready='complete'){
 return JSON.parse(vm.runInNewContext(source,{document:{body:node(body),readyState:ready,querySelectorAll:s=>s==='input'?fields:controls},location:{pathname:path},getComputedStyle:()=>({display:'block',visibility:'visible'})}));
}
for(const path of ['/profile/transactions','/personal-settings/my-purchases/','/lk/history','/my-account/history/']){
 let r=read('Войти в личный кабинет. Номер телефона',[node('Войти')],[node('',{type:'tel'})],path);
 assert.equal(r.loginRequired,true);assert.equal(r.formVisible,true);
}
assert.equal(read('Вход и регистрация Нужен только номер телефона',[],[node('',{type:'text',inputMode:'tel'})]).formVisible,true,'Magnit inputmode tel form');
assert.equal(read('Введите код подтверждения',[],[node('',{autocomplete:'one-time-code'})]).loginRequired,true,'preserve an existing OTP form');
assert.equal(read('История операций Покупка',[node('Войти')]).loginRequired,false,'history takes priority over a site header login button');
assert.equal(read('Мои покупки Пока нет покупок',[]).loginRequired,false,'empty authenticated history is not a login page');
assert.equal(read('История покупок Войдите в личный кабинет',[node('Войти')]).loginRequired,true,'expired session on a protected route');
assert.equal(read('Главная',[node('Войти в личный кабинет')]).loginRequired,true,'signed-out landing page');
assert.equal(read('Главная',[node('Войти','',false)]).loginRequired,false,'hidden login control is ignored');
assert.equal(read('Авторизация',[],[],'/auth/login').loginRequired,true);
assert.equal(read('История покупок',[node('Выйти')],[],'/profile').loginRequired,false);
assert.equal(read('Введите номер телефона для доставки',[],[node('',{type:'tel'})]).loginRequired,false,'non-auth phone field');
assert.equal(read('Войти',[node('Войти')],[],'/login','loading').loginRequired,false,'wait for loading to finish');
assert.equal(read('История операций',[],[],'/profile/transactions').loginRequired,false);
console.log('PASS: all four signed-out stores, OTP preservation, expired sessions, protected/empty history, hidden controls and loading.');
