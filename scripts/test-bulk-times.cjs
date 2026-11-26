const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const html = fs.readFileSync(path.join(__dirname, '../src/main/resources/static/index.html'), 'utf8');
const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];
new vm.Script(script);
const elements = {
  bulkTimeShift: { value: 'EVENING' },
  bulkTimeStart: { value: '18:30', checkValidity() { return /^\d{2}:\d{2}$/.test(this.value); } },
  bulkTimeEnd: { value: '22:00', checkValidity() { return /^\d{2}:\d{2}$/.test(this.value); } },
  bulkTimeStatus: { textContent: '', className: '' }
};
function slot(shift, start, end) {
  const inputs = { '.start': { value: start }, '.end': { value: end } };
  return { dataset: { shift }, inputs, querySelector: selector => inputs[selector] };
}
function day(date, status) {
  const checks = {
    '.all-day-available': { checked: false }, '.all-day-unavailable': { checked: status === 'UNAVAILABLE' },
    '.day-shift[value="EARLY"]': { checked: true }, '.day-shift[value="EVENING"]': { checked: false },
    '.day-unavailable[value="EARLY"]': { checked: false }, '.day-unavailable[value="EVENING"]': { checked: true }
  };
  const slots = status === 'UNAVAILABLE' ? [] : [slot('EARLY', '11:00', '15:00'), slot('CUSTOM', '15:30', '16:30')];
  return {
    dataset: { date, status }, slots, checks,
    querySelector(selector) {
      if (selector === '.slots') return { insertBefore: item => slots.push(item) };
      if (selector === '.slot-tools') return {};
      if (selector.startsWith('.slot[')) return slots.find(item => selector.includes(`"${item.dataset.shift}"`));
      return checks[selector];
    },
    querySelectorAll(selector) {
      if (selector === '.day-shift') return [checks['.day-shift[value="EARLY"]'], checks['.day-shift[value="EVENING"]']];
      assert.ok(selector.startsWith('.slots input,.slots button'));
      return slots.flatMap(item => Object.values(item.inputs));
    }
  };
}
const days = [day('2026-11-16', 'AVAILABLE'), day('2026-11-17', 'AVAILABLE'), day('2026-11-18', 'UNAVAILABLE'), day('2026-11-19', 'AVAILABLE')];
days[1].checks['.all-day-available'].checked = true;
for (const item of [days[0],days[3]]) {
  item.checks['.day-shift[value="EVENING"]'].checked=true;
  item.checks['.day-unavailable[value="EVENING"]'].checked=false;
  item.slots.push(slot('EVENING','17:00','22:00'));
}
const untouched=JSON.stringify([days[2]]);
let selected = days;
const context = vm.createContext({
  $: id => elements[id], document: { querySelectorAll: selector => { assert.equal(selector, '.day'); return selected; } },
  slotElement: (date, values) => slot(values.shift, values.start, values.end),
  isWeekendDate: iso => [0, 6].includes(new Date(iso + 'T12:00:00').getDay()),
  updateLiveSummary: () => {},
  saveDraft: () => {}
});
for (const name of ['presetSlot', 'setDayShift', 'setDayDisabled']) {
  vm.runInContext(script.split(/\r?\n/).find(line => line.includes(`function ${name}(`)), context);
}
const start = script.indexOf('    function applyBulkTimes(');
assert.ok(start >= 0, 'Missing bulk time adjustment');
vm.runInContext(script.slice(start, script.indexOf('    function getDayRole(', start)), context);
context.applyBulkTimes();
assert.equal(JSON.stringify([days[2]]),untouched,'Unavailable dates must stay untouched');
for (const item of [days[0],days[1],days[3]]) {
  const evening=item.slots.find(item=>item.dataset.shift==='EVENING');
  assert.equal(evening.querySelector('.start').value,'18:30');
assert.equal(evening.querySelector('.end').value,'22:00');
  assert.equal(item.dataset.status,'AVAILABLE');
}
assert.equal(days[1].checks['.all-day-available'].checked, true);
assert.equal(days[1].slots.find(item=>item.dataset.shift==='EVENING').querySelector('.start').disabled, false,
  'All-day available shift inputs must remain editable');
assert.equal(days[0].slots.find(item=>item.dataset.shift==='EARLY').querySelector('.end').value,'15:00');
assert.equal(days[0].slots.find(item=>item.dataset.shift==='CUSTOM').querySelector('.start').value,'15:30');
assert.ok(elements.bulkTimeStatus.textContent.includes('2'));
elements.bulkTimeStart.value='19:00';elements.bulkTimeEnd.value='23:00';context.applyBulkTimes();
assert.equal(days[0].slots.filter(item=>item.dataset.shift==='EVENING').length,1);
assert.equal(days[0].slots.find(item=>item.dataset.shift==='EVENING').querySelector('.start').value,'19:00');
for(const values of [['','23:00'],['19:00',''],['19:00','19:00']]){
  [elements.bulkTimeStart.value,elements.bulkTimeEnd.value]=values;context.applyBulkTimes();
  assert.ok(elements.bulkTimeStatus.className.includes('error'));
  assert.equal(days[0].slots.find(item=>item.dataset.shift==='EVENING').querySelector('.end').value,'23:00');
}
elements.bulkTimeStart.value='11:00';elements.bulkTimeEnd.value='14:30';elements.bulkTimeShift.value='EARLY';
context.applyBulkTimes();
assert.equal(days[0].slots.find(item=>item.dataset.shift==='EARLY').querySelector('.end').value,'14:30');
assert.equal(days[1].slots.find(item=>item.dataset.shift==='EARLY').querySelector('.end').value,'14:30');
assert.equal(days[2].dataset.status,'UNAVAILABLE');assert.equal(days[2].slots.length,0);
assert.equal(days[0].slots.find(item=>item.dataset.shift==='EVENING').querySelector('.end').value,'23:00');
selected=[days[2]];elements.bulkTimeShift.value='EVENING';context.applyBulkTimes();
assert.ok(elements.bulkTimeStatus.textContent.includes('沒有'));
assert.ok(elements.bulkTimeStatus.className.includes('error'));
assert.equal(days[2].slots.filter(item=>item.dataset.shift==='EVENING').length,0);
selected=[];context.applyBulkTimes();assert.ok(elements.bulkTimeStatus.className.includes('error'));
console.log('PASS: selected early/evening dates only, unchecked/rest days untouched, midnight, repeat update, other/custom slots preserved, invalid times, no eligible dates, no dates');
