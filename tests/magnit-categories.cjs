const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const code = fs.readFileSync('res/raw/magnit_categories.js','utf8')
  .replaceAll('__NEXT_MONTH__','Ноябрь').replaceAll('__CURRENT_MONTH__','октябрь 2026');
const active = ['Чипсы\n5%', 'Молоко\n20%', 'Базовый кешбэк\n2%'].map(innerText => ({innerText,
  querySelector:()=>({innerText:innerText.split('\n')[0]})}));
active.push({innerText:'Базовый кэшбэк\n2%',querySelector:()=>({innerText:'Базовый кэшбэк'})});
const locked = JSON.parse(vm.runInNewContext(code, {window:{}, document:{
  body:{innerText:'Категории с кешбэком\nУвеличить до 13 категорий'},
  querySelector:()=>({querySelectorAll:()=>[]}),
  querySelectorAll:selector=>selector==='.favorite-section-categories-item'?active:[]
}}));
assert.equal(locked.readOnly,true);
assert.equal(locked.month,'Действующие категории Магнита — октябрь 2026');
assert.equal(locked.limit,3);
assert.equal(locked.items[1].rate,20);
assert.equal(locked.items[2].base,true);
const cards = [{innerText:'Молоко\n20%',querySelector:()=>({checked:true})},
  {innerText:'Чипсы\n5%',querySelector:()=>({checked:false})},
  {innerText:'Кешбэк с подпиской\n30%',querySelector:()=>null},
  {innerText:'Базовый кешбэк\n2%',querySelector:()=>({checked:true})}];
cards.push({innerText:'Базовый кэшбэк\n2%',querySelector:()=>({checked:false})});
const picker = JSON.parse(vm.runInNewContext(code, {window:{}, document:{
  body:{innerText:'Выберите ещё 9 категорий с кешбэком в ноябре'},
  querySelector:()=>null, querySelectorAll:selector=>selector==='.cashback-card'?cards:[]
}}));
assert.equal(picker.limit,11);
assert.equal(picker.items.length,3);
assert.equal(picker.readOnly,undefined);
assert.equal(picker.items.find(item => item.base).rate,2);
assert.equal(picker.items.find(item => item.base).allowsDiscounted,false);
console.log('PASS: Magnit base cashback is selectable, selected base consumes a slot, subscription upsells remain excluded.');
