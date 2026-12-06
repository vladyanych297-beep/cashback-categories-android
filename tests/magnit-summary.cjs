const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync('res/raw/magnit_summary.js', 'utf8');
function read(labels, index, today='2026-11-02') {
  const cards = labels.map(innerText => ({innerText}));
  return JSON.parse(vm.runInNewContext(source.replace('__INDEX__', index).replace('__TODAY__', today),
    {Date, document: {querySelectorAll: () => cards}}));
}
let row = read(['Покупка\n24 октября в 09:01\n+13,5\n359,99 ₽'], 0);
assert.equal(row.date, '2026-10-24'); assert.equal(row.paid, 359.99);
assert.equal(row.detailUnavailable, true); assert.equal(row.items.length, 0);
const duplicate = ['Покупка\n24 октября в 09:01\n359,99 ₽', 'Покупка\n24 октября в 09:01\n359,99 ₽'];
assert.notEqual(read(duplicate,0).url, read(duplicate,1).url);
assert.equal(read(duplicate,0).cacheable,false);assert.equal(row.cacheable,true);
assert.equal(read(['Покупка\n31 декабря в 23:59\n100 ₽'],0,'2027-01-02').date,'2026-12-31');
assert.equal(read(['Покупка\nСегодня в 09:00\n100 ₽'],0).date,'2026-11-02');
assert.equal(read(['Покупка\nВчера в 09:00\n100 ₽'],0).date,'2026-11-01');
assert.deepEqual(read(['Покупка\nБез даты\n100 ₽'],0),{});
console.log('PASS: Magnit summary amounts, dates, year rollover and distinct identities without invented products.');
