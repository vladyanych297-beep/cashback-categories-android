const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const code = fs.readFileSync('res/raw/lenta_categories.js', 'utf8');
function read(text, checked = [false, true, false, false, false, false]) {
  const cards = checked.map((selected, i) => ({innerText: `${5 + i}% Категория ${i}`, className: '',
    querySelector: () => ({checked: selected}), getAttribute: () => null}));
  return JSON.parse(vm.runInNewContext(code, {document: {body: {innerText: text}, querySelectorAll: () => cards}}));
}
let result = read('Выберите 5 категорий кешбэка на ноябрь 2026');
assert.equal(result.readOnly, false);
assert.equal(result.month, 'Выберите 5 категорий кешбэка на ноябрь 2026');
assert.equal(result.items[1].selected, true);
result = read('Любимые категории\nВыберите 5 категорий\nкешбэка на\u00a0декабрь\nНа 1 уровне вы получите баллы');
assert.equal(result.readOnly, false);
assert.equal(result.month, 'Выберите 5 категорий кешбэка на декабрь');
result = read('Выберите 5 категорий\nкешбэка на неизвестный месяц');
assert.equal(result.month, '');
assert.equal(result.readOnly, true);
result = read('Категории кешбэка в ноябре 2026\nВы уже выбрали категории', [false, false, false, false, false]);
assert.equal(result.readOnly, true);
assert.ok(result.items.every(item => item.selected));
assert.equal(result.month, 'Категории кешбэка в ноябре 2026');
result = read('Выберите 5 категорий кешбэка на ноябрь 2026\nВыбор закрыт');
assert.equal(result.readOnly, true);
result = read('Добро пожаловать!');
assert.equal(result.month, '');
assert.equal(result.readOnly, true);
console.log('PASS: Lenta editable and locked categories, selected state and unknown periods fail closed.');
