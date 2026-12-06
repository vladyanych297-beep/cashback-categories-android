const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
for (const store of ['magnit', 'pyaterochka']) {
  const code = fs.readFileSync(`res/raw/${store}_categories.js`, 'utf8')
    .replaceAll('__NEXT_MONTH__', 'Декабрь').replaceAll('__CURRENT_MONTH__', 'Ноябрь');
  let clicks = 0;
  const next = {innerText: 'Декабрь', className: '', getClientRects: () => [1], click: () => clicks++};
  const open = {innerText: 'Выбрать', className: '', getClientRects: () => [1], click: () => clicks++};
  const context = {window: {__esiInspectOnly: true}, document: {body: {innerText: ''},
    querySelector: () => ({querySelectorAll: () => [open]}),
    querySelectorAll: selector => selector.includes('button') ? [next, open] : []}};
  vm.runInNewContext(code, context);
  assert.equal(clicks, 0, store + ' must not navigate or reopen selection when checking a save');
}
console.log('PASS: post-save inspection never clicks month tabs or opens a new picker.');
