const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const lenta=fs.readFileSync('res/raw/lenta_summary.js','utf8');
const pya=fs.readFileSync('res/raw/pyaterochka_summary.js','utf8');
function node(text,url='',visible=true){return {innerText:text,textContent:text,href:url,getBoundingClientRect:()=>({width:visible?100:0,height:visible?40:0}),querySelector:()=>null};}
function readL(cards,links,index=0){return JSON.parse(vm.runInNewContext(lenta.replace('__INDEX__',index),{document:{querySelectorAll:s=>s==='.purchases-item'?cards:links}}));}
let link=node('Покупка 12.11.2026 14:30 100 ₽','https://lenta.com/my-account-mobile/order/shop/2026-11-12/id1');
let r=readL([], [link]);assert.equal(r.actualUrl,'https://lenta.com/my-account/order/shop/2026-11-12/id1');assert.equal(r.cacheable,true);
assert.deepEqual(readL([],[node('hidden',link.href,false)]),{});
let card=node('Покупка 12.11.2026 14:30 100 ₽');assert.equal(readL([card],[]).cacheable,true);
assert.equal(readL([card,card],[]).cacheable,false,'identical cards must be reread');
assert.equal(readL([node('Покупка без времени')],[]).cacheable,false);
assert.notEqual(readL([], [link]).fingerprint,readL([], [node('Покупка 12.11.2026 14:30 200 ₽',link.href)]).fingerprint,'changed total invalidates checkpoint');
function readP(cards,period='2026-11-01'){return JSON.parse(vm.runInNewContext(pya.replace('__INDEX__',0).replace('__PERIOD__',period),{document:{querySelectorAll:()=>cards}}));}
card=node('Покупка в Пятёрочке 12 ноября 14:30 100 ₽');
assert.equal(readP([card]).cacheable,true);assert.equal(readP([card,card]).cacheable,false);
assert.notEqual(readP([card]).url,readP([card],'2026-10-01').url,'month is part of identity');
assert.equal(readP([node('Покупка в Пятёрочке')]).cacheable,false);
const java=fs.readFileSync('src/ru/local/lentacashback/AuchanActivity.java','utf8');
const method=java.slice(java.indexOf('String receiptSummaryScript'),java.indexOf('String openReceiptScript'));
const script=[...method.matchAll(/"(?:[^"\\]|\\.)*"/g)].map(m=>JSON.parse(m[0])).join('').replace('all[]','all[0]');
function auchan(rows){return JSON.parse(vm.runInNewContext(script,{window:{__esiAuchan:{activeHistory:()=>rows}}}));}
assert.equal(auchan([{url:'same',node:{}}]).cacheable,true);
assert.equal(auchan([{url:'same',node:{}},{url:'same',node:{}}]).cacheable,false,'same-number/time store receipts on different tills must be reread');
console.log('PASS: stable receipt routes, changed totals, duplicate ambiguity, month separation and incomplete source cards.');
