const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const code=fs.readFileSync('res/raw/auchan_apply.js','utf8');
function fixture(names=['A','B','C','D','E']){
 let submits=0,confirmations=0,clicks=0;const timers=[];
 const caption={innerText:'Выберите 5 категорий на ноябрь'};
 const cards=['A','B','C','D','E','F'].map((name,i)=>{const box={checked:i===5,disabled:false,click(){this.checked=!this.checked;clicks++;}};return{innerText:`${name}\n10%`,disabled:false,box,querySelector:()=>box};});
 const submit={disabled:false,click(){submits++;}};
 const current={ready:true,readOnly:false,month:'ноябрь 2026',limit:5,items:cards.map(n=>({name:n.innerText.split('\n')[0],rate:10}))};
 const dialog={innerText:'Выбранные категории\nA\n10%\nB\n10%\nC\n10%\nD\n10%\nE\n10%\nПодтвердить'};
 const confirm={innerText:'Подтвердить',disabled:false,closest:()=>dialog,click(){confirmations++;}};
 const context={window:{__esiAuchan:{norm:s=>String(s).replace(/\s+/g,' ').trim(),text:n=>n.innerText.replace(/\s+/g,' ').trim()}},document:{querySelector:s=>s.includes('Popup')?confirm:submit,querySelectorAll:s=>s==='h1,h2,h3'?[caption]:cards},setTimeout:f=>timers.push(f),Set};
 return{current,cards,caption,dialog,timers,run:()=>JSON.parse(vm.runInNewContext(code.replace('__CATEGORIES__',JSON.stringify(current)).replace('__NAMES__',JSON.stringify(names)),context)),submits:()=>submits,confirmations:()=>confirmations,clicks:()=>clicks};
}
let f=fixture();assert.equal(f.run().queued,true);assert.equal(f.submits(),0,'do not submit before rechecking checked state');
f.timers[0]();assert.equal(f.submits(),1);assert.deepEqual(f.cards.map(n=>n.box.checked),[true,true,true,true,true,false]);
f.timers[1]();assert.equal(f.confirmations(),1);
f.run();f.timers[0]();assert.equal(f.submits(),1,'repeated script never submits twice');
f=fixture();f.run();f.timers[0]();f.dialog.innerText=f.dialog.innerText.replace('E\n10%','F\n10%');f.timers[1]();assert.equal(f.confirmations(),0,'changed selection in store dialog must not be confirmed');
f=fixture(['A']);assert.ok(f.run().error);assert.equal(f.clicks(),0);
f=fixture(['A','B','C','D','missing']);assert.ok(f.run().error);assert.equal(f.clicks(),0);
f=fixture();f.current.readOnly=true;assert.ok(f.run().error);assert.equal(f.clicks(),0);
f=fixture();f.run();f.caption.innerText='Выберите 5 категорий на декабрь';f.timers[0]();assert.equal(f.submits(),0,'changed month prevents submission');
f=fixture();f.run();f.cards[0].box.checked=false;f.timers[0]();assert.equal(f.submits(),0,'incomplete selection prevents submission');
f=fixture();f.current.items[0].rate=15;assert.ok(f.run().error);assert.equal(f.clicks(),0);
console.log('PASS: Auchan approved set validation, exact checked state, stale month rejection and no duplicate submission.');
