const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const code=fs.readFileSync('res/raw/pyaterochka_receipt.js','utf8').replaceAll('__HISTORY_YEAR__','2026');
function parse(id,modalDate='11 СЕНТ, 14:36',amount='89\n99 ₽',total='89 99 ₽',inlineReceipt=null) {
 const price={innerText:amount},row={querySelector:()=>price};
 const node={innerText:'Молоко вымышленное',parentElement:{parentElement:{parentElement:row}}};
 const panel={tagName:'DIV',innerText:`Пятёрочка\n${modalDate}\nИтого\n${total}`,querySelectorAll:()=>[node]};
 node.parentElement.parentElement.parentElement.parentElement=panel;
 row.tagName='DIV';row.innerText=amount;row.parentElement=panel;
 node.tagName='H3';node.parentElement.tagName='DIV';node.parentElement.innerText='';node.parentElement.parentElement.tagName='DIV';node.parentElement.parentElement.innerText='';
 return JSON.parse(vm.runInNewContext(code,{URL,window:{__cashbackX5Receipt:inlineReceipt},location:{href:id===null?'https://x5club.ru/lk/history':`https://x5club.ru/lk/history?popup=receiptsAndPointsDetailsPopup&popup_id=${id}`},document:{body:{innerText:'23 СЕНТ, 16:49'},querySelector:()=>node}}));
}
let r=parse('260911ABC');assert.equal(r.ready,true);assert.equal(r.date,'2026-09-11');assert.equal(r.items[0].paid,89.99);assert.equal(r.paid,89.99);
assert.equal(parse('260910ABC').ready,false,'stale modal rejected');
assert.equal(parse('260911ABC','11 СЕНТ, 14:36','1 234\n56 ₽','1 234 56 ₽').items[0].paid,1234.56);
assert.equal(parse('260911ABC','11 СЕНТ, 14:36','нет суммы').ready,false);
console.log('PASS: Pya modal date excludes background history, identity checks reject stale receipts, totals and grouped kopecks.');

const clicked={text:'Покупка в Перекрёстке 11 СЕНТ, 14:36 89,99 ₽',occurrence:0};
const inline=parse(null,undefined,undefined,undefined,clicked);
assert.equal(inline.ready,true,'matching URL-less modal is parsed');
assert.ok(inline.url.startsWith('pyaterochka:inline:2026-09-11:'));
assert.equal(parse(null).ready,false,'history page alone is not a receipt');
assert.equal(parse(null,'11 СЕНТ, 14:39',undefined,undefined,clicked).ready,false,'stale inline modal is rejected');
assert.notEqual(parse(null,undefined,undefined,undefined,{...clicked,occurrence:1}).url,inline.url,'identical cards get separate keys');
console.log('PASS: inline X5 receipts match the clicked card and preserve duplicate purchases.');
