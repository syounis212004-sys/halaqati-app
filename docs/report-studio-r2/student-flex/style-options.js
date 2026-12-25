/* Optional enhancement for student-flex. Include after its existing scripts. */
(()=>{'use strict';
const key='halaqati.student-flex.style.v1', $=id=>document.getElementById(id), body=document.body;
const fixture=$('fixture'), accent=$('accent'), density=$('density'), image=$('logo-file');
if(!fixture||!accent||!density||!image)return;
const fields=['logo-mode','logo-position','logo-align','logo-size','accent','density','decoration','economy','pattern-color','pattern-intensity'];
const colors=[['header-color','لون عنوان التقرير','#103e30'],['table-color','لون رؤوس الجداول','#07583d'],['row-color','لون الصفوف المتناوبة','#e8f2eb'],['footer-color','لون التذييل','#07583d'],['ornament-color','لون خط الزخرفة','#b68c3c']];
const style=document.createElement('style');style.textContent=`
body .page .mast h1{color:var(--sf-header,#103e30)}
body .page th:not(.repeat-context th){background:var(--sf-table,#07583d);color:var(--sf-on-table,#fff)}
body .page tbody tr:nth-child(even){background:var(--sf-row,#e8f2eb)}
body .page .foot{background:var(--sf-footer,#07583d)}
body .page .rule{background:var(--sf-ornament,#b68c3c)}
body .page:before{background-color:var(--sf-ornament,#b68c3c);background-blend-mode:multiply}
body.density-spacious .page th,body.density-spacious .page td{padding:3.1mm 1.5mm}
body.economy .page th:not(.repeat-context th),body.economy .page .foot{background:#333!important}
body.economy .page tbody tr:nth-child(even){background:#ededed!important}
body.economy .page .mast h1{color:#111!important}body.economy .page .rule{background:#555!important}
.sf-colors{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}.sf-colors label{display:flex;flex-direction:column;gap:4px;font-size:13px}.sf-colors input{width:68px;height:44px}.sf-status{font-size:12px;color:#395e4d}
`;document.head.append(style);
const section=document.createElement('details');section.open=true;const summary=document.createElement('summary');summary.textContent='ألوان مستقلة';section.append(summary);const grid=document.createElement('div');grid.className='sf-colors';section.append(grid);
for(const [id,label,value] of colors){const l=document.createElement('label');l.textContent=label;const input=document.createElement('input');input.type='color';input.id=id;input.value=value;l.append(input);grid.append(l)}
const panel=fixture.closest('details');panel.parentElement.insertBefore(section,panel);const status=document.createElement('p');status.className='sf-status';status.setAttribute('role','status');section.append(status);
const opt=document.createElement('option');opt.value='spacious';opt.textContent='واسعة';density.append(opt);
let saved={};try{saved=JSON.parse(sessionStorage.getItem(key)||'{}')||{}}catch(_){status.textContent='تعذر قراءة إعدادات الجلسة.'}
let logoData=typeof saved.logo==='string'?saved.logo:null;let sequence=0, logoPending=Promise.resolve();
const footStyle=document.createElement('style');document.head.append(footStyle);function applyFooter(){const c=$('economy').checked?'#111111':$('footer-color').value;footStyle.textContent='@page{@bottom-left{color:'+c+'}@bottom-right{color:'+c+'}}'}$('economy').addEventListener('change',applyFooter);function setColor(id){const name={'header-color':'--sf-header','table-color':'--sf-table','row-color':'--sf-row','footer-color':'--sf-footer','ornament-color':'--sf-ornament'}[id];body.style.setProperty(name,$(id).value);if(id==='table-color'){let rgb=$(id).value.match(/[0-9a-f]{2}/gi).map(x=>parseInt(x,16)/255).map(v=>v<=.04045?v/12.92:((v+.055)/1.055)**2.4);let lum=.2126*rgb[0]+.7152*rgb[1]+.0722*rgb[2];body.style.setProperty('--sf-on-table',lum>.179?'#111111':'#ffffff')}if(id==='footer-color')applyFooter()}
function applyDensity(){body.classList.toggle('density-spacious',density.value==='spacious');body.classList.toggle('density-compact',density.value==='compact')}
function persist(){const values={};for(const id of fields){const e=$(id);if(e)values[id]=e.type==='checkbox'?e.checked:e.value}for(const [id] of colors)values[id]=$(id).value;try{sessionStorage.setItem(key,JSON.stringify({values,logo:logoData}));status.textContent=logoData?'تم حفظ الإعدادات والشعار لهذه الجلسة على هذا الجهاز.':'تم حفظ الإعدادات لهذه الجلسة على هذا الجهاز.'}catch(_){logoData=null;try{sessionStorage.setItem(key,JSON.stringify({values,logo:null}))}catch(__){}status.textContent='حُفظت الإعدادات إن أمكن؛ لم يُحفظ الشعار بسبب مساحة التخزين.'}}
for(const id of fields){const e=$(id);if(!e)continue;const v=saved.values?.[id];if(v!==undefined){if(e.type==='checkbox')e.checked=!!v;else if([...e.options||[]].length===0||[...e.options].some(o=>o.value===v))e.value=v;e.dispatchEvent(new Event(e.type==='range'||e.type==='color'?'input':'change',{bubbles:true}))}e.addEventListener('input',()=>{if(id==='density')applyDensity();persist()});e.addEventListener('change',()=>{if(id==='density')applyDensity();persist()})}
for(const [id,,value] of colors){let v=saved.values?.[id];$(id).value=typeof v==='string'&&/^#[0-9a-f]{6}$/i.test(v)?v:value;setColor(id);$(id).addEventListener('input',()=>{setColor(id);persist()})}applyDensity();
image.addEventListener('change',()=>{const file=image.files?.[0],seq=++sequence;if(!file)return;if(!['image/png','image/jpeg','image/webp'].includes(file.type)||file.size>2097152){logoData=null;persist();status.textContent='تعذر حفظ الشعار غير الصالح أو الأكبر من ٢ ميغابايت.';return}logoPending=new Promise(resolve=>{const u=URL.createObjectURL(file),probe=new Image();probe.onload=()=>{URL.revokeObjectURL(u);if(seq!==sequence){resolve();return}if(probe.naturalWidth>4096||probe.naturalHeight>4096||probe.naturalWidth*probe.naturalHeight>16000000){logoData=null;persist();resolve();return}const reader=new FileReader();reader.onload=()=>{if(seq===sequence){logoData=String(reader.result);persist()}resolve()};reader.onerror=()=>{if(seq===sequence){logoData=null;persist();status.textContent='تعذر حفظ الشعار للجلسة.'}resolve()};reader.readAsDataURL(file)};probe.onerror=()=>{URL.revokeObjectURL(u);if(seq===sequence){logoData=null;persist()}resolve()};probe.src=u})});
$('reset-logo')?.addEventListener('click',()=>{sequence++;logoData=null;persist()});
if(logoData&&/^data:image\/(png|jpeg|webp);base64,/i.test(logoData)){try{const parts=logoData.split(','), bytes=atob(parts[1]),mime=parts[0].match(/^data:([^;]+)/)[1];if(bytes.length<=2097152){const arr=Uint8Array.from(bytes,c=>c.charCodeAt(0)),dt=new DataTransfer();dt.items.add(new File([arr],'session-logo',{type:mime}));const rememberedMode=saved.values?.['logo-mode'];if(['halaqati','organization','both','none'].includes(rememberedMode))$('custom-logo').addEventListener('load',()=>{if($('logo-mode').value!==rememberedMode){$('logo-mode').value=rememberedMode;$('logo-mode').dispatchEvent(new Event('change',{bubbles:true}))}},{once:true});image.files=dt.files;image.dispatchEvent(new Event('change',{bubbles:true}));}}catch(_){logoData=null;status.textContent='تعذرت استعادة شعار الجلسة.'}}
fixture.onchange=async()=>{await logoPending;persist();location.search='?size='+encodeURIComponent(fixture.value)};
})();
