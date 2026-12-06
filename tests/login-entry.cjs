const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync('res/raw/login_entry.js','utf8');
function control(text,type='',attrs={}){return {innerText:text,type,...attrs,getAttribute:k=>attrs[k]||null,getBoundingClientRect:()=>({width:100,height:30}),click(){this.clicked=(this.clicked||0)+1;}};}
function run(buttons,fields=[],window={},body="",host=""){return vm.runInNewContext(source,{location:{hostname:host},document:{body:{innerText:body},readyState:'complete',querySelectorAll:s=>s==='input'?fields:buttons},getComputedStyle:()=>({display:'block',visibility:'visible'}),window});}
let login=control('Войти');assert.equal(run([login]),'clicked');assert.equal(login.clicked,1);
let profile=control('Профиль');assert.equal(run([profile]),'clicked');assert.equal(profile.clicked,1);
for(const type of ['tel','password','email','text']){login=control('Войти');assert.equal(run([login],[control('',type,{name:'phone'})]),'ready');assert.equal(login.clicked,undefined,'never submit a form');}
login=control('Войти');assert.equal(run([login],[control('','text',{inputMode:'tel'})]),'ready','Magnit phone input is text with inputmode tel');assert.equal(login.clicked,undefined);
let code=control('Получить код');assert.equal(run([code]),'waiting');assert.equal(code.clicked,undefined);
login=control('Войти');assert.equal(run([login],[control('','search')]),'clicked','search does not block login entry');
login=control('Войти');assert.equal(run([login],[control('','text',{placeholder:'Искать товары'}),control('','text')]),'clicked','catalog/address fields do not block login entry');
login=control('Войти');let state={};assert.equal(run([login],[],state),'clicked');assert.equal(run([login],[],state),'ready');assert.equal(login.clicked,1,'do not close a just-opened dialog by clicking again');
let later=control('Не сейчас');assert.equal(run([later],[],{},'Выберите магазин или адрес','magnit.ru'),'waiting');assert.equal(later.clicked,1,'dismiss optional location prompt without choosing an address');
later=control('Не сейчас');run([later],[],{},'Выберите магазин или адрес','other.example');assert.equal(later.clicked,undefined);
console.log('PASS: login/profile entry only, no credentials/code submission and no repeated toggling.');
