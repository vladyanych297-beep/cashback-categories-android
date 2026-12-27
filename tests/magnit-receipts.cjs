const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync('res/raw/magnit_receipt.js', 'utf8');
function parse(rows, total, options = {}) {
  let clock = 1000;
  const nodes = rows.map(([name, sum]) => ({querySelector: s => ({innerText: s.endsWith('__title') ? name : sum})}));
  const text = `Покупка на ${total} ₽\n15.10.2026 в 18:28\nТоваров на сумму\n${options.base || total} ₽\nИтого\n${total} ₽`;
  const panel = {innerText: text, querySelectorAll: () => nodes};
  const window = options.target ? {__esiMagnitTarget: options.target} : {};
  const context = vm.createContext({window, location: {href: 'https://magnit.ru/profile/transactions/test'},
    Date: {now: () => clock}, document: {body: {innerText: options.error || (options.banner ? options.banner+'\n' : '')+text}, querySelector: () => panel}});
  vm.runInContext(source, context); clock += 1500;
  return JSON.parse(vm.runInContext(source, context));
}
let receipt = parse([['Товар А', '359,99₽\n1 шт']], '359,99');
assert.equal(receipt.ready, true); assert.equal(receipt.items[0].paid, 359.99);
receipt = parse([['Товар Б', '389,97₽\n3 шт по 129,99₽']], '389,97');
assert.equal(receipt.ready, true); assert.equal(receipt.items[0].paid, 389.97);
receipt = parse([['Товар В', '1\u202f133,9₽\n2 шт по 566,95₽']], '1 133,9');
assert.equal(receipt.paid, 1133.9); assert.equal(receipt.items[0].paid, 1133.9);
assert.equal(parse([['Товар', '10₽\n2 шт по 5₽']], '10').ready, true);
assert.equal(parse([['Товар', 'нет цены']], '10').ready, false);
assert.equal(parse([['Товар', '10₽']], '25').ready, false);
assert.equal(parse([['Товар', '10₽']], '5', {base: '10'}).ready, true);
assert.equal(parse([['Товар', '10₽']], '10', {base: '11'}).ready, true);
assert.equal(parse([['Товар', '10₽']], '20', {base: '30'}).ready, false);
receipt = parse([['Товар', '10,01₽']], '10');
assert.equal(receipt.ready, true); assert.equal(receipt.roundingCents,-1); assert.equal(receipt.items[0].paid,10.01);
assert.equal(parse([['Товар', '10,02₽']], '10').ready,false);
assert.equal(parse([['Товар', '10₽']], '10', {target: {cents: 2000}}).ready, false);
assert.equal(parse([['Товар', '10₽']], '10', {target: {cents: 1000, time: '09:00'}}).ready, false);
assert.equal(parse([['Товар', '10₽']], '10', {target: {cents: 1000, time: '18:28'}}).ready, true);
assert.equal(parse([['Товар', '10₽']], '10', {error: 'Не удалось загрузить данные'}).unavailable, true);
assert.equal(parse([['Товар','10₽']], '10', {target:{cents:1000,time:'18:28'},banner:'Не удалось загрузить данные'}).ready,true);
assert.equal(parse([], '10', {target:{cents:1000,time:'18:28'}}).emptyDetail,true);
assert.equal(parse([['Подарок', '0₽']], '0').ready, true);
console.log('PASS: Magnit line totals, quantities, one-decimal and grouped currency, bonus payment, incomplete and stale receipts.');
