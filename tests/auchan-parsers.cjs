const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const raw=name=>fs.readFileSync(`res/raw/auchan_${name}.js`,'utf8');
class Clock extends Date {constructor(...args){super(...(args.length?args:[2026,10,2,12]));}}
const node=innerText=>({innerText,textContent:innerText});
function run(script,document,extra={}){
 const context={document,window:{},Date:Clock,...extra};
 vm.runInNewContext(raw('common'),context);
 return JSON.parse(vm.runInNewContext(raw(script),context));
}
function historyCard(date,price='254,90 ₽',number='1'){
 return {...node(`Покупка, Чек № ${number}\n${price}\nот ${date}, 11:23\n3 товара\nМагазин: Тестовый`),querySelector:()=>node(price)};
}
const cards=[historyCard('02.11.2026'),historyCard('05.08.2026'),historyCard('04.08.2026'),historyCard('13.02.2026')];
const historyDoc={body:node('Мои покупки'),querySelector:()=>({disabled:false}),querySelectorAll:s=>s==='h1'?[node('Мои покупки')]:cards};
let r=run('history',historyDoc);
assert.equal(r.ready,true);assert.equal(r.count,2);assert.equal(r.more,false,'stop loading at a verified old date');
assert.equal(run('history',{...historyDoc,querySelectorAll:s=>s==='h1'?[node('Мои покупки')]:[cards[0]]}).more,true);
assert.equal(run('history',{...historyDoc,querySelectorAll:s=>s==='h1'?[node('Войдите')]:cards}).ready,false);
assert.equal(run('history',{...historyDoc,querySelectorAll:s=>s==='h1'?[node('Мои покупки')]:[historyCard('31.02.2026')]}).ready,false);
assert.equal(run('history',{...historyDoc,querySelectorAll:s=>s==='h1'?[node('Мои покупки')]:[historyCard('03.11.2026')]}).count,0,'future purchases excluded');
function article(name,paid){
 return {querySelector:s=>s.includes('nameText__')?node(name):s.includes('alignRight__')?{querySelector:()=>node(paid)}:node(`${name}\n123 ₽ / шт · 1шт`),getAttribute:()=> 'synthetic'};
}
function receipt({date='2 ноября 2026, 11:23',total='254,90 ₽',rows=[article('Кофе примерный','123,45 ₽'),article('Кофе примерный','123,45 ₽'),article('','8,00 ₽')],number='1',expectedNumber='1',expectedTime='11:23',adjustments=[]}={}){
 const info=[node(`Дата и время покупки\n${date}`),node('Адрес магазина\nТестовый магазин')];
 const totalNode={...node(`Сумма\n${total}`),querySelector:()=>node('Сумма')};
 const dialog={...node(`Покупка\nчек № ${number}, касса № 01`),querySelector:s=>s==='header'?node(`Покупка\nчек № ${number}, касса № 01`):node('3 товара'),querySelectorAll:s=>s.includes('TopInfo')?info:s.includes('MainInfo__')?[totalNode,...adjustments.map(node)]:rows};
 const document={querySelectorAll:s=>s==='[role="dialog"]'?[dialog]:[],body:node('Другой чек от 12 декабря')};
 return run('receipt',document,{window:{__esiAuchanExpected:{number:expectedNumber,date:'2026-11-02',time:expectedTime,paid:254.9,itemsCount:3}}});
}
const altRow=article('','8,00 ₽'), findPart=altRow.querySelector;
altRow.querySelector=s=>s==='img[alt]'?{alt:'Сметана 15%'}:findPart(s);
assert.equal(receipt({rows:[article('Тест','123,45 ₽'),article('Тест','123,45 ₽'),altRow]}).items[2].name,'Сметана 15%');
r=receipt();assert.equal(r.ready,true);assert.equal(r.items.length,3,'identical product lines are not deduplicated');
assert.equal(r.items[0].paid,123.45,'use right-hand total, not rounded unit price');
assert.equal(r.items[2].paid,8);assert.equal(r.items[2].cashbackEligible,false,'unnamed amount retained without inventing a product');
assert.equal(r.date,'2026-11-02');assert.equal(r.roundingCents,0);
for (const hour of ['9:53','09:53','0:53','00:53']) {
 const expectedTime=hour.padStart(5,'0');
 const result=receipt({date:'2 ноября 2026, '+hour,expectedTime});
 assert.equal(result.ready,true);
 assert.ok(result.url.includes(':'+expectedTime+':'));
 const card=historyCard('02.11.2026');
 card.innerText=card.innerText.replace('11:23',hour);
 assert.equal(run('history',{...historyDoc,querySelectorAll:s=>s==='h1'?[node('Мои покупки')]:[card]}).count,1);
}
for (const hour of ['9:54','24:53','9:60','9:530'])
 assert.equal(receipt({date:'2 ноября 2026, '+hour,expectedTime:'09:53'}).ready,false);
assert.equal(receipt({number:'9'}).ready,false,'stale receipt identity rejected');
assert.equal(receipt({date:'1 ноября 2026, 11:23'}).ready,false,'modal date must match the requested purchase');
assert.equal(receipt({total:'300 ₽'}).ready,false,'payment mismatch rejected');
assert.equal(receipt({rows:[article('Кофе','123,45 ₽')]}).ready,false,'incomplete item list rejected');
assert.equal(receipt({rows:[article('Кофе','123,45 ₽'),article('Кофе','123,45 ₽'),article('','9,00 ₽')]}).ready,false,'line sum mismatch rejected');
const discountedRows=[article('Кофе','123,45 ₽'),article('Кофе','123,45 ₽'),article('','38,00 ₽')];
const redeemed=receipt({rows:discountedRows,adjustments:['Списано баллов −30,00']});
assert.equal(redeemed.ready,true);
assert.equal(redeemed.paid,254.9);
assert.equal(redeemed.items[2].paid,38);
assert.equal(redeemed.roundingCents,-3000);
assert.equal(receipt({rows:discountedRows,adjustments:['Списано баллов -6,00']}).ready,false);
assert.equal(receipt({rows:discountedRows,adjustments:['Начислено баллов +30,00']}).ready,false);

const terms='Максимальная сумма начисления по акции 300 экспресс-баллов на одну покупку по каждой категории. Экспресс-баллы активируются на следующий день после начисления и действуют в течение 7 дней с момента активации.';
let clicks=0;
const categoryCards=['Сыры','Творог','Кофе, цикорий, какао','Цитрусовые','Йогурты','Чай'].map((name,i)=>({...node(`${name}\n10%`),disabled:false,querySelector:()=>({checked:i===1,value:`categories.${i}.test`}),click:()=>clicks++}));
function categories(heading='Выберите 5 категорий на ноябрь',rules=terms,date=Clock){
 return run('categories',{body:node(`Мои категории\n${heading}\nМои категории можно поменять в декабре\n${rules}`),querySelectorAll:s=>s==='h1,h2,h3'?[node('Мои категории'),node(heading)]:categoryCards},{Date:date});
}
r=categories();assert.equal(r.ready,true);assert.equal(r.month,'ноябрь 2026','ignore the next-month instruction');
assert.equal(r.limit,5);assert.equal(r.items[1].selected,true);assert.equal(r.items[0].capPerReceipt,300);assert.equal(r.items[0].expiresDays,7);assert.equal(clicks,0,'refresh only reads');
assert.equal(categories('Выберите 5 категорий на неизвестный месяц').ready,false);
assert.equal(categories(undefined,'Правила неизвестны').ready,false,'unknown reward cap fails closed');
assert.equal(categories('Выберите 5 категорий на декабрь 2026').month,'декабрь 2026');
class December extends Date {constructor(...args){super(...(args.length?args:[2026,11,20]));}}
assert.equal(categories('Выберите 5 категорий на январь',terms,December).month,'январь 2027');
assert.equal(categories(undefined,terms.replace('300','450')).items[0].capPerReceipt,450,'cap comes from current site rules');
console.log('PASS: Auchan 90-day boundaries, pagination, receipt identity, precise line totals, unnamed goods, month and reward conditions.');
