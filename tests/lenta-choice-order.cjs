const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const names=['Категория Д','Категория В','Категория А','Категория Г','Категория Б'];
let clicks=[],saves=0;
const cards=['А','Б','В','Г','Д'].map(letter=>{
  const box={checked:letter==='Б',disabled:false};
  return {innerText:'10% Категория '+letter,className:'',querySelector:()=>box,getAttribute:()=>null,click(){box.checked=!box.checked;clicks.push(letter)}};
});
const button=text=>({innerText:text,getAttribute:()=>null,getClientRects:()=>[{}],click:()=>saves++});
const context={window:{},Set,setTimeout:callback=>callback(),document:{querySelectorAll:s=>s.startsWith('.favorites')?cards:s.includes('dialog')?[button('Подтвердить выбор')]:[button('Выбрано 5 / 5')]}};
const source=fs.readFileSync('res/raw/lenta_apply.js','utf8').replace('__NAMES__',JSON.stringify(names));
assert.equal(JSON.parse(vm.runInNewContext(source,context)).count,5);
assert.deepEqual(clicks,['Б','Д','В','А','Г','Б']);assert.equal(saves,2);
vm.runInNewContext(source,context);assert.equal(saves,2);
assert.ok(cards.every(c=>c.querySelector().checked));
console.log('PASS: Lenta categories are selected in recommendation priority order, with validation and no duplicate submission.');

const withoutSave={...context,window:{},document:{querySelectorAll:s=>s.startsWith('.favorites')?cards:[]}};
vm.runInNewContext(source,withoutSave);
assert.equal(withoutSave.window.__esiLentaApplied.state,'not-sent');
assert.equal(saves,2,'missing save control must not be treated as submission');

const mobileCards=cards.map(card=>{
  let active=false;
  return {...card,querySelector:selector=>selector==='.select.select-active'&&active?{}:null,click(){active=!active}};
});
const done={...context,window:{},document:{querySelectorAll:s=>s.startsWith('.favorites')?mobileCards:s.includes('dialog')?[]:[button('Готово')]}};
vm.runInNewContext(source,done);
assert.equal(done.window.__esiLentaApplied.state,'submitted');
assert.equal(saves,3,'the mobile page can label its enabled save button Готово');
