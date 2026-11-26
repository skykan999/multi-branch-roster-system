const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../src/main/resources/static/js/manager.js'), 'utf8');
const elements = new Map();
const element = id => {
  if (!elements.has(id)) elements.set(id, { value: '', textContent: '', innerHTML: '' });
  return elements.get(id);
};
const context = vm.createContext({
  document: { getElementById: element },
  fetch: async () => ({ ok: true, json: async () => [] })
});
vm.runInContext(script, context);
assert.equal(typeof context.renderAvailabilityMatrix, 'function');

const record = {
  employeeName: '王小明', jobRole: '外場', date: '2026-11-16', status: 'AVAILABLE',
  earlyUnavailable: false, eveningUnavailable: false,
  slots: [{ start: '10:30', end: '00:00' }]
};
assert.equal(context.availabilityInShift(record, 'EARLY'), '11-15');
assert.equal(context.availabilityInShift(record, 'EVENING'), '17-00');
assert.equal(context.availabilityInShift({ ...record, date: '2026-11-21' }, 'EARLY'), '11-17');
assert.equal(context.availabilityInShift({ ...record, slots: [{ start: '18:30', end: '01:00' }] }, 'EVENING'), '18.5-00');
assert.equal(context.availabilityInShift({ ...record, slots: [{ start: '11:15', end: '14:45' }] }, 'EARLY'), '11:15-14:45');
assert.equal(context.availabilityInShift({ ...record, earlyUnavailable: true }, 'EARLY'), '休');
assert.equal(context.availabilityInShift({ ...record, status: 'UNAVAILABLE' }, 'EVENING'), '休');
assert.equal(context.availabilityInShift({ ...record, slots: [] }, 'EARLY'), '');
assert.equal(context.availabilityInShift(null, 'EARLY'), '');
assert.equal(context.availabilityInShift({ ...record, slots: [{ start: '11:00', end: '12:00' }, { start: '13:00', end: '15:00' }] }, 'EARLY'), '11-12；13-15');

const records = [
  { ...record, employeeName: '<script>alert(1)</script>', jobRole: '內場' },
  record,
  { ...record, date: '2026-11-17', status: 'UNAVAILABLE' },
  { ...record, jobRole: '內外場' }
];
const output = context.renderAvailabilityMatrix(records, '2026-11-16', '2026-11-22');
assert.equal((output.match(/<table /g) || []).length, 2);
assert.ok(output.includes('早班') && output.includes('晚班'));
assert.ok(output.includes('11月16日') && output.includes('11月22日'));
assert.ok(output.includes('weekend'));
assert.ok(output.includes('11-15') && output.includes('17-00') && output.includes('休'));
assert.ok(!output.includes('<script>alert(1)</script>'));
assert.ok(output.includes('&lt;script&gt;'));
assert.ok(output.indexOf('王小明') < output.indexOf('&lt;script&gt;'), 'Sort by role before employee name');
assert.equal((output.match(/王小明/g) || []).length, 4, 'Keep separate rows for each employee/role pair');
assert.ok(context.renderAvailabilityMatrix([], '2026-11-16', '2026-11-22').includes('尚無填報'));

(async () => {
  element('from').value = '2026-11-16';
  element('to').value = '2026-11-22';
  context.fetch = async () => ({ ok: true, json: async () => records });
  await context.load();
  assert.equal(element('rows').innerHTML, output, 'Queries must render the matrix');
  assert.ok(element('count').textContent.includes('4'));
  console.log('PASS: shift clipping, weekends, midnight, partial hours, rest flags, missing data, multiple slots, grouping, sorting, HTML escaping, empty state, query integration');
})().catch(error => { console.error(error); process.exitCode = 1; });
