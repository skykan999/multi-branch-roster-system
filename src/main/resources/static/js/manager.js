function csrfHeaders(extra){const m=(typeof document!=='undefined'&&document.cookie||'').match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);const h=extra?{...extra}:{};if(m)h['X-XSRF-TOKEN']=decodeURIComponent(m[1]);return h}
    const $=id=>document.getElementById(id),week='一二三四五六日';
    function iso(d){return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`}
    function setDefaultDates(){const today=new Date(),year=today.getFullYear(),month=today.getMonth(),day=today.getDate();if(day<=15){$('from').value=iso(new Date(year,month,16));$('to').value=iso(new Date(year,month+1,0))}else{$('from').value=iso(new Date(year,month+1,1));$('to').value=iso(new Date(year,month+1,15))}}
    setDefaultDates();

    let managerMe=null;let activeBranchId=null;
    function withBranch(url){if(!activeBranchId)return url;return `${url}${url.includes('?')?'&':'?'}branchId=${encodeURIComponent(activeBranchId)}`}

    function setKpi(id,value){const el=$(id);if(el)el.textContent=value}

    async function load(){
      const from=$('from').value,to=$('to').value;$('error').textContent='';
      if(!from||!to)return;
      if(from>to){$('error').textContent='開始日期不可晚於結束日期';return}
      try{
        const response=await fetch(withBranch(`/api/manager/availability?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`));
        if(!response.ok){const body=await response.json().catch(()=>({}));throw new Error(response.status===401?'請使用經理帳號登入。':(body.message||'讀取資料失敗'))}
        const records=await response.json();
        $('count').textContent=`共 ${records.length} 筆日期回報`;
        setKpi('kpiRecords',String(records.length));
        $('rows').innerHTML=renderAvailabilityMatrix(records,from,to);
        loadMissingReporters();
        loadIncomingSupport();
        if(managerMe?.role==='ADMIN')loadHqOverview();
      }catch(e){$('error').textContent=e.message}
    }

    function compactTime(minutes){if(minutes>=1440)return '00';const hours=Math.floor(minutes/60),rest=minutes%60;return rest===0?String(hours):rest===30?`${hours}.5`:`${String(hours).padStart(2,'0')}:${String(rest).padStart(2,'0')}`}
    function isWeekend(date){return [0,6].includes(new Date(date+'T12:00:00').getDay())}
    function availabilityInShift(record,shift){
      if(!record)return '';
      if(record.status==='UNAVAILABLE'||(shift==='EARLY'?record.earlyUnavailable:record.eveningUnavailable))return '休';
      const shiftStart=shift==='EARLY'?660:1020,shiftEnd=shift==='EARLY'?(isWeekend(record.date)?1020:900):1440;
      const minutes=time=>{const [hours,rest]=time.split(':').map(Number);return hours*60+rest};
      return record.slots.map(slot=>{const start=minutes(slot.start);let end=minutes(slot.end);if(end===0)end=1440;else if(end<start)end+=1440;const from=Math.max(start,shiftStart),to=Math.min(end,shiftEnd);return to>from?`${compactTime(from)}-${compactTime(to)}`:''}).filter(Boolean).join('；');
    }
    function renderAvailabilityMatrix(records,from,to){
      if(!records.length)return '<p class="empty">這個區間尚無填報</p>';
      const dates=[];
      for(let date=new Date(from+'T12:00:00'),end=new Date(to+'T12:00:00');date<=end;date.setDate(date.getDate()+1))dates.push(iso(date));
      const staff=new Map(),byDate=new Map(),key=record=>JSON.stringify([record.employeeName,record.jobRole]);
      records.forEach(record=>{const person=key(record);staff.set(person,{employeeName:record.employeeName,jobRole:record.jobRole,key:person});byDate.set(JSON.stringify([record.date,person]),record)});
      const roleOrder=role=>({'外場':0,'內場':1,'內外場':2,'打烊':3}[role]??4),chinese=new Intl.Collator('zh-TW');
      const people=[...staff.values()].sort((a,b)=>roleOrder(a.jobRole)-roleOrder(b.jobRole)||chinese.compare(a.employeeName,b.employeeName));
      return [['EARLY','早班'],['EVENING','晚班']].map(([shift,title])=>{
        const headers=dates.map(date=>{const d=new Date(date+'T12:00:00');return `<th scope="col" class="${isWeekend(date)?'weekend':''}">${d.getMonth()+1}月${d.getDate()}日</th>`}).join('');
        const weekdays=dates.map(date=>{const d=new Date(date+'T12:00:00');return `<th scope="col" class="weekday ${isWeekend(date)?'weekend':''}">${week[d.getDay()===0?6:d.getDay()-1]}</th>`}).join('');
        const rows=people.map(person=>`<tr><th scope="row" class="employee">${escapeHtml(person.employeeName)}</th><td class="job-role">${escapeHtml(person.jobRole)}</td>${dates.map(date=>{const record=byDate.get(JSON.stringify([date,person.key])),value=record?availabilityInShift(record,shift):'休';return `<td class="${isWeekend(date)?'weekend ':''}${value==='休'?'rest':''}">${escapeHtml(value)}</td>`}).join('')}</tr>`).join('');
        return `<div class="availability-wrap" tabindex="0" role="region" aria-label="${title}回報表，可左右捲動"><table class="availability-matrix"><caption>${title}</caption><thead><tr><th class="employee" scope="col" rowspan="2">員工</th><th class="job-role" scope="col" rowspan="2">職務</th>${headers}</tr><tr>${weekdays}</tr></thead><tbody>${rows}</tbody></table></div>`;
      }).join('');
    }
    function escapeHtml(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
    function priorityOptions(employee){const roles=employee.roles||[];return `<option value="">依回報職務</option>${roles.map(role=>`<option value="${role}" ${employee.priorityRole===role?'selected':''}>優先${role}</option>`).join('')}`}
    function nextPriorityRank(){return Math.max(0,...[...document.querySelectorAll('.priority-rank')].map(input=>Number(input.value)||0))+1}

    /* Shift Rules State & Editor */
    let shiftRules=[];let ruleDayFilter='WEEKDAY';let ruleRoleFilter='ALL';let hasGeneratedSchedule=false;
    function setRuleFilter(dayType,role){
      if(dayType)ruleDayFilter=dayType;
      if(role)ruleRoleFilter=role;
      const active=(id,on)=>{const el=$(id);if(el&&el.classList)el.classList.toggle('active',on)};
      active('ruleTabWeekday',ruleDayFilter==='WEEKDAY');
      active('ruleTabWeekend',ruleDayFilter==='WEEKEND');
      active('ruleRoleAll',ruleRoleFilter==='ALL');
      active('ruleRoleInner',ruleRoleFilter==='內場');
      active('ruleRoleOuter',ruleRoleFilter==='外場');
      renderShiftRules();
    }
    function renderShiftRules(){
      const body=$('shiftRulesBody');if(!body)return;
      const visible=shiftRules.map((rule,index)=>({rule,index}))
        .filter(({rule})=>rule.dayType===ruleDayFilter&&(ruleRoleFilter==='ALL'||rule.jobRole===ruleRoleFilter));
      if(!visible.length){
        body.innerHTML='<tr><td colspan="8" class="empty">此分類尚無班位，請按「＋ 新增班位」建立。</td></tr>';
        return;
      }
      body.innerHTML=visible.map(({rule,index})=>`<tr data-idx="${index}">
        <td><select data-field="shiftLabel" aria-label="班別">
          ${['早班','晚班','打烊'].map(v=>`<option value="${v}" ${rule.shiftLabel===v?'selected':''}>${v}</option>`).join('')}
        </select></td>
        <td><select data-field="jobRole" aria-label="職務">
          ${['內場','外場'].map(v=>`<option value="${v}" ${rule.jobRole===v?'selected':''}>${v}</option>`).join('')}
        </select></td>
        <td><input type="time" data-field="start" value="${escapeHtml(rule.start||'')}" aria-label="開始時間"></td>
        <td><input type="time" data-field="end" value="${escapeHtml(rule.end||'')}" aria-label="結束時間"></td>
        <td><div class="alt-pair">
          <input type="time" data-field="altStart" value="${escapeHtml(rule.altStart||'')}" aria-label="替代開始時間">
          <span>–</span>
          <input type="time" data-field="altEnd" value="${escapeHtml(rule.altEnd||'')}" aria-label="替代結束時間">
        </div></td>
        <td><input type="number" data-field="headcount" min="1" max="30" step="1" value="${rule.headcount}" aria-label="人數"></td>
        <td><label class="req-check"><input type="checkbox" data-field="required" ${rule.required?'checked':''}>必要</label></td>
        <td><button type="button" class="danger-btn" data-remove="${index}">刪除</button></td>
      </tr>`).join('');
    }
    function syncRuleChange(event){
      const target=event.target;if(!target)return;
      const removeIdx=target.getAttribute&&target.getAttribute('data-remove');
      if(removeIdx!==null&&removeIdx!==undefined){
        shiftRules.splice(Number(removeIdx),1);
        renderShiftRules();
        return;
      }
      const field=target.getAttribute&&target.getAttribute('data-field');
      if(!field)return;
      const row=target.closest&&target.closest('tr');if(!row)return;
      const idx=Number(row.getAttribute('data-idx'));
      const rule=shiftRules[idx];if(!rule)return;
      if(field==='required')rule.required=target.checked;
      else if(field==='headcount')rule.headcount=Math.max(1,Math.min(30,Number(target.value)||1));
      else rule[field]=target.value||null;
    }
    async function loadShiftRules(){
      const status=$('shiftRulesStatus');if(status)status.textContent='';
      try{
        const res=await fetch(withBranch('/api/manager/shift-rules'));
        if(!res.ok)return;
        const data=await res.json();
        if(Array.isArray(data)){shiftRules=data;renderShiftRules()}
      }catch(_){}
    }
    async function saveShiftRules(){
      const status=$('shiftRulesStatus');
      if(status){status.className='rules-status';status.textContent='儲存中…'}
      try{
        const res=await fetch(withBranch('/api/manager/shift-rules'),{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({rules:shiftRules})});
        if(!res.ok){const body=await res.json().catch(()=>({}));throw new Error(body.message||'儲存班位設定失敗')}
        shiftRules=await res.json();
        renderShiftRules();
        if(status)status.textContent=`已儲存 ${shiftRules.length} 筆班位規則`;
        if(hasGeneratedSchedule)await generateSchedule();
      }catch(error){
        if(status){status.className='rules-status error';status.textContent=error.message}
      }
    }
    async function resetShiftRules(){
      const status=$('shiftRulesStatus');
      if(status){status.className='rules-status';status.textContent='恢復預設中…'}
      try{
        const res=await fetch(withBranch('/api/manager/shift-rules/reset'),{method:'POST',headers:csrfHeaders()});
        if(!res.ok)throw new Error('恢復預設失敗');
        shiftRules=await res.json();
        renderShiftRules();
        if(status)status.textContent='已恢復為系統預設班位';
        if(hasGeneratedSchedule)await generateSchedule();
      }catch(error){
        if(status){status.className='rules-status error';status.textContent=error.message}
      }
    }

    async function savePriority(box,roleSelect,rankInput){box.disabled=true;roleSelect.disabled=true;rankInput.disabled=true;$('priorityStatus').textContent='儲存中…';const previousRank=rankInput.value;if(box.checked&&!rankInput.value)rankInput.value=nextPriorityRank();try{const saved=await fetch('/api/manager/priority',{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({employeeName:box.dataset.name,prioritized:box.checked,priorityRole:box.checked?roleSelect.value:null,priorityRank:box.checked?Number(rankInput.value):null})});if(!saved.ok)throw new Error('儲存失敗');$('priorityStatus').textContent=`已${box.checked?'標記':'取消'} ${box.dataset.name} 的優先排班${box.checked?`（第 ${rankInput.value} 級${roleSelect.value?`，${roleSelect.value}`:''}）`:''}`;box.nextElementSibling.textContent=`${box.dataset.name}${box.checked?'（優先）':''}`;roleSelect.disabled=!box.checked;rankInput.disabled=!box.checked;await generateSchedule()}catch(error){box.checked=!box.checked;rankInput.value=previousRank;$('priorityStatus').textContent=error.message}finally{box.disabled=false;roleSelect.disabled=!box.checked;rankInput.disabled=!box.checked}}
    async function loadEmployees(){const from=$('from').value,to=$('to').value;$('error').textContent='';$('priorityStatus').textContent='';if(!from||!to||from>to){$('error').textContent='請先確認日期區間';return}try{const response=await fetch(withBranch(`/api/manager/employees?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`));if(!response.ok)throw new Error('載入員工名單失敗');const employees=await response.json();$('employeeList').innerHTML=employees.length?employees.map(employee=>`<div class="staff-option"><input type="checkbox" class="priority-toggle" data-name="${escapeHtml(employee.name)}" ${employee.priority?'checked':''}><span>${escapeHtml(employee.name)}${employee.priority?'（優先）':''}</span><input type="number" class="priority-rank" data-name="${escapeHtml(employee.name)}" min="1" step="1" value="${employee.priorityRank??''}" ${employee.priority?'':'disabled'} aria-label="${escapeHtml(employee.name)}優先等級"><select class="priority-role" data-name="${escapeHtml(employee.name)}" ${employee.priority?'':'disabled'} aria-label="${escapeHtml(employee.name)}優先職務">${priorityOptions(employee)}</select></div>`).join(''):'<span class="staff-help">此日期區間尚無員工填報</span>';document.querySelectorAll('.priority-toggle').forEach(box=>{const roleSelect=[...document.querySelectorAll('.priority-role')].find(select=>select.dataset.name===box.dataset.name);const rankInput=[...document.querySelectorAll('.priority-rank')].find(input=>input.dataset.name===box.dataset.name);box.onchange=()=>savePriority(box,roleSelect,rankInput)});document.querySelectorAll('.priority-role,.priority-rank').forEach(control=>control.onchange=()=>{const box=[...document.querySelectorAll('.priority-toggle')].find(item=>item.dataset.name===control.dataset.name);const roleSelect=[...document.querySelectorAll('.priority-role')].find(select=>select.dataset.name===control.dataset.name);const rankInput=[...document.querySelectorAll('.priority-rank')].find(input=>input.dataset.name===control.dataset.name);if(box?.checked)savePriority(box,roleSelect,rankInput)})}catch(error){$('error').textContent=error.message}}
    function renderScheduleMatrix(schedule,availability,from,to,official=false){
      const dates=[];
      for(let date=new Date(from+'T12:00:00'),end=new Date(to+'T12:00:00');date<=end;date.setDate(date.getDate()+1))dates.push(iso(date));
      const days=new Map(),assignments=new Map(),assignmentByPersonShift=new Map();
      availability.forEach(day=>days.set(JSON.stringify([day.date,day.employeeName]),day));
      schedule.entries.filter(entry=>entry.assigned).forEach(entry=>{const shiftKey=entry.shift==='早班'?'EARLY':'EVENING';const key=JSON.stringify([entry.date,entry.jobRole,entry.employeeName,shiftKey]);if(!assignments.has(key))assignments.set(key,[]);assignments.get(key).push(entry);const personKey=JSON.stringify([entry.date,entry.employeeName,shiftKey]);if(!assignmentByPersonShift.has(personKey))assignmentByPersonShift.set(personKey,[]);assignmentByPersonShift.get(personKey).push(entry)});
      const time=value=>{const [hours,minutes]=value.split(':').map(Number);return compactTime(hours*60+minutes||1440)};
      const matrices=['內場','外場'].map(role=>{
        const unique=new Map();
        schedule.employees.filter(employee=>employee.jobRole===role||employee.jobRole==='內外場').forEach(employee=>{const key=employee.name.toLowerCase();if(!unique.has(key))unique.set(key,employee)});
        const staff=[...unique.values()];
        return [['EARLY','早班'],['EVENING','晚班']].map(([shift,title])=>{
          const visibleStaff=staff.filter(employee=>dates.some(date=>{
            const entry=assignments.get(JSON.stringify([date,role,employee.name,shift]));
            const actual=assignmentByPersonShift.get(JSON.stringify([date,employee.name,shift]));
            const day=days.get(JSON.stringify([date,employee.name]));
            const rest=!day||day.status==='UNAVAILABLE'||(shift==='EARLY'?day.earlyUnavailable:day.eveningUnavailable);
            return Boolean(entry||actual?.length||(!official&&!rest));
          }));
          const orderedStaff=visibleStaff.sort((a,b)=>{
            const closingRank=employee=>schedule.entries.reduce((rank,entry)=>{
              if(!entry.assigned||entry.employeeName!==employee.name||entry.shift!=='打烊')return rank;
              const startRank=entry.start==='21:00'?2:entry.start==='20:00'?1:0;
              return Math.max(rank,startRank);
            },0);
            const aRank=closingRank(a),bRank=closingRank(b);
            if(aRank!==bRank)return aRank-bRank;
            return a.name.toLowerCase()<b.name.toLowerCase()?-1:a.name.toLowerCase()>b.name.toLowerCase()?1:0;
          });
          const headers=dates.map(date=>{const d=new Date(date+'T12:00:00');return `<th scope="col" class="${isWeekend(date)?'weekend':''}">${d.getMonth()+1}月${d.getDate()}日</th>`}).join('');
          const weekdays=dates.map(date=>{const d=new Date(date+'T12:00:00');return `<th scope="col" class="weekday ${isWeekend(date)?'weekend':''}">${week[d.getDay()===0?6:d.getDay()-1]}</th>`}).join('');
          const rows=orderedStaff.map(employee=>`<tr><th scope="row" class="employee ${!official&&employee.priority?'priority-name':''}">${escapeHtml(employee.name)}${!official&&employee.priority?' ★':''}</th>${dates.map(date=>{
            const entry=assignments.get(JSON.stringify([date,role,employee.name,shift])),actual=assignmentByPersonShift.get(JSON.stringify([date,employee.name,shift]))||[],day=days.get(JSON.stringify([date,employee.name]));
            const rest=!day||day.status==='UNAVAILABLE'||(shift==='EARLY'?day.earlyUnavailable:day.eveningUnavailable);
            const value=entry?entry.map(item=>item.supportBranch?item.supportBranch:`${time(item.start)}-${time(item.end)}`).join('；'):employee.jobRole==='內外場'&&actual[0]?.jobRole?actual[0].jobRole:(!official&&rest?'休':'');
            const roleClass=!entry&&employee.jobRole==='內外場'&&actual[0]?.jobRole?'dual-role-marker':'';
            return `<td data-cell-date="${date}" data-cell-role="${escapeHtml(role)}" data-cell-shift="${shift}" class="${isWeekend(date)?'weekend ':''}${value==='休'?'rest ':''}${roleClass}">${escapeHtml(value)}</td>`;
          }).join('')}</tr>`).join('')||`<tr><td colspan="${dates.length+1}" class="empty">此職務尚無員工資料</td></tr>`;
          return `<div class="availability-wrap" tabindex="0" role="region" aria-label="${role}・${title}班表，可左右捲動"><table class="availability-matrix"><caption>${role}・${title}</caption><thead><tr><th class="employee" scope="col" rowspan="2">員工</th>${headers}</tr><tr>${weekdays}</tr></thead><tbody>${rows}</tbody></table></div>`;
        }).join('');
      }).join('');
      const shortages=schedule.entries.filter(entry=>!entry.assigned);
      const shortageRows=shortages.map(entry=>`<tr class="${entry.required?'unfilled':'optional'}"><td data-label="日期">${escapeHtml(entry.date)}</td><td data-label="班別">${escapeHtml(entry.shift)}</td><td data-label="職務">${escapeHtml(entry.jobRole)}</td><td data-label="需求時段">${escapeHtml(time(entry.start))}–${escapeHtml(time(entry.end))}</td><td data-label="狀態">${entry.required?'缺人':'可增打烊'}</td></tr>`).join('');
      const hintText=official
        ?'正式班表（點任一格可微調；已隱藏優先標記與休假字樣）。可左右滑動查看日期。'
        :'與排班草案 Excel 相同，依內場／外場與早班／晚班分表。點擊任一格可快速微調；★＝優先排班；休＝回報無法上班；空白＝未排班。';
      return `<p class="matrix-hint">${hintText}</p>${matrices}<details class="shortage-details"><summary>人力缺額（${shortages.length}）</summary>${shortages.length?`<div class="shortage-wrap"><table class="schedule-table"><thead><tr><th>日期</th><th>班別</th><th>職務</th><th>需求時段</th><th>狀態</th></tr></thead><tbody>${shortageRows}</tbody></table></div>`:'<p class="staff-help">必要班位均已安排。</p>'}</details>`;
    }
    function periodQuery(path){const from=$('from').value,to=$('to').value;if(!from||!to||from>to){$('error').textContent='請確認日期區間';return null}return withBranch(`${path}?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`)}
    let currentScheduleData=null;let currentAvailabilityData=[];let currentScheduleOfficial=false;let activeModalEntryIdx=-1;let branchList=[];
    function branchOptions(selected){
      return `<option value="">無（本店上班）</option>`+branchList.map(b=>`<option value="${escapeHtml(b.name)}" ${selected===b.name?'selected':''}>支援 ${escapeHtml(b.name)}</option>`).join('');
    }
    function syncBranchSelector(){
      const sel=$('branchSelect');
      if(!sel||managerMe?.role!=='ADMIN')return;
      if(!branchList.length){sel.hidden=true;return}
      if(!activeBranchId&&typeof localStorage!=='undefined'){
        try{const saved=Number(localStorage.getItem('roster_v002_active_branch'));if(saved&&branchList.some(b=>b.id===saved))activeBranchId=saved}catch(_){}
      }
      if(!activeBranchId||!branchList.some(b=>b.id===activeBranchId))activeBranchId=branchList[0].id;
      sel.innerHTML=branchList.map(b=>`<option value="${b.id}">🏪 ${escapeHtml(b.name)}</option>`).join('');
      sel.value=String(activeBranchId);
      sel.hidden=false;
    }
    async function loadBranches(){
      const body=$('branchesBody');
      try{
        const res=await fetch('/api/manager/branches');if(!res.ok)return;
        const data=await res.json();
        if(Array.isArray(data))branchList=data;
        syncBranchSelector();
        if(!body)return;
        if(!branchList.length){body.innerHTML='<tr><td colspan="3" class="empty">尚無分店</td></tr>';return}
        body.innerHTML=branchList.map(b=>`<tr data-bid="${b.id}"><td><input type="text" class="branch-name-input" maxlength="40" value="${escapeHtml(b.name)}" style="width:160px"></td><td><input type="text" class="branch-line-input" maxlength="100" value="${escapeHtml(b.lineTargetId||'')}" placeholder="例如：C1234567890abcdef..." style="width:220px"></td><td style="display:flex;gap:6px;flex-wrap:wrap"><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-rename-branch="${b.id}">存店名</button><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-save-line="${b.id}">綁定 LINE</button><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-test-line="${b.id}">測試推播</button><button type="button" class="danger-btn" data-del-branch="${b.id}">刪除</button></td></tr>`).join('');
      }catch(_){}
    }
    async function addBranch(){
      const status=$('branchStatus');if(status){status.className='rules-status';status.textContent='新增中…'}
      try{
        const res=await fetch('/api/manager/branches',{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({name:$('newBranchName').value.trim()})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'新增分店失敗')}
        $('newBranchName').value='';
        if(status)status.textContent='已新增分店';
        await loadBranches();
      }catch(err){if(status){status.className='rules-status error';status.textContent=err.message}}
    }
    function candidateOptionsForEntry(entry){
      const allNames=new Set();
      (currentScheduleData?.employees||[]).forEach(e=>allNames.add(e.name));
      currentAvailabilityData.forEach(d=>allNames.add(d.employeeName));
      if(entry.employeeName)allNames.add(entry.employeeName);
      const shiftKey=entry.shift==='早班'?'EARLY':'EVENING';
      const availOnDay=new Map();
      currentAvailabilityData.filter(d=>d.date===entry.date).forEach(d=>availOnDay.set(d.employeeName,d));
      const available=[],others=[];
      [...allNames].sort((a,b)=>a.localeCompare(b,'zh-Hant')).forEach(name=>{
        const rec=availOnDay.get(name);
        const canRole=rec&&(rec.jobRole===entry.jobRole||rec.jobRole==='內外場');
        const text=rec?availabilityInShift(rec,shiftKey):'';
        if(canRole&&text&&text!=='休')available.push({name,label:`✓ ${name}（${text}）`});
        else others.push({name,label:text&&text!=='休'?`${name}（${rec.jobRole} ${text}）`:name});
      });
      let html=`<option value="">（留空／缺人）</option>`;
      if(available.length){
        html+=`<optgroup label="當天此職務可排">${available.map(o=>`<option value="${escapeHtml(o.name)}" ${entry.employeeName===o.name?'selected':''}>${escapeHtml(o.label)}</option>`).join('')}</optgroup>`;
      }
      if(others.length){
        html+=`<optgroup label="其他員工">${others.map(o=>`<option value="${escapeHtml(o.name)}" ${entry.employeeName===o.name?'selected':''}>${escapeHtml(o.label)}</option>`).join('')}</optgroup>`;
      }
      return html;
    }
    function copyTextToClipboard(text){
      if(typeof navigator!=='undefined'&&navigator.clipboard&&navigator.clipboard.writeText){
        return navigator.clipboard.writeText(text);
      }
      return new Promise((resolve,reject)=>{
        try{
          const ta=document.createElement('textarea');ta.value=text;ta.style.position='fixed';ta.style.opacity='0';
          document.body.appendChild(ta);ta.select();document.execCommand('copy');ta.remove();resolve();
        }catch(err){reject(err)}
      });
    }
    function renderScheduleAnalytics(schedule){
      const el=$('scheduleAnalytics');if(!el)return;
      if(!schedule||!Array.isArray(schedule.entries)){el.innerHTML='';return}
      const byEmp=new Map();
      const parseMin=(t,isEnd)=>{const [h,m]=t.split(':').map(Number);const v=h*60+m;return isEnd&&v===0?1440:v};
      schedule.entries.filter(e=>e.assigned&&e.employeeName).forEach(e=>{
        const name=e.employeeName.trim();
        if(!byEmp.has(name))byEmp.set(name,[]);
        byEmp.get(name).push(e);
      });
      if(!byEmp.size){el.innerHTML='';return}
      const rows=[...byEmp.entries()].sort((a,b)=>a[0].localeCompare(b[0],'zh-Hant')).map(([name,list])=>{
        const byDate=new Map();
        const intervals=[];
        let totalMin=0;
        list.forEach(e=>{
          const s=parseMin(e.start,false),en=parseMin(e.end,true);
          const dur=Math.max(0,en-s);
          totalMin+=dur;
          byDate.set(e.date,(byDate.get(e.date)||0)+dur);
          const base=new Date(e.date+'T00:00:00').getTime()/60000;
          intervals.push({date:e.date,startAbs:base+s,endAbs:base+en});
        });
        const warnings=[];
        const dates=[...byDate.keys()].sort();
        let streak=1,maxStreak=1;
        for(let i=1;i<dates.length;i++){
          const diff=(new Date(dates[i]+'T12:00:00')-new Date(dates[i-1]+'T12:00:00'))/86400000;
          if(Math.round(diff)===1){streak++;if(streak>maxStreak)maxStreak=streak}else streak=1;
        }
        if(maxStreak>6)warnings.push(`連續上班 ${maxStreak} 天（超過 6 天）`);
        byDate.forEach((mins,d)=>{if(mins>720)warnings.push(`${d} 單日 ${(mins/60).toFixed(1)} 小時（超過 12 小時）`)});
        intervals.sort((a,b)=>a.startAbs-b.startAbs);
        for(let i=1;i<intervals.length;i++){
          const restMin=intervals[i].startAbs-intervals[i-1].endAbs;
          if(restMin>0&&restMin<660&&intervals[i].date!==intervals[i-1].date){
            warnings.push(`${intervals[i].date} 班間休息僅 ${(restMin/60).toFixed(1)} 小時（不足 11 小時）`);
          }
        }
        const hours=(totalMin/60).toFixed(1).replace(/\.0$/,'');
        return `<tr><td><strong>${escapeHtml(name)}</strong></td><td>${dates.length} 天</td><td>${hours} 小時</td><td>${warnings.length?warnings.map(w=>`<span class="badge-warn" style="margin:2px 4px 2px 0">⚠ ${escapeHtml(w)}</span>`).join(''):'<span class="badge-ok">✓ 正常</span>'}</td></tr>`;
      }).join('');
      el.innerHTML=`<details class="shortage-details" open><summary style="color:var(--ink)">員工工時統計與勞基法提醒（${byEmp.size} 人）</summary><div class="shortage-wrap"><table class="schedule-table"><thead><tr><th>員工</th><th>排班天數</th><th>總工時</th><th>合規提醒</th></tr></thead><tbody>${rows}</tbody></table></div></details>`;
    }
    let lastMissingReporters=[];
    async function loadMissingReporters(){
      const card=$('missingReportersCard'),list=$('missingReportersList'),badge=$('missingCountBadge');
      if(!card||!list)return;
      const url=periodQuery('/api/manager/missing-reporters');if(!url)return;
      try{
        const res=await fetch(url);if(!res.ok){card.hidden=true;return}
        const names=await res.json();
        lastMissingReporters=Array.isArray(names)?names:[];
        if(!lastMissingReporters.length){card.hidden=true;return}
        if(badge)badge.textContent=`${lastMissingReporters.length} 人`;
        list.innerHTML=lastMissingReporters.map(n=>`<span class="badge-warn">${escapeHtml(n)}</span>`).join('');
        card.hidden=false;
      }catch(_){card.hidden=true}
    }
    async function loadIncomingSupport(){
      const card=$('incomingSupportCard'),body=$('incomingSupportBody');
      if(!card||!body)return;
      const url=periodQuery('/api/manager/incoming-support');if(!url)return;
      try{
        const res=await fetch(url);if(!res.ok){card.hidden=true;return}
        const items=await res.json();
        if(!Array.isArray(items)||!items.length){card.hidden=true;return}
        body.innerHTML=items.map(i=>`<tr><td>${escapeHtml(i.date)}</td><td>${escapeHtml(i.shift)}</td><td>${escapeHtml(i.jobRole)}</td><td>${escapeHtml(i.start)}–${escapeHtml(i.end)}</td><td><strong>${escapeHtml(i.employeeName)}</strong></td><td><span class="badge-ok">${escapeHtml(i.sourceBranch)}</span></td></tr>`).join('');
        card.hidden=false;
      }catch(_){card.hidden=true}
    }
    async function loadShiftRequests(){
      const body=$('shiftRequestsBody'),badge=$('pendingReqBadge');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/shift-requests'));if(!res.ok)return;
        const items=await res.json();
        const pending=(Array.isArray(items)?items:[]).filter(r=>r.status==='PENDING').length;
        if(badge){badge.textContent=`${pending} 件待審`;badge.className=pending?'badge-warn':'badge-muted'}
        if(!Array.isArray(items)||!items.length){body.innerHTML='<tr><td colspan="6" class="empty">尚無請假／換班申請</td></tr>';return}
        const stLabel={PENDING:'待審核',APPROVED:'已核准',REJECTED:'已駁回'};
        const stCls={PENDING:'badge-warn',APPROVED:'badge-ok',REJECTED:'badge-muted'};
        body.innerHTML=items.map(r=>`<tr><td><strong>${escapeHtml(r.requesterName)}</strong></td><td>${escapeHtml(r.shiftDate)} ${escapeHtml(r.shiftLabel)}（${escapeHtml(r.jobRole)}）</td><td>${r.requestType==='SWAP'?`換班 → <strong>${escapeHtml(r.targetEmployeeName||'')}</strong>`:'臨時請假'}</td><td>${escapeHtml(r.reason)}</td><td><span class="${stCls[r.status]||'badge-muted'}">${stLabel[r.status]||r.status}</span></td><td style="display:flex;gap:6px">${r.status==='PENDING'?`<button type="button" style="height:32px;min-height:32px;padding:0 10px;font-size:12px" data-approve-req="${r.id}">核准並更新班表</button><button type="button" class="danger-btn" style="height:32px;min-height:32px" data-reject-req="${r.id}">駁回</button>`:`<span class="hint">${escapeHtml(r.reviewerUsername||'')}</span>`}</td></tr>`).join('');
      }catch(_){}
    }
    async function loadAuditLogs(){
      const body=$('auditLogsBody');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/schedule-logs'));if(!res.ok)return;
        const logs=await res.json();
        if(!Array.isArray(logs)||!logs.length){body.innerHTML='<tr><td colspan="4" class="empty">尚無異動紀錄</td></tr>';return}
        body.innerHTML=logs.map(l=>`<tr><td data-label="時間">${escapeHtml(l.createdAt.replace('T',' ').slice(0,16))}</td><td data-label="區間">${escapeHtml(l.periodFrom)}～${escapeHtml(l.periodTo)}</td><td data-label="操作人員">${escapeHtml(l.actorUsername)}</td><td data-label="異動內容">${escapeHtml(l.summary)}</td></tr>`).join('');
      }catch(_){}
    }
    async function loadHqOverview(){
      const body=$('hqOverviewBody');if(!body||managerMe?.role!=='ADMIN')return;
      const from=$('from').value,to=$('to').value;if(!from||!to||from>to)return;
      try{
        const res=await fetch(`/api/manager/hq-overview?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
        if(!res.ok)return;
        const list=await res.json();
        if(!Array.isArray(list)||!list.length){body.innerHTML='<tr><td colspan="7" class="empty">尚無分店資料</td></tr>';return}
        const stLabel={PUBLISHED:'✅ 已發布',DRAFT:'📝 草案',NONE:'— 未排班'};
        const stCls={PUBLISHED:'badge-ok',DRAFT:'badge-muted',NONE:'badge-warn'};
        body.innerHTML=list.map(b=>`<tr><td><strong>${escapeHtml(b.branchName)}</strong></td><td>${b.reportedEmployees} / ${b.totalEmployees} 人</td><td><span class="${b.missingEmployees?'badge-warn':'badge-ok'}">${b.missingEmployees} 人</span></td><td><span class="${stCls[b.scheduleStatus]||'badge-muted'}">${stLabel[b.scheduleStatus]||b.scheduleStatus}</span></td><td><span class="${b.missingRequiredSlots?'badge-warn':'badge-ok'}">${b.missingRequiredSlots} 個</span></td><td><span class="${b.pendingRequests?'badge-warn':'badge-muted'}">${b.pendingRequests} 件</span></td><td><button type="button" class="secondary" style="height:32px;min-height:32px;padding:0 10px;font-size:12px" data-jump-branch="${b.branchId}">切換管理 →</button></td></tr>`).join('');
      }catch(_){}
    }
    function copyLineScheduleText(){
      const msg=$('publishStatus');
      if(!currentScheduleData||!Array.isArray(currentScheduleData.entries)){if(msg){msg.className='publish-status error';msg.textContent='請先產生或載入班表'}return}
      const from=$('from').value,to=$('to').value;
      const branchName=(branchList.find(b=>b.id===activeBranchId)?.name)||managerMe?.branchName||'';
      const byDate=new Map();
      currentScheduleData.entries.filter(e=>e.assigned&&e.employeeName).forEach(e=>{
        if(!byDate.has(e.date))byDate.set(e.date,[]);
        byDate.get(e.date).push(e);
      });
      const lines=[`【${branchName?branchName+' ':''}正式班表 ${from}～${to}】`];
      [...byDate.keys()].sort().forEach(date=>{
        const d=new Date(date+'T12:00:00');
        const w=week[d.getDay()===0?6:d.getDay()-1];
        lines.push(`\n📅 ${d.getMonth()+1}/${d.getDate()}（${w}）`);
        ['早班','晚班'].forEach(shiftGroup=>{
          const items=byDate.get(date).filter(e=>(shiftGroup==='早班'?e.shift==='早班':e.shift!=='早班'));
          if(!items.length)return;
          const parts=items.map(e=>`${e.employeeName}(${e.jobRole}${e.supportBranch?'·支援'+e.supportBranch:' '+e.start.slice(0,5)+'-'+e.end.slice(0,5)})`);
          lines.push(`  ${shiftGroup}：${parts.join('、')}`);
        });
      });
      copyTextToClipboard(lines.join('\n')).then(()=>{
        if(msg){msg.className='publish-status';msg.textContent='✅ 已複製 LINE 班表公告格式，可直接貼到群組！'}
      }).catch(()=>{
        if(msg){msg.className='publish-status error';msg.textContent='複製失敗，請確認瀏覽器剪貼簿權限'}
      });
    }
    let hasUnsavedChanges=false;
    function setUnsaved(flag){
      hasUnsavedChanges=Boolean(flag);
      if($('unsavedBadge'))$('unsavedBadge').hidden=!hasUnsavedChanges;
    }
    function confirmDiscardUnsaved(){
      if(!hasUnsavedChanges)return true;
      if(typeof confirm!=='function')return true;
      return confirm('您有尚未儲存的班表微調，確定要放棄並切換嗎？');
    }
    function resetScheduleDisplay(){
      currentScheduleData=null;currentAvailabilityData=[];currentScheduleOfficial=false;hasGeneratedSchedule=false;
      setUnsaved(false);
      if($('scheduleTable'))$('scheduleTable').innerHTML='';
      if($('scheduleAnalytics'))$('scheduleAnalytics').innerHTML='';
      if($('scheduleSummary'))$('scheduleSummary').textContent='';
      if($('publishStatus'))$('publishStatus').textContent='';
      if($('saveDraftSchedule'))$('saveDraftSchedule').hidden=true;
      if($('publishSchedule'))$('publishSchedule').hidden=true;
      if($('copyLineSchedule'))$('copyLineSchedule').hidden=true;
      if($('pushScheduleLineBtn'))$('pushScheduleLineBtn').hidden=true;
      if($('downloadSchedule'))$('downloadSchedule').hidden=true;
      if($('downloadDailyCheck'))$('downloadDailyCheck').hidden=true;
      setKpi('kpiRequired','—');setKpi('kpiAssigned','—');setKpi('kpiMissing','—');
    }
    function refreshAfterEdit(){
      if(!currentScheduleData)return;
      const req=currentScheduleData.entries.filter(e=>e.required).length;
      const asgn=currentScheduleData.entries.filter(e=>e.required&&e.assigned).length;
      currentScheduleData.requiredSlots=req;currentScheduleData.assignedRequiredSlots=asgn;currentScheduleData.missingRequiredSlots=req-asgn;
      setKpi('kpiRequired',String(req));setKpi('kpiAssigned',String(asgn));setKpi('kpiMissing',String(req-asgn));
      $('scheduleSummary').innerHTML=`必要班位 ${req} 個，已安排 ${asgn} 個，<span class="missing-count">缺額 ${req-asgn} 個</span>。（已微調，請記得按「儲存為草案」或「正式發布班表」）`;
      $('scheduleTable').innerHTML=renderScheduleMatrix(currentScheduleData,currentAvailabilityData,$('from').value,$('to').value,currentScheduleOfficial);
      renderScheduleAnalytics(currentScheduleData);
      setUnsaved(true);
    }
    function openCellModal(date,role,shiftKey,empName){
      if(!currentScheduleData)return;
      const entries=currentScheduleData.entries;
      let idx=entries.findIndex(e=>e.date===date&&e.jobRole===role&&(e.shift==='早班'?'EARLY':'EVENING')===shiftKey&&e.assigned&&e.employeeName===empName);
      if(idx<0)idx=entries.findIndex(e=>e.date===date&&e.jobRole===role&&(e.shift==='早班'?'EARLY':'EVENING')===shiftKey&&!e.assigned);
      if(idx<0){
        const shiftLabel=shiftKey==='EARLY'?'早班':'晚班';
        const defStart=shiftKey==='EARLY'?'11:00':'17:00',defEnd=shiftKey==='EARLY'?'15:00':'21:00';
        entries.push({date,shift:shiftLabel,jobRole:role,start:defStart,end:defEnd,employeeName:empName,priority:false,required:false,assigned:true});
        idx=entries.length-1;
      }
      activeModalEntryIdx=idx;
      const entry=entries[idx];
      if($('cellModalTitle'))$('cellModalTitle').textContent=`${date}・${entry.jobRole} ${entry.shift}`;
      if($('cellModalHint'))$('cellModalHint').textContent=`快速修改指派人員或時段（優先顯示當天有空的人員）`;
      if($('cellModalEmp'))$('cellModalEmp').innerHTML=candidateOptionsForEntry({...entry,employeeName:entry.assigned?entry.employeeName:empName});
      if($('cellModalStart'))$('cellModalStart').value=entry.start||'11:00';
      if($('cellModalEnd'))$('cellModalEnd').value=entry.end||'15:00';
      if($('cellModalBranch'))$('cellModalBranch').innerHTML=branchOptions(entry.supportBranch||'');
      if($('cellModal'))$('cellModal').hidden=false;
    }
    function closeCellModal(){activeModalEntryIdx=-1;if($('cellModal'))$('cellModal').hidden=true}
    async function saveScheduleToServer(status){
      const msg=$('publishStatus');
      if(!currentScheduleData){if(msg){msg.className='publish-status error';msg.textContent='請先產生或載入班表'}return}
      if(msg){msg.className='publish-status';msg.textContent='儲存中…'}
      try{
        const res=await fetch(withBranch('/api/manager/published-schedule'),{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({periodFrom:$('from').value,periodTo:$('to').value,status,entries:currentScheduleData.entries})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'儲存班表失敗')}
        const saved=await res.json();
        currentScheduleOfficial=saved.status==='PUBLISHED';
        setUnsaved(false);
        $('scheduleTable').innerHTML=renderScheduleMatrix(currentScheduleData,currentAvailabilityData,$('from').value,$('to').value,currentScheduleOfficial);
        renderScheduleAnalytics(currentScheduleData);
        if(msg)msg.textContent=`${saved.status==='PUBLISHED'?'✅ 已正式發布班表（已切換為正式檢視，隱藏優先標記與休假）':'📝 已儲存為草案'} · 更新時間 ${saved.updatedAt.replace('T',' ').slice(0,16)}`;
        loadAuditLogs();
        if(managerMe?.role==='ADMIN')loadHqOverview();
      }catch(err){if(msg){msg.className='publish-status error';msg.textContent=err.message}}
    }
    async function loadSavedSchedule(silent=false){
      const url=periodQuery('/api/manager/published-schedule'),avUrl=periodQuery('/api/manager/availability');
      if(!url||!avUrl)return;
      const msg=$('publishStatus');if(!silent&&msg){msg.className='publish-status';msg.textContent='載入已存班表中…'}
      try{
        const [res,avRes]=await Promise.all([fetch(url),fetch(avUrl)]);
        if(res.status===204){
          if(silent){resetScheduleDisplay();return}
          if(msg)msg.textContent='此區間尚未儲存過班表，請先點「自動產生班表」。';
          return;
        }
        if(!res.ok)throw new Error('載入已存班表失敗');
        const saved=await res.json();
        const availability=avRes.ok?await avRes.json():[];
        const empMap=new Map();
        availability.forEach(d=>empMap.set(d.employeeName,{name:d.employeeName,jobRole:d.jobRole,priority:false}));
        saved.entries.filter(e=>e.assigned&&e.employeeName).forEach(e=>{if(!empMap.has(e.employeeName))empMap.set(e.employeeName,{name:e.employeeName,jobRole:e.jobRole,priority:e.priority})});
        currentScheduleData={requiredSlots:saved.requiredSlots,assignedRequiredSlots:saved.assignedRequiredSlots,missingRequiredSlots:saved.missingRequiredSlots,entries:saved.entries,employees:[...empMap.values()]};
        currentAvailabilityData=availability;hasGeneratedSchedule=true;
        currentScheduleOfficial=saved.status==='PUBLISHED';
        setUnsaved(false);
        setKpi('kpiRequired',String(saved.requiredSlots));setKpi('kpiAssigned',String(saved.assignedRequiredSlots));setKpi('kpiMissing',String(saved.missingRequiredSlots));
        $('scheduleSummary').innerHTML=`必要班位 ${saved.requiredSlots} 個，已安排 ${saved.assignedRequiredSlots} 個，<span class="missing-count">缺額 ${saved.missingRequiredSlots} 個</span>。`;
        $('scheduleTable').innerHTML=renderScheduleMatrix(currentScheduleData,availability,$('from').value,$('to').value,currentScheduleOfficial);
        renderScheduleAnalytics(currentScheduleData);
        if($('saveDraftSchedule'))$('saveDraftSchedule').hidden=false;
        if($('publishSchedule'))$('publishSchedule').hidden=false;
        if($('copyLineSchedule'))$('copyLineSchedule').hidden=false;
        if($('pushScheduleLineBtn'))$('pushScheduleLineBtn').hidden=false;
        if($('downloadSchedule'))$('downloadSchedule').hidden=false;
        if($('downloadDailyCheck'))$('downloadDailyCheck').hidden=false;
        if(msg)msg.textContent=`已載入${saved.status==='PUBLISHED'?'正式':'草案'}班表（更新於 ${saved.updatedAt.replace('T',' ').slice(0,16)}）`;
      }catch(err){if(!silent&&msg){msg.className='publish-status error';msg.textContent=err.message}}
    }
    async function loadLocks(){
      const body=$('locksBody');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/locks'));if(!res.ok)return;
        const locks=await res.json();
        if(!Array.isArray(locks)||!locks.length){body.innerHTML='<tr><td colspan="5" class="empty">尚無截止設定</td></tr>';return}
        body.innerHTML=locks.map(l=>`<tr><td>${escapeHtml(l.periodFrom)} ～ ${escapeHtml(l.periodTo)}</td><td>${escapeHtml(l.deadlineAt.replace('T',' '))}</td><td><span class="${l.locked?'badge-warn':'badge-ok'}">${l.locked?'🔒 已截止':'⏰ 開放中'}</span></td><td>${escapeHtml(l.note||'—')}</td><td><button type="button" class="danger-btn" data-del-lock="${l.id}">刪除</button></td></tr>`).join('');
      }catch(_){}
    }
    async function addLock(){
      const status=$('lockStatus');if(status){status.className='rules-status';status.textContent='新增中…'}
      try{
        const res=await fetch(withBranch('/api/manager/locks'),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({periodFrom:$('lockFrom').value,periodTo:$('lockTo').value,deadlineAt:$('lockDeadline').value,note:$('lockNote').value})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'新增截止鎖定失敗')}
        if(status)status.textContent='已新增填報截止設定';
        $('lockNote').value='';await loadLocks();
      }catch(err){if(status){status.className='rules-status error';status.textContent=err.message}}
    }
    async function loadSpecialDates(){
      const body=$('specialDatesBody');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/special-dates'));if(!res.ok)return;
        const list=await res.json();
        if(!Array.isArray(list)||!list.length){body.innerHTML='<tr><td colspan="5" class="empty">尚無特殊日期設定</td></tr>';return}
        const modeLabel={HOLIDAY:'🎉 國定假日（假日班位）',CLOSED:'🚫 店休日（不排班）',WEEKDAY:'💼 補班日（平日班位）'};
        const modeCls={HOLIDAY:'badge-ok',CLOSED:'badge-warn',WEEKDAY:'badge-muted'};
        const isAdmin=managerMe?.role==='ADMIN';
        body.innerHTML=list.map(d=>`<tr><td><strong>${escapeHtml(d.specialDate)}</strong></td><td><span class="${modeCls[d.dayMode]||'badge-muted'}">${modeLabel[d.dayMode]||d.dayMode}</span></td><td>${escapeHtml(d.label)}</td><td><span class="${d.global?'badge-ok':'badge-muted'}">${d.global?'全公司':'本店'}</span></td><td>${(!d.global||isAdmin)?`<button type="button" class="danger-btn" data-del-special="${d.id}">刪除</button>`:'<span class="hint">總部設定</span>'}</td></tr>`).join('');
      }catch(_){}
    }
    async function addSpecialDate(){
      const status=$('specialDateStatus');if(status){status.className='rules-status';status.textContent='新增中…'}
      try{
        const isGlobal=Boolean($('specialDateGlobal')&&$('specialDateGlobalWrap')&&!$('specialDateGlobalWrap').hidden&&$('specialDateGlobal').checked);
        const res=await fetch(withBranch('/api/manager/special-dates'),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({specialDate:$('specialDateInput').value,dayMode:$('specialDateMode').value,label:$('specialDateLabel').value.trim(),global:isGlobal})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'新增特殊日期失敗')}
        $('specialDateLabel').value='';
        if(status)status.textContent='已儲存特殊日期設定';
        await loadSpecialDates();
      }catch(err){if(status){status.className='rules-status error';status.textContent=err.message}}
    }
    async function loadInvites(){
      const body=$('invitesBody');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/invites'));if(!res.ok)return;
        const invites=await res.json();
        if(!Array.isArray(invites)||!invites.length){body.innerHTML='<tr><td colspan="5" class="empty">尚無邀請紀錄</td></tr>';return}
        const statusLabel={ACTIVE:'有效',USED:'已使用',REVOKED:'已撤銷',EXPIRED:'已過期'};
        const statusClass={ACTIVE:'badge-ok',USED:'badge-muted',REVOKED:'badge-warn',EXPIRED:'badge-warn'};
        body.innerHTML=invites.map(inv=>{
          const isShared=(inv.maxUses||1)>1;
          const usageBadge=isShared?`<span class="badge-ok">共用 ${inv.usedCount||0}/${inv.maxUses}</span>`:'';
          return `<tr><td>${escapeHtml(inv.employeeName)} <span class="${inv.targetRole==='MANAGER'?'badge-ok':'badge-muted'}">${inv.targetRole==='MANAGER'?'經理':'員工'}</span> ${usageBadge}</td><td style="display:flex;gap:6px;align-items:center;flex-wrap:wrap"><span class="code-pill">${escapeHtml(inv.inviteCode)}</span><a href="/register.html?code=${encodeURIComponent(inv.inviteCode)}" target="_blank" style="font-size:12px;color:var(--green)">註冊連結</a>${inv.status==='ACTIVE'?`<button type="button" class="secondary" style="height:28px;min-height:28px;padding:0 8px;font-size:12px" data-copy-invite="${escapeHtml(inv.inviteCode)}">複製連結</button>`:''}</td><td><span class="${statusClass[inv.status]||'badge-muted'}">${statusLabel[inv.status]||inv.status}</span>${inv.usedByUsername?'（'+escapeHtml(inv.usedByUsername)+'）':''}</td><td>${escapeHtml(inv.expiresAt.replace('T',' ').slice(0,16))}</td><td style="display:flex;gap:6px">${inv.status==='ACTIVE'?`<button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-revoke-invite="${inv.id}">撤銷</button>`:''}<button type="button" class="danger-btn" data-del-invite="${inv.id}">刪除</button></td></tr>`;
        }).join('');
      }catch(_){}
    }
    async function loadUsers(){
      const body=$('usersBody');if(!body)return;
      try{
        const res=await fetch(withBranch('/api/manager/users'));if(!res.ok)return;
        const users=await res.json();
        if(!Array.isArray(users)||!users.length){body.innerHTML='<tr><td colspan="5" class="empty">尚無帳號</td></tr>';return}
        const roleLabel=r=>r==='ADMIN'?'總部':(r==='MANAGER'?'經理':'員工');
        const isAdmin=managerMe?.role==='ADMIN';
        body.innerHTML=users.map(u=>{
          const canManage=u.role==='EMPLOYEE'||(isAdmin&&u.role==='MANAGER');
          const isSelf=managerMe&&u.username===managerMe.username;
          const transferHtml=isAdmin&&u.role!=='ADMIN'&&branchList.length>1
            ?`<select class="user-branch-select" aria-label="所屬分店" style="height:34px;font-size:12px">${branchList.map(b=>`<option value="${b.id}" ${b.id===u.branchId?'selected':''}>${escapeHtml(b.name)}</option>`).join('')}</select><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-transfer-user="${u.id}">調店</button>`:'';
          const roleHtml=isAdmin&&!isSelf
            ?`<select class="user-role-select" aria-label="調整角色" style="height:34px;font-size:12px"><option value="EMPLOYEE" ${u.role==='EMPLOYEE'?'selected':''}>員工</option><option value="MANAGER" ${u.role==='MANAGER'?'selected':''}>經理</option><option value="ADMIN" ${u.role==='ADMIN'?'selected':''}>總部</option></select><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-role-user="${u.id}">改角色</button>`:'';
          const rosterHtml=isAdmin
            ?`<input type="text" class="user-roster-input" maxlength="100" value="${escapeHtml(u.rosterName||'')}" placeholder="班表稱謂(選填)" aria-label="班表稱謂" style="width:120px"><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-roster-user="${u.id}">存稱謂</button>`:(u.rosterName?` <span class="badge-ok">班表：${escapeHtml(u.rosterName)}</span>`:'');
          return `<tr data-uid="${u.id}"><td style="display:flex;gap:6px;flex-wrap:wrap;align-items:center"><input type="text" class="user-name-input" maxlength="100" value="${escapeHtml(u.displayName)}" aria-label="員工姓名" style="width:115px">${rosterHtml}</td><td>${escapeHtml(u.username)}${u.active?'':' <span class="badge-warn">已停用</span>'}</td><td><span class="${u.role==='ADMIN'||u.role==='MANAGER'?'badge-ok':'badge-muted'}">${roleLabel(u.role)}</span></td><td>${escapeHtml(u.createdAt.replace('T',' ').slice(0,16))}</td><td style="display:flex;gap:6px;flex-wrap:wrap;align-items:center"><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-rename-user="${u.id}">儲存姓名</button>${roleHtml}${transferHtml}${canManage?`<button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-toggle-active="${u.id}" data-next-active="${!u.active}">${u.active?'停用':'啟用'}</button><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-reset-pwd="${u.id}">重設密碼</button><button type="button" class="danger-btn" data-del-user="${u.id}" data-del-name="${escapeHtml(u.displayName)}">刪除帳號</button>`:''}</td></tr>`;
        }).join('');
      }catch(_){}
    }
    async function createUserDirect(){
      const status=$('directUserStatus');if(status){status.className='rules-status';status.textContent='建立帳號中…'}
      try{
        const payload={
          displayName:$('newUserDisplayName').value.trim(),
          rosterName:$('newUserRosterName')?$('newUserRosterName').value.trim():'',
          username:$('newUserUsername').value.trim(),
          password:$('newUserPassword').value,
          role:$('newUserRole').value
        };
        const res=await fetch(withBranch('/api/manager/users'),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify(payload)});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'建立帳號失敗')}
        const created=await res.json();
        $('newUserDisplayName').value='';if($('newUserRosterName'))$('newUserRosterName').value='';$('newUserUsername').value='';$('newUserPassword').value='';
        const roleLabel=created.role==='ADMIN'?'總部管理員':(created.role==='MANAGER'?'分店經理':'員工');
        const rosterTip=created.rosterName?`（班表顯示：${created.rosterName}）`:'';
        if(status)status.textContent=`已建立${roleLabel}帳號：${created.displayName}${rosterTip}（登入帳號：${created.username}）`;
        await loadUsers();
      }catch(err){if(status){status.className='rules-status error';status.textContent=err.message}}
    }
    async function createInvite(){
      const status=$('inviteStatus');if(status){status.className='rules-status';status.textContent='產生邀請碼中…'}
      try{
        const targetRole=($('inviteTargetRole')&&$('inviteRoleWrap')&&!$('inviteRoleWrap').hidden)?$('inviteTargetRole').value:'EMPLOYEE';
        const maxUses=Math.max(1,Math.min(500,Number($('inviteMaxUses')?.value)||1));
        const res=await fetch(withBranch('/api/manager/invites'),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({employeeName:$('inviteEmployeeName').value.trim(),validDays:Number($('inviteValidDays').value)||7,targetRole,maxUses})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'產生邀請碼失敗')}
        const created=await res.json();
        $('inviteEmployeeName').value='';if($('inviteMaxUses'))$('inviteMaxUses').value='1';
        const useLabel=created.maxUses>1?`（共用 ${created.maxUses} 次）`:'';
        if(status)status.textContent=`已為 ${created.employeeName}（${created.targetRole==='MANAGER'?'分店經理':'員工'}）${useLabel}產生邀請碼：${created.inviteCode}`;
        await loadInvites();
      }catch(err){if(status){status.className='rules-status error';status.textContent=err.message}}
    }
    async function generateSchedule(){
      const url=periodQuery('/api/manager/schedule'),availabilityUrl=periodQuery('/api/manager/availability');if(!url||!availabilityUrl)return;
      const from=$('from').value,to=$('to').value;$('error').textContent='';$('scheduleSummary').textContent='正在依員工填報與優先標記產生班表…';$('scheduleTable').innerHTML='';$('downloadSchedule').hidden=true;if($('downloadDailyCheck'))$('downloadDailyCheck').hidden=true;
      if($('saveDraftSchedule'))$('saveDraftSchedule').hidden=true;if($('publishSchedule'))$('publishSchedule').hidden=true;
      try{
        const [response,availabilityResponse]=await Promise.all([fetch(url),fetch(availabilityUrl)]);
        if(!response.ok)throw new Error('自動排班失敗');if(!availabilityResponse.ok)throw new Error('讀取休假回報失敗，請重新產生班表');
        const [data,availability]=await Promise.all([response.json(),availabilityResponse.json()]);
        hasGeneratedSchedule=true;currentScheduleData=data;currentAvailabilityData=availability;currentScheduleOfficial=false;setUnsaved(false);
        setKpi('kpiRequired',String(data.requiredSlots));
        setKpi('kpiAssigned',String(data.assignedRequiredSlots));
        setKpi('kpiMissing',String(data.missingRequiredSlots));
        $('scheduleSummary').innerHTML=`必要班位 ${data.requiredSlots} 個，已安排 ${data.assignedRequiredSlots} 個，<span class="missing-count">缺額 ${data.missingRequiredSlots} 個</span>。點擊任一格可微調，確認後按「正式發布班表」。`;
        $('scheduleTable').innerHTML=renderScheduleMatrix(data,availability,from,to,false);
        renderScheduleAnalytics(data);
        $('downloadSchedule').hidden=false;if($('downloadDailyCheck'))$('downloadDailyCheck').hidden=false;
        if($('copyLineSchedule'))$('copyLineSchedule').hidden=false;
        if($('pushScheduleLineBtn'))$('pushScheduleLineBtn').hidden=false;
        if($('saveDraftSchedule'))$('saveDraftSchedule').hidden=false;if($('publishSchedule'))$('publishSchedule').hidden=false;
      }catch(error){$('scheduleSummary').textContent='';$('error').textContent=error.message}
    }

    function setHalfMonthPeriod(offset){
      if(!confirmDiscardUnsaved())return;
      const now=new Date();
      const idx=(now.getFullYear()*12+now.getMonth())*2+(now.getDate()<=15?0:1)+offset;
      const mTotal=Math.floor(idx/2),secondHalf=((idx%2)+2)%2===1;
      const y=Math.floor(mTotal/12),m=((mTotal%12)+12)%12;
      const s=secondHalf?16:1,e=secondHalf?new Date(y,m+1,0).getDate():15;
      $('from').value=iso(new Date(y,m,s));$('to').value=iso(new Date(y,m,e));
      [['periodPrevHalf',-1],['periodCurrHalf',0],['periodNextHalf',1]].forEach(([id,v])=>{const b=$(id);if(b&&b.classList)b.classList.toggle('active',v===offset)});
      load();loadSavedSchedule(true);
    }
    if($('periodPrevHalf'))$('periodPrevHalf').onclick=()=>setHalfMonthPeriod(-1);
    if($('periodCurrHalf'))$('periodCurrHalf').onclick=()=>setHalfMonthPeriod(0);
    if($('periodNextHalf'))$('periodNextHalf').onclick=()=>setHalfMonthPeriod(1);
    $('periodForm').onsubmit=e=>{e.preventDefault();if(!confirmDiscardUnsaved())return;load();loadSavedSchedule(true)};
    $('listEmployees').onclick=loadEmployees;
    $('generateSchedule').onclick=generateSchedule;
    $('downloadSchedule').onclick=()=>{const url=periodQuery('/api/manager/published-schedule.xlsx');if(url)window.location.href=url};
    if($('downloadDailyCheck'))$('downloadDailyCheck').onclick=()=>{const url=periodQuery('/api/manager/daily-check.xlsx');if(url)window.location.href=url};
    if($('export'))$('export').onclick=()=>{const url=periodQuery('/api/manager/export.xlsx');if(url)window.location.href=url};
    $('ruleTabWeekday').onclick=()=>setRuleFilter('WEEKDAY',null);
    $('ruleTabWeekend').onclick=()=>setRuleFilter('WEEKEND',null);
    $('ruleRoleAll').onclick=()=>setRuleFilter(null,'ALL');
    $('ruleRoleInner').onclick=()=>setRuleFilter(null,'內場');
    $('ruleRoleOuter').onclick=()=>setRuleFilter(null,'外場');
    $('addShiftRule').onclick=()=>{
      shiftRules.push({id:null,dayType:ruleDayFilter,shiftLabel:'早班',jobRole:ruleRoleFilter==='ALL'?'內場':ruleRoleFilter,start:'11:00',end:'15:00',altStart:null,altEnd:null,headcount:1,required:true});
      renderShiftRules();
    };
    $('saveShiftRules').onclick=saveShiftRules;
    $('resetShiftRules').onclick=resetShiftRules;
    if($('shiftRulesBody').addEventListener){
      $('shiftRulesBody').addEventListener('change',syncRuleChange);
      $('shiftRulesBody').addEventListener('click',syncRuleChange);
    }
    if($('scheduleTable')&&$('scheduleTable').addEventListener){
      $('scheduleTable').addEventListener('click',e=>{
        const td=e.target&&e.target.closest&&e.target.closest('td[data-cell-date]');
        if(!td)return;
        const th=td.parentElement&&td.parentElement.querySelector&&td.parentElement.querySelector('th.employee');
        const empName=th?th.textContent.replace(/ ★$/,''):'';
        openCellModal(td.getAttribute('data-cell-date'),td.getAttribute('data-cell-role'),td.getAttribute('data-cell-shift'),empName);
      });
    }
    if($('cellModalCancel'))$('cellModalCancel').onclick=closeCellModal;
    if($('cellModal'))$('cellModal').onclick=e=>{if(e.target===$('cellModal'))closeCellModal()};
    if($('cellModalClear'))$('cellModalClear').onclick=()=>{
      if(activeModalEntryIdx>=0&&currentScheduleData){
        const entry=currentScheduleData.entries[activeModalEntryIdx];
        entry.employeeName='';entry.assigned=false;entry.supportBranch=null;
        refreshAfterEdit();
      }
      closeCellModal();
    };
    if($('cellModalSave'))$('cellModalSave').onclick=()=>{
      if(activeModalEntryIdx>=0&&currentScheduleData){
        const entry=currentScheduleData.entries[activeModalEntryIdx];
        const name=$('cellModalEmp').value.trim();
        entry.employeeName=name;entry.assigned=Boolean(name);
        if($('cellModalStart').value)entry.start=$('cellModalStart').value;
        if($('cellModalEnd').value)entry.end=$('cellModalEnd').value;
        if($('cellModalBranch'))entry.supportBranch=$('cellModalBranch').value||null;
        if(name&&!(currentScheduleData.employees||[]).some(e=>e.name===name)){
          currentScheduleData.employees.push({name,jobRole:entry.jobRole,priority:false});
        }
        refreshAfterEdit();
      }
      closeCellModal();
    };
    if($('loadSavedSchedule'))$('loadSavedSchedule').onclick=loadSavedSchedule;
    if($('saveDraftSchedule'))$('saveDraftSchedule').onclick=()=>saveScheduleToServer('DRAFT');
    if($('publishSchedule'))$('publishSchedule').onclick=()=>saveScheduleToServer('PUBLISHED');
    if($('lockFrom'))$('lockFrom').value=$('from').value;
    if($('lockTo'))$('lockTo').value=$('to').value;
    if($('addLockBtn'))$('addLockBtn').onclick=addLock;
    if($('addSpecialDateBtn'))$('addSpecialDateBtn').onclick=addSpecialDate;
    if($('specialDatesBody')&&$('specialDatesBody').addEventListener){
      $('specialDatesBody').addEventListener('click',async e=>{
        const id=e.target&&e.target.getAttribute&&e.target.getAttribute('data-del-special');
        if(!id)return;
        await fetch(withBranch(`/api/manager/special-dates/${encodeURIComponent(id)}`),{method:'DELETE',headers:csrfHeaders()});
        await loadSpecialDates();
      });
    }
    if($('addBranchBtn'))$('addBranchBtn').onclick=addBranch;
    if($('branchesBody')&&$('branchesBody').addEventListener){
      $('branchesBody').addEventListener('click',async e=>{
        const renameId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-rename-branch');
        if(renameId){
          const row=e.target.closest&&e.target.closest('tr');
          const input=row&&row.querySelector&&row.querySelector('.branch-name-input');
          const status=$('branchStatus');if(status){status.className='rules-status';status.textContent='更新中…'}
          const res=await fetch(`/api/manager/branches/${encodeURIComponent(renameId)}`,{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({name:input?input.value.trim():''})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'更新失敗'}return}
          if(status)status.textContent='已更新分店名稱';
          await loadBranches();
          return;
        }
        const saveLineId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-save-line');
        if(saveLineId){
          const row=e.target.closest&&e.target.closest('tr');
          const input=row&&row.querySelector&&row.querySelector('.branch-line-input');
          const status=$('branchStatus');if(status){status.className='rules-status';status.textContent='儲存 LINE 綁定中…'}
          const res=await fetch(`/api/manager/branches/${encodeURIComponent(saveLineId)}/line-target`,{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({lineTargetId:input?input.value.trim():''})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'綁定失敗'}return}
          if(status)status.textContent='✅ 已更新分店 LINE 群組綁定';
          await loadBranches();
          return;
        }
        const testLineId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-test-line');
        if(testLineId){
          const status=$('branchStatus');if(status){status.className='rules-status';status.textContent='發送測試推播中…'}
          const res=await fetch(`/api/manager/line/test?branchId=${encodeURIComponent(testLineId)}`,{method:'POST',headers:csrfHeaders()});
          const b=await res.json().catch(()=>({}));
          if(!res.ok){if(status){status.className='rules-status error';status.textContent=b.message||'測試推播失敗'}return}
          if(status)status.textContent='✅ '+(b.message||'已發送測試訊息');
          return;
        }
        const delId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-del-branch');
        if(delId){
          await fetch(`/api/manager/branches/${encodeURIComponent(delId)}`,{method:'DELETE',headers:csrfHeaders()});
          await loadBranches();
        }
      });
    }
    if($('locksBody')&&$('locksBody').addEventListener){
      $('locksBody').addEventListener('click',async e=>{
        const id=e.target&&e.target.getAttribute&&e.target.getAttribute('data-del-lock');
        if(!id)return;
        await fetch(withBranch(`/api/manager/locks/${encodeURIComponent(id)}`),{method:'DELETE',headers:csrfHeaders()});
        await loadLocks();
      });
    }
    if($('managerLogoutBtn'))$('managerLogoutBtn').onclick=async()=>{await fetch('/api/auth/logout',{method:'POST',headers:csrfHeaders()});location.href='/login.html'};
    if($('managerPwdBtn'))$('managerPwdBtn').onclick=()=>{if($('mgrPwdStatus')){$('mgrPwdStatus').textContent='';$('mgrPwdStatus').className='rules-status'}$('mgrCurPwd').value='';$('mgrNewPwd').value='';$('mgrConfirmPwd').value='';$('managerPwdModal').hidden=false};
    if($('mgrPwdCancel'))$('mgrPwdCancel').onclick=()=>$('managerPwdModal').hidden=true;
    if($('mgrPwdSave'))$('mgrPwdSave').onclick=async()=>{
      const st=$('mgrPwdStatus');st.className='rules-status';st.textContent='';
      if($('mgrNewPwd').value!==$('mgrConfirmPwd').value){st.className='rules-status error';st.textContent='兩次輸入的新密碼不一致';return}
      st.textContent='更新中…';
      try{
        const res=await fetch('/api/auth/change-password',{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({currentPassword:$('mgrCurPwd').value,newPassword:$('mgrNewPwd').value})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'修改密碼失敗')}
        st.textContent='密碼已更新！';
        setTimeout(()=>{$('managerPwdModal').hidden=true},900);
      }catch(err){st.className='rules-status error';st.textContent=err.message}
    };
    if($('createUserDirectBtn'))$('createUserDirectBtn').onclick=createUserDirect;
    if($('createInviteBtn'))$('createInviteBtn').onclick=createInvite;
    if($('invitesBody')&&$('invitesBody').addEventListener){
      $('invitesBody').addEventListener('click',async e=>{
        const copyCode=e.target&&e.target.getAttribute&&e.target.getAttribute('data-copy-invite');
        if(copyCode){
          const origin=(typeof location!=='undefined'&&location.origin)?location.origin:'';
          const url=`${origin}/register.html?code=${encodeURIComponent(copyCode)}`;
          const st=$('inviteStatus');
          copyTextToClipboard(url).then(()=>{if(st){st.className='rules-status';st.textContent=`✅ 已複製註冊連結（${copyCode}），可直接貼給員工！`}}).catch(()=>{});
          return;
        }
        const revokeId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-revoke-invite');
        if(revokeId){
          await fetch(withBranch(`/api/manager/invites/${encodeURIComponent(revokeId)}/revoke`),{method:'POST',headers:csrfHeaders()});
          await loadInvites();
          return;
        }
        const delId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-del-invite');
        if(delId){
          await fetch(withBranch(`/api/manager/invites/${encodeURIComponent(delId)}`),{method:'DELETE',headers:csrfHeaders()});
          await loadInvites();
        }
      });
    }
    if($('usersBody')&&$('usersBody').addEventListener){
      $('usersBody').addEventListener('click',async e=>{
        const renameId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-rename-user');
        if(renameId){
          const row=e.target.closest&&e.target.closest('tr');
          const input=row&&row.querySelector&&row.querySelector('.user-name-input');
          const newName=input?input.value.trim():'';
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='更新姓名中…'}
          const res=await fetch(withBranch(`/api/manager/users/${encodeURIComponent(renameId)}/name`),{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({displayName:newName})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'修改姓名失敗'}return}
          const updated=await res.json();
          if(status)status.textContent=`已將帳號 ${updated.username} 的姓名修改為「${updated.displayName}」（歷史回報與班表已同步）`;
          await Promise.all([loadUsers(),loadInvites(),load()]);
          return;
        }
        const rosterId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-roster-user');
        if(rosterId){
          const row=e.target.closest&&e.target.closest('tr');
          const input=row&&row.querySelector&&row.querySelector('.user-roster-input');
          const newRoster=input?input.value.trim():'';
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='更新班表稱謂中…'}
          const res=await fetch(`/api/manager/users/${encodeURIComponent(rosterId)}/roster-name`,{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({rosterName:newRoster})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'更新稱謂失敗'}return}
          const updated=await res.json();
          if(status)status.textContent=updated.rosterName?`已設定 ${updated.displayName} 的班表顯示名稱為「${updated.rosterName}」`:`已清除 ${updated.displayName} 的班表稱謂（恢復顯示本名）`;
          await Promise.all([loadUsers(),load()]);
          return;
        }
        const roleId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-role-user');
        if(roleId){
          const row=e.target.closest&&e.target.closest('tr');
          const sel=row&&row.querySelector&&row.querySelector('.user-role-select');
          const targetRole=sel?sel.value:'EMPLOYEE';
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='調整角色中…'}
          const res=await fetch(withBranch(`/api/manager/users/${encodeURIComponent(roleId)}/role`),{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({role:targetRole,branchId:currentBranchId})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'調整角色失敗'}return}
          if(status)status.textContent='已完成角色調整';
          await Promise.all([loadUsers(),loadMissingReporters()]);
          if(managerMe?.role==='ADMIN')loadHqOverview();
          return;
        }
        const resetId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-reset-pwd');
        if(resetId){
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='重設密碼中…'}
          const res=await fetch(withBranch(`/api/manager/users/${encodeURIComponent(resetId)}/reset-password`),{method:'POST',headers:csrfHeaders()});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'重設密碼失敗'}return}
          const info=await res.json();
          if(status)status.textContent=`已重設 ${info.displayName}（${info.username}）的密碼，新臨時密碼：${info.temporaryPassword}（請轉交員工登入後自行修改）`;
          return;
        }
        const transferId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-transfer-user');
        if(transferId){
          const row=e.target.closest&&e.target.closest('tr');
          const sel=row&&row.querySelector&&row.querySelector('.user-branch-select');
          const targetBranchId=sel?Number(sel.value):null;
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='調店處理中…'}
          const res=await fetch(`/api/manager/users/${encodeURIComponent(transferId)}/branch`,{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({branchId:targetBranchId})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'調店失敗'}return}
          if(status)status.textContent='已完成人員調店';
          await Promise.all([loadUsers(),loadMissingReporters()]);
          if(managerMe?.role==='ADMIN')loadHqOverview();
          return;
        }
        const toggleId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-toggle-active');
        if(toggleId){
          const nextActive=e.target.getAttribute('data-next-active')==='true';
          const status=$('userStatus');if(status){status.className='rules-status';status.textContent='更新帳號狀態中…'}
          const res=await fetch(withBranch(`/api/manager/users/${encodeURIComponent(toggleId)}/active`),{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({active:nextActive})});
          if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'更新狀態失敗'}return}
          if(status)status.textContent=nextActive?'已重新啟用帳號':'已停用帳號（將無法登入，歷史紀錄保留）';
          await Promise.all([loadUsers(),loadMissingReporters()]);
          return;
        }
        const delUserId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-del-user');
        if(!delUserId)return;
        const name=e.target.getAttribute('data-del-name')||'';
        const status=$('userStatus');if(status){status.className='rules-status';status.textContent='刪除中…'}
        const res=await fetch(withBranch(`/api/manager/users/${encodeURIComponent(delUserId)}`),{method:'DELETE',headers:csrfHeaders()});
        if(!res.ok){const b=await res.json().catch(()=>({}));if(status){status.className='rules-status error';status.textContent=b.message||'刪除失敗'}return}
        if(status)status.textContent=`已刪除員工帳號：${name}`;
        await loadUsers();
      });
    }
    if($('copyLineSchedule'))$('copyLineSchedule').onclick=copyLineScheduleText;
    if($('copyMissingBtn'))$('copyMissingBtn').onclick=()=>{
      const st=$('missingCopyStatus');
      if(!lastMissingReporters.length)return;
      const text=`提醒以下同事尚未填寫 ${$('from').value}～${$('to').value} 可排班時間，請儘速登入系統回報：\n${lastMissingReporters.map(n=>'・'+n).join('\n')}`;
      copyTextToClipboard(text).then(()=>{if(st){st.className='rules-status';st.textContent='✅ 已複製催填訊息，可直接貼到 LINE 群組！'}}).catch(()=>{});
    };
    if($('refreshHqBtn'))$('refreshHqBtn').onclick=loadHqOverview;
    if($('hqOverviewBody')&&$('hqOverviewBody').addEventListener){
      $('hqOverviewBody').addEventListener('click',async e=>{
        const bid=e.target&&e.target.getAttribute&&e.target.getAttribute('data-jump-branch');
        if(!bid)return;
        if($('branchSelect')){$('branchSelect').value=bid;await $('branchSelect').onchange()}
        switchManagerTab('schedule');
      });
    }
    if($('shiftRequestsBody')&&$('shiftRequestsBody').addEventListener){
      $('shiftRequestsBody').addEventListener('click',async e=>{
        const approveId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-approve-req');
        const rejectId=e.target&&e.target.getAttribute&&e.target.getAttribute('data-reject-req');
        const id=approveId||rejectId;if(!id)return;
        const st=$('shiftReqStatus');if(st){st.className='rules-status';st.textContent='處理中…'}
        const res=await fetch(withBranch(`/api/manager/shift-requests/${encodeURIComponent(id)}/${approveId?'approve':'reject'}`),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({note:''})});
        if(!res.ok){const b=await res.json().catch(()=>({}));if(st){st.className='rules-status error';st.textContent=b.message||'審核失敗'}return}
        if(st)st.textContent=approveId?'✅ 已核准並同步更新已發布班表！':'已駁回申請';
        await Promise.all([loadShiftRequests(),loadAuditLogs()]);
        if(approveId&&hasGeneratedSchedule)await loadSavedSchedule();
        if(managerMe?.role==='ADMIN')loadHqOverview();
      });
    }
    async function loadLineConfig(){
      if(managerMe?.role!=='ADMIN')return;
      const badge=$('lineTokenBadge'),groups=$('lineDetectedGroups');
      try{
        const res=await fetch('/api/manager/line/config');if(!res.ok)return;
        const cfg=await res.json();
        if(badge){badge.textContent=cfg.configured?`已設定（${cfg.maskedToken}）`:'未設定';badge.className=cfg.configured?'badge-ok':'badge-muted'}
        if(groups){
          const list=Array.isArray(cfg.recentGroups)?cfg.recentGroups:[];
          groups.innerHTML=list.length?list.map(g=>`<span class="code-pill" title="偵測於 ${escapeHtml(g.detectedAt)}">${escapeHtml(g.sourceType)}：${escapeHtml(g.groupId)}</span>`).join(''):'<span class="hint">尚無偵測到的群組 ID</span>';
        }
      }catch(_){}
    }
    async function loadAttendanceReconciliation(){
      const sumBody=$('attSummaryBody'),recBody=$('attRecordsBody');
      if(!sumBody||!recBody)return;
      const url=periodQuery('/api/manager/attendance/reconciliation');if(!url)return;
      try{
        const res=await fetch(url);if(!res.ok)return;
        const report=await res.json();
        const fmtH=m=>(m/60).toFixed(1).replace(/\.0$/,'')+'h';
        const summaries=Array.isArray(report.summaries)?report.summaries:[];
        sumBody.innerHTML=summaries.length?summaries.map(s=>`<tr><td><strong>${escapeHtml(s.employeeName)}</strong></td><td>${s.scheduledDays} 天 / ${fmtH(s.scheduledMinutes)}</td><td>${s.actualDays} 天 / ${fmtH(s.actualMinutes)}</td><td><span class="${s.diffMinutes<0?'badge-warn':'badge-ok'}">${s.diffMinutes>=0?'+':''}${fmtH(s.diffMinutes)}</span></td><td>平 ${fmtH(s.weekdayActualMinutes)} / 假 ${fmtH(s.holidayActualMinutes)}</td><td>${fmtH(s.supportMinutes)}</td><td><span class="${s.openClockCount?'badge-warn':'badge-ok'}">${s.openClockCount} 筆</span></td></tr>`).join(''):'<tr><td colspan="7" class="empty">此區間尚無排班或打卡資料</td></tr>';
        const recs=Array.isArray(report.records)?report.records:[];
        recBody.innerHTML=recs.length?recs.map(r=>`<tr data-att-id="${r.id}"><td><strong>${escapeHtml(r.employeeName)}</strong>${r.adjustedBy?`<div class="hint">修正：${escapeHtml(r.adjustedBy)}</div>`:''}</td><td><input type="datetime-local" class="att-in" value="${escapeHtml((r.clockIn||'').slice(0,16))}" style="width:175px"></td><td><input type="datetime-local" class="att-out" value="${escapeHtml((r.clockOut||'').slice(0,16))}" style="width:175px"></td><td>${r.workedMinutes!=null?fmtH(r.workedMinutes):'<span class="badge-warn">未打下班卡</span>'}</td><td><input type="text" class="att-note" maxlength="255" value="${escapeHtml(r.note||'')}" style="width:150px"></td><td><button type="button" class="secondary" style="height:34px;min-height:34px;padding:0 10px;font-size:13px" data-save-att="${r.id}">儲存修正</button></td></tr>`).join(''):'<tr><td colspan="6" class="empty">此區間尚無打卡紀錄</td></tr>';
      }catch(_){}
    }
    if($('importTwHolidaysBtn'))$('importTwHolidaysBtn').onclick=async()=>{
      const st=$('specialDateStatus');if(st){st.className='rules-status';st.textContent='連線匯入台灣國定假日中…'}
      try{
        const y=Number($('twHolidayYear')?.value)||new Date().getFullYear();
        const res=await fetch(`/api/manager/special-dates/import-tw?year=${encodeURIComponent(y)}`,{method:'POST',headers:csrfHeaders()});
        const b=await res.json().catch(()=>({}));
        if(!res.ok)throw new Error(b.message||'匯入失敗');
        if(st)st.textContent=`✅ 已匯入 ${b.year} 年台灣行事曆：國定假日 ${b.holidays} 天、補班日 ${b.makeupWorkdays} 天！`;
        await loadSpecialDates();
      }catch(err){if(st){st.className='rules-status error';st.textContent=err.message}}
    };
    if($('saveLineTokenBtn'))$('saveLineTokenBtn').onclick=async()=>{
      const st=$('lineConfigStatus');if(st){st.className='rules-status';st.textContent='儲存中…'}
      try{
        const res=await fetch('/api/manager/line/token',{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({token:$('lineTokenInput').value.trim()})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'儲存失敗')}
        $('lineTokenInput').value='';
        if(st)st.textContent='✅ 已儲存 LINE Channel Access Token';
        await loadLineConfig();
      }catch(err){if(st){st.className='rules-status error';st.textContent=err.message}}
    };
    if($('pushMissingLineBtn'))$('pushMissingLineBtn').onclick=async()=>{
      const st=$('missingCopyStatus');if(st){st.className='rules-status';st.textContent='推播至 LINE 群組中…'}
      const url=periodQuery('/api/manager/line/push-missing');if(!url)return;
      try{
        const res=await fetch(url,{method:'POST',headers:csrfHeaders()});
        const b=await res.json().catch(()=>({}));
        if(!res.ok)throw new Error(b.message||'LINE 推播失敗');
        if(st)st.textContent='✅ '+(b.message||'已推播至 LINE 群組');
      }catch(err){if(st){st.className='rules-status error';st.textContent=err.message}}
    };
    if($('pushScheduleLineBtn'))$('pushScheduleLineBtn').onclick=async()=>{
      const st=$('publishStatus');if(st){st.className='publish-status';st.textContent='推播班表至 LINE 群組中…'}
      const url=periodQuery('/api/manager/line/push-schedule');if(!url)return;
      try{
        const res=await fetch(url,{method:'POST',headers:csrfHeaders()});
        const b=await res.json().catch(()=>({}));
        if(!res.ok)throw new Error(b.message||'LINE 推播失敗');
        if(st)st.textContent='✅ '+(b.message||'已推播班表至 LINE 群組');
      }catch(err){if(st){st.className='publish-status error';st.textContent=err.message}}
    };
    if($('refreshAttendanceBtn'))$('refreshAttendanceBtn').onclick=loadAttendanceReconciliation;
    if($('downloadReconciliationBtn'))$('downloadReconciliationBtn').onclick=()=>{const url=periodQuery('/api/manager/attendance/reconciliation.xlsx');if(url)window.location.href=url};
    if($('addManualAttBtn'))$('addManualAttBtn').onclick=async()=>{
      const st=$('attStatus');if(st){st.className='rules-status';st.textContent='補登打卡中…'}
      try{
        const res=await fetch(withBranch('/api/manager/attendance/manual'),{method:'POST',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({employeeName:$('manualAttEmp').value.trim(),clockIn:$('manualAttIn').value,clockOut:$('manualAttOut').value||null,note:$('manualAttNote').value.trim()})});
        if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'補登失敗')}
        $('manualAttEmp').value='';$('manualAttNote').value='';
        if(st)st.textContent='✅ 已補登打卡紀錄';
        await loadAttendanceReconciliation();
      }catch(err){if(st){st.className='rules-status error';st.textContent=err.message}}
    };
    if($('attRecordsBody')&&$('attRecordsBody').addEventListener){
      $('attRecordsBody').addEventListener('click',async e=>{
        const id=e.target&&e.target.getAttribute&&e.target.getAttribute('data-save-att');
        if(!id)return;
        const row=e.target.closest&&e.target.closest('tr');
        const st=$('attStatus');if(st){st.className='rules-status';st.textContent='儲存修正中…'}
        try{
          const res=await fetch(`/api/manager/attendance/${encodeURIComponent(id)}`,{method:'PUT',headers:csrfHeaders({'Content-Type':'application/json'}),body:JSON.stringify({clockIn:row.querySelector('.att-in').value,clockOut:row.querySelector('.att-out').value||null,note:row.querySelector('.att-note').value.trim()})});
          if(!res.ok){const b=await res.json().catch(()=>({}));throw new Error(b.message||'修正失敗')}
          if(st)st.textContent='✅ 已儲存打卡修正';
          await loadAttendanceReconciliation();
        }catch(err){if(st){st.className='rules-status error';st.textContent=err.message}}
      });
    }
    function switchManagerTab(name){
      const tabs=[['hq','tabHq','paneHq'],['schedule','tabSchedule','paneSchedule'],['attendance','tabAttendance','paneAttendance'],['reports','tabReports','paneReports'],['rules','tabRules','paneRules'],['accounts','tabAccounts','paneAccounts']];
      tabs.forEach(([key,btnId,paneId])=>{
        const btn=$(btnId),pane=$(paneId),on=key===name;
        if(btn&&btn.classList){btn.classList.toggle('active',on);btn.setAttribute&&btn.setAttribute('aria-selected',String(on))}
        if(pane)pane.hidden=!on;
      });
      if($('periodCard'))$('periodCard').hidden=!(name==='hq'||name==='schedule'||name==='attendance'||name==='reports');
    }
    if($('tabHq'))$('tabHq').onclick=()=>{switchManagerTab('hq');loadHqOverview()};
    if($('tabSchedule'))$('tabSchedule').onclick=()=>switchManagerTab('schedule');
    if($('tabAttendance'))$('tabAttendance').onclick=()=>{switchManagerTab('attendance');loadAttendanceReconciliation()};
    if($('tabReports'))$('tabReports').onclick=()=>switchManagerTab('reports');
    if($('tabRules'))$('tabRules').onclick=()=>{switchManagerTab('rules');loadLineConfig()};
    if($('tabAccounts'))$('tabAccounts').onclick=()=>switchManagerTab('accounts');
    if($('branchSelect'))$('branchSelect').onchange=async()=>{
      const nextId=Number($('branchSelect').value)||null;
      if(nextId!==activeBranchId&&!confirmDiscardUnsaved()){$('branchSelect').value=String(activeBranchId||'');return}
      activeBranchId=nextId;
      if(typeof localStorage!=='undefined'&&activeBranchId){try{localStorage.setItem('roster_v002_active_branch',String(activeBranchId))}catch(_){}}
      resetScheduleDisplay();
      if($('employeeList'))$('employeeList').innerHTML='';
      await Promise.all([load(),loadSavedSchedule(true),loadAttendanceReconciliation(),loadShiftRules(),loadLocks(),loadSpecialDates(),loadInvites(),loadUsers(),loadShiftRequests(),loadAuditLogs()]);
    };
    async function initManagerWorkspace(){
      if(typeof fetch!=='function')return;
      try{
        const meRes=await fetch('/api/auth/me');
        if(meRes.ok){
          managerMe=await meRes.json();
          if(!managerMe.authenticated){location.replace('/login.html');return}
        }
      }catch(_){}
      await loadBranches();
      const isAdmin=managerMe?.role==='ADMIN';
      if(isAdmin){
        syncBranchSelector();
        if($('tabHq'))$('tabHq').hidden=false;
        if($('directCreateUserSection'))$('directCreateUserSection').hidden=false;
        if($('inviteRoleWrap'))$('inviteRoleWrap').hidden=false;
        if($('branchesSection'))$('branchesSection').hidden=false;
        if($('specialDateGlobalWrap'))$('specialDateGlobalWrap').hidden=false;
        if($('twHolidayImportBar'))$('twHolidayImportBar').hidden=false;
        if($('lineConfigSection'))$('lineConfigSection').hidden=false;
      }else{
        activeBranchId=managerMe?.branchId??(branchList[0]?.id||null);
        const badge=$('branchBadge');
        if(badge&&managerMe?.branchName){badge.textContent=`🏪 ${managerMe.branchName}`;badge.hidden=false}
        if($('tabHq'))$('tabHq').hidden=true;
        if($('directCreateUserSection'))$('directCreateUserSection').hidden=true;
        if($('inviteRoleWrap'))$('inviteRoleWrap').hidden=true;
        if($('branchesSection'))$('branchesSection').hidden=true;
        if($('specialDateGlobalWrap'))$('specialDateGlobalWrap').hidden=true;
        if($('twHolidayImportBar'))$('twHolidayImportBar').hidden=true;
        if($('lineConfigSection'))$('lineConfigSection').hidden=true;
      }
      await Promise.all([load(),loadSavedSchedule(true),loadAttendanceReconciliation(),loadShiftRules(),loadLocks(),loadSpecialDates(),loadInvites(),loadUsers(),loadShiftRequests(),loadAuditLogs(),loadLineConfig()]);
    }
    switchManagerTab('schedule');
    initManagerWorkspace();
