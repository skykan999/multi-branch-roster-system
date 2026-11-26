const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const script = fs.readFileSync(path.join(__dirname, '../src/main/resources/static/js/manager.js'), 'utf8');
const elements = new Map();
const element = id => {
  if (!elements.has(id)) elements.set(id, { value: '', textContent: '', innerHTML: '', hidden: true });
  return elements.get(id);
};
const context = vm.createContext({ document: { getElementById: element }, fetch: async () => ({ ok: true, json: async () => [] }) });
vm.runInContext(script, context);
assert.equal(typeof context.renderScheduleMatrix, 'function');
assert.equal(context.priorityOptions({ roles: ['內場', '外場'], priorityRole: '外場' }),
  '<option value="">依回報職務</option><option value="內場" >優先內場</option><option value="外場" selected>優先外場</option>');
const entry = { date: '2026-11-21', shift: '早班', jobRole: '內場', start: '11:00', end: '17:00', employeeName: '員工A', assigned: true, required: true };
const data = {
  requiredSlots: 3, assignedRequiredSlots: 1, missingRequiredSlots: 2,
  employees: [
    { name: '員工A', jobRole: '內場', priority: true },
    { name: '員工A', jobRole: '內場', priority: true },
    { name: '全休員工', jobRole: '外場', priority: false },
    { name: '<img src=x onerror=alert(1)>', jobRole: '內外場', priority: false }
  ],
  entries: [entry,
    { ...entry, employeeName: '<img src=x onerror=alert(1)>', jobRole: '外場' },
    { ...entry, shift: '晚班', start: '17:00', end: '18:00' },
    { ...entry, shift: '打烊', start: '20:30', end: '00:00' },
    { ...entry, employeeName: null, assigned: false },
    { ...entry, employeeName: null, assigned: false },
    { ...entry, shift: '打烊', employeeName: null, required: false, assigned: false }
  ]
};
const availability = [
  { date: '2026-11-21', employeeName: '員工A', status: 'UNAVAILABLE' },
  { date: '2026-11-21', employeeName: '<img src=x onerror=alert(1)>', status: 'AVAILABLE', earlyUnavailable: true },
  { date: '2026-11-22', employeeName: '員工A', status: 'AVAILABLE', eveningUnavailable: true }
  ,{ date: '2026-11-21', employeeName: '全休員工', status: 'UNAVAILABLE' }
  ,{ date: '2026-11-22', employeeName: '全休員工', status: 'UNAVAILABLE' }
  ,{ date: '2026-11-23', employeeName: '全休員工', status: 'UNAVAILABLE' }
];
const output = context.renderScheduleMatrix(data, availability, '2026-11-21', '2026-11-23');
assert.equal((output.match(/class="availability-matrix"/g) || []).length, 4);
for (const title of ['內場・早班', '內場・晚班', '外場・早班', '外場・晚班']) assert.ok(output.includes(title));
assert.equal((output.match(/員工A ★/g) || []).length, 2, 'Deduplicate employees and preserve the priority mark');
assert.equal((output.match(/&lt;img/g) || []).length, 4, 'Dual-role employees appear in both role sections');
assert.ok(!output.includes('<img src=x'));
assert.ok(!output.includes('全休員工'), 'Employees who are off for every date in a shift should be hidden');
assert.ok(!output.includes('外場 11-17'), 'Assigned dual-role cells should show time only');
assert.ok(output.includes('>外場</td>'), 'The counterpart role matrix should show the actual assigned role');
assert.ok(output.includes('dual-role-marker'), 'The counterpart role marker should use the highlighted cell color');
assert.ok(!output.includes('assigned-inner') && !output.includes('assigned-outer'),
  'Inner and outer assignments must share one dual-role color');
assert.ok(output.includes('11-17') && output.includes('20.5-00'), 'Assigned times take precedence over rest flags and closing belongs to evening');
assert.ok(output.includes('17-18；20.5-00'), 'Every segment in the same shift must remain visible');
assert.ok(output.includes('休') && output.includes('weekend'));
assert.ok(output.includes('11月21日') && output.includes('11月23日'));
assert.ok(output.includes('人力缺額（3）') && output.includes('可增打烊'));
assert.equal((output.match(/>缺人</g) || []).length, 2, 'Keep duplicate shortage slots');
assert.ok(!output.includes('<details open'), 'Keep shortage details collapsed initially');
const empty = context.renderScheduleMatrix({ employees: [], entries: [] }, [], '2026-11-21', '2026-11-23');
assert.equal((empty.match(/此職務尚無員工資料/g) || []).length, 4);
assert.ok(empty.includes('必要班位均已安排'));

(async () => {
  element('from').value = '2026-11-21';
  element('to').value = '2026-11-23';
  const urls = [];
  context.fetch = async url => { urls.push(url); return { ok: true, json: async () => url.startsWith('/api/manager/schedule?') ? data : availability }; };
  await context.generateSchedule();
  assert.equal(element('scheduleTable').innerHTML, output);
  assert.ok(urls.some(url => url.startsWith('/api/manager/availability?')));
  assert.equal(element('downloadSchedule').hidden, false);
  const box = { checked: true, disabled: false, dataset: { name: '員工A' }, nextElementSibling: {} };
  const roleSelect = { value: '外場', disabled: false, dataset: { name: '員工A' } };
  const rankInput = { value: '1', disabled: false, dataset: { name: '員工A' } };
  context.document.querySelectorAll = selector => {
    if (selector === '.priority-toggle') return [box];
    if (selector === '.priority-role') return [roleSelect];
    if (selector === '.priority-rank') return [rankInput];
    if (selector === '.priority-role,.priority-rank') return [roleSelect, rankInput];
    throw new Error(`Unexpected selector: ${selector}`);
  };
  let priorityPayload;
  context.fetch = async (url, options) => {
    urls.push(url);
    if (url === '/api/manager/priority') priorityPayload = JSON.parse(options.body);
    return { ok: true, json: async () => url.startsWith('/api/manager/employees?')
      ? [{ name: '員工A', priority: false, priorityRole: null, roles: ['內場', '外場'] }]
      : url.startsWith('/api/manager/schedule?') ? data : availability };
  };
  await context.loadEmployees();
  const scheduleRequests = urls.filter(url => url.startsWith('/api/manager/schedule?')).length;
  await box.onchange();
  assert.equal(urls.filter(url => url.startsWith('/api/manager/schedule?')).length, scheduleRequests + 1,
    'Saving priority must automatically regenerate the schedule');
  assert.equal(box.disabled, false);
  assert.equal(roleSelect.disabled, false);
  assert.ok(box.nextElementSibling.textContent.includes('優先'));
  assert.deepEqual(priorityPayload, { employeeName: '員工A', prioritized: true, priorityRole: '外場', priorityRank: 1 });
  context.fetch = async () => ({ ok: false });
  await context.generateSchedule();
  assert.equal(element('scheduleTable').innerHTML, '');
  assert.equal(element('downloadSchedule').hidden, true);
  assert.ok(element('error').textContent);
  console.log('PASS: role/shift grouping, dates, priority, dual roles, deduplication, assigned/rest precedence, closing, escaping, shortage slots, empty state, API integration and errors');
})().catch(error => { console.error(error); process.exitCode = 1; });
