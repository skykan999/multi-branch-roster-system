const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const html = fs.readFileSync(path.join(__dirname, '../src/main/resources/static/index.html'), 'utf8');
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];
new vm.Script(script);

function roleGroup() {
  const boxes = ['外場', '內場'].map(value => ({ value, checked: false }));
  return {
    boxes,
    querySelectorAll(selector) {
      assert.ok(['input.job-role', 'input.job-role:checked'].includes(selector));
      return selector.endsWith(':checked') ? boxes.filter(box => box.checked) : boxes;
    }
  };
}

const bulk = roleGroup();
const days = [roleGroup(), roleGroup()];
const all = { checked: false, indeterminate: false };
const document = {
  querySelector(selector) { assert.equal(selector, '.bulk-roles'); return bulk; },
  querySelectorAll(selector) { assert.equal(selector, '.day'); return days; }
};
const context = vm.createContext({
  document,
  $: id => { assert.equal(id, 'bulkAllRoles'); return all; },
  updateLiveSummary: () => {},
  saveDraft: () => {}
});
vm.runInContext("let bulkJobRole='外場';", context);
for (const name of ['getDayRole', 'setDayRole', 'applyBulkRoles']) {
  const line = script.split(/\r?\n/).find(line => line.includes(`function ${name}(`));
  assert.ok(line, `Missing ${name}`);
  vm.runInContext(line, context);
}

for (const role of ['', '外場', '內場', '內外場']) {
  context.setDayRole(days[0], role);
  assert.equal(context.getDayRole(days[0]), role);
}
context.setDayRole(bulk, '內外場');
context.applyBulkRoles();
assert.ok(days.every(day => context.getDayRole(day) === '內外場'));
assert.equal(all.checked, true);
assert.equal(all.indeterminate, false);

context.setDayRole(days[0], '內場');
assert.equal(context.getDayRole(days[1]), '內外場', 'Individual edits must not change other days');
assert.equal(context.getDayRole(bulk), '內外場', 'Individual edits must preserve the bulk default');

context.setDayRole(bulk, '外場');
context.applyBulkRoles();
assert.ok(days.every(day => context.getDayRole(day) === '外場'));
assert.equal(all.checked, false);
assert.equal(all.indeterminate, true);
assert.equal(vm.runInContext('bulkJobRole', context), '外場', 'New dates inherit the bulk role');

const allBinding = script.split(/\r?\n/).find(line => line.includes("$('bulkAllRoles').onchange="));
assert.ok(allBinding, 'Missing select-all binding');
vm.runInContext(allBinding, context);
for (const checked of [true, false, true]) {
  all.onchange({ target: { checked } });
  assert.ok(days.every(day => context.getDayRole(day) === (checked ? '內外場' : '')));
  assert.equal(all.checked, checked);
  assert.equal(all.indeterminate, false);
}

assert.ok(!script.includes("day.querySelector('.job-role').value"), 'Drafts and submission must use checkbox values');
assert.ok(script.includes('role:bulkJobRole'), 'New dates must use the bulk role');
assert.ok(script.includes('role:getDayRole(day)'), 'Re-rendering must preserve individual choices');
assert.ok(script.includes('jobRole:getDayRole(day)'), 'Submission must preserve the API format');
assert.ok(script.includes('days.some(d=>!d.jobRole)'), 'Submission must reject an empty role');
console.log('PASS: role combinations, bulk apply, individual edits, select-all toggles, new-date default, draft/submission wiring, script syntax');
