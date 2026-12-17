// Synthetic-only projection reference. This is NOT a live-data authorization boundary.
import {REPORT_TYPES,canonicalizeJcs,sha256Hex,validateSnapshot} from "../node/contracts.mjs";
export const CATALOG = Object.freeze({
 summary_compact:["شامل مختصر","إداري"],summary_analytic:["شامل تحليلي","إداري"],recitation_matrix:["مصفوفة التسميع","تعليمي"],recitation_log:["سجل التسميع","تعليمي"],weekly:["التقرير الأسبوعي","تعليمي"],monthly:["التقرير الشهري","تعليمي"],plans:["الخطط والتوقعات","تعليمي"],individual:["التقرير الفردي","تعليمي"],guardian:["تقرير ولي الأمر","تعليمي"],student_trend:["تطور الطالب","تعليمي"],attendance:["الحضور والغياب","إداري"],behavior_individual:["التقييم التربوي الفردي","تربوي"],behavior_group:["التقييم التربوي الجماعي","تربوي"],points:["النقاط","إداري"],leaders:["الأوائل","إداري"],awards:["التكريم","إداري"],program:["البرامج","برامج"],course_completion:["إكمال الدورات","برامج"],competition:["المسابقات","مسابقات"]
});
const payloadTitles={sessions:"الجلسات",matrixCells:"مصفوفة الحضور والتسميع",recitationLog:"التسميعات",planPhases:"مراحل الخطط",behaviorEvaluations:"التقييمات",charts:"الرسوم",intervals:"الفترات",pointEvents:"حركات النقاط",outcomes:"النتائج",forecasts:"التوقعات",assessments:"الاختبارات"};
const labels={rowKey:"الطالب",sessionKey:"الجلسة",date:"التاريخ",type:"النوع",held:"منعقدة",label:"البيان",activity:"النشاط",start:"من",end:"إلى",pages:"الصفحات",quality:"الجودة",points:"النقاط",mistakes:"الأخطاء",prompts:"التلقين",expected:"متوقع",attendance:"الحضور",from:"من",to:"إلى",frozenState:"حالة التجميد",criterion:"المعيار",score:"الدرجة",status:"الحالة",rank:"الترتيب",kind:"النوع",attribution:"النطاق",state:"الحالة",sampleCount:"عدد العينات",remainingScheduledSessions:"الجلسات المتبقية",value:"القيمة",rubricVersion:"نسخة المعيار",achievement_rate:"نسبة الإنجاز",workload_pages:"صفحات التسميع",total_score:"المجموع",present_rate:"نسبة الحضور"};
const metrics=(m)=>Object.fromEntries(Object.entries(m||{}).map(([k,v])=>[k,metric(v)]));
const text=value=>({kind:"text",value:String(value)});
const missing=reason=>({kind:"missing",reason});
function metric(m){
 if(m.value===null)return missing(m.reasonCode||m.state);
 return {kind:"decimal",value:m.value,display:m.value+(m.state==="estimated"?" (تقدير)":""),unit:m.unit,formatHint:m.unit==="percent"?"percent":m.unit==="pages"?"pages":"plain"};
}
const date=(iso,timezone)=>({kind:"date",iso,display:iso,timezone});
const range=(start,end)=>({kind:"range",start,end,display:start+" — "+end});
function cell(k,v,timezone){
 if(v===null)return missing("unknown");
 if(typeof v==="boolean")return {kind:"boolean",value:v};
 if(typeof v==="number"&&Number.isSafeInteger(v))return {kind:"integer",value:v};
 if(v&&typeof v==="object"&&"state" in v&&"unit" in v&&"value" in v)return metric(v);
 if(v&&typeof v==="object"&&"surah" in v&&"ayah" in v)return text(v.surah+":"+v.ayah);
 if(typeof v==="string"&&["date","from","to"].includes(k)&&/^\d{4}-\d{2}-\d{2}$/.test(v))return date(v,timezone);
 if(typeof v==="string")return text(v);
 throw Error("UNSUPPORTED_CELL:"+k);
}
function table(id,title,records){
 const keys=[...new Set(records.flatMap(r=>Object.keys(r.cells)))];
 if(!keys.length)return null;
 const columns=keys.map(k=>{const c=records.map(r=>r.cells[k]).find(c=>c&&c.kind!=="missing");
 return {id:k,label:labels[k]||k,kind:c?.kind||"text",unit:c?.unit??null,requiredContext:k==="rowKey",repeatOnHorizontalSplit:k==="rowKey"};});
 return {kind:"table",id,title,columns,rows:records.map(r=>({id:r.id,cells:Object.fromEntries(keys.map(k=>[k,r.cells[k]||missing("not_applicable")]))}))};
}
export function projectSynthetic(snapshot){
 if(!REPORT_TYPES.includes(snapshot.reportType)||!validateSnapshot(snapshot).valid)throw Error("INVALID_SNAPSHOT");
 const guardian=snapshot.reportType==="guardian";
 if(guardian&&snapshot.rows.length>1)throw Error("GUARDIAN_MULTI_ROW_NOT_AUTHORIZED");
 const [title,category]=CATALOG[snapshot.reportType];
 const sections=[{kind:"notice",id:"draft",severity:"draft_watermark",code:"SYNTHETIC_ONLY",message:"مسودة اختبار — بيانات اصطناعية غير معتمدة"},
 {kind:"identity",id:"context",title:"بيانات التقرير",fields:[{label:"التصنيف",cell:text(category)},{label:"الفترة",cell:range(snapshot.period.from,snapshot.period.to)},{label:"الحالة",cell:text(snapshot.state)},{label:"وقت التجهيز (UTC)",cell:{kind:"datetime",iso:snapshot.createdAt,display:snapshot.createdAt,timezone:"UTC"}}]}];
 if(!guardian){const items=Object.entries(snapshot.metrics).map(([k,v])=>({id:k,label:labels[k]||k,cell:metric(v)}));if(items.length)sections.push({kind:"kpis",id:"metrics",items});}
 const rowTable=table("roster","الطلاب",snapshot.rows.map((r,i)=>({id:"row-"+i,cells:{rowKey:text(r.rowKey),...(!guardian&&r.rank!=null?{rank:cell("rank",r.rank)}:{}),...metrics(Object.fromEntries(Object.entries(r.metrics).filter(([k])=>!guardian||!/(rank|peer|cohort)/i.test(k))))}})));
 if(rowTable)sections.push(rowTable);
 for(const [key,rows] of Object.entries(snapshot.payload)){
  if(!Array.isArray(rows))throw Error("INVALID_PAYLOAD");
  if(guardian&&!["sessions","recitationLog","planPhases","behaviorEvaluations"].includes(key))continue;
  if(key==="charts"){
   for(const [i,ch] of rows.entries()){
    const t=table("chart-"+i,"بيانات الرسم",ch.series.flatMap((s,j)=>s.points.map((p,k)=>({id:"point-"+j+"-"+k,cells:{label:text(p.label),series:text(s.seriesKey),value:metric(p.metric)}}))));
    if(t){
     const categories=[...new Set(ch.series.flatMap(s=>s.points.map(p=>p.label)))];
     // Reject ambiguous duplicate point labels rather than silently losing a value.
     const series=ch.series.map(s=>{
       const byLabel=new Map(s.points.map(p=>[p.label,p.metric]));
       if(byLabel.size!==s.points.length)throw Error("DUPLICATE_CHART_LABEL");
       return {id:s.seriesKey,label:labels[s.seriesKey]||s.seriesKey,unit:ch.unit,values:categories.map(label=>byLabel.has(label)?metric(byLabel.get(label)):missing("not_applicable"))};
     });
     if(series.length<=6&&new Set(series.map(s=>s.id)).size===series.length)sections.push({kind:"chart",id:"visual-"+i,chartType:ch.kind,title:labels[ch.chartKey]||"رسم بياني",categories,series,fallbackTable:t});
     else sections.push(t);
    }
   }continue;
  }
  const t=table(key,payloadTitles[key]||key,rows.map((r,i)=>{
   const cells={};
   for(const [k,v] of Object.entries(r)){
    if(k==="metrics"){Object.assign(cells,metrics(Object.fromEntries(Object.entries(v).filter(([m])=>!guardian||!/(rank|peer|cohort)/i.test(m)))));continue;}
    if(!Object.hasOwn(labels,k)||guardian&&k==="rank")continue;
    cells[k]=cell(k,v,snapshot.period.timezone);
   }
   return {id:key+"-"+i,cells};
  }));
  if(t)sections.push(t);
 }
 sections.push({kind:"signature",id:"blank-signature",decorativeOnly:true,blankLines:true,labels:["المحفظ","المشرف"]});
 return {version:"0.1",reportType:snapshot.reportType,contentHash:snapshot.contentHash,title,locale:"ar",direction:"rtl",
 provenance:{period:snapshot.period,scopeAlias:"عينة اصطناعية",snapshotState:snapshot.state,consistencyState:snapshot.consistency.state,pendingLocalEdits:snapshot.pendingLocalEdits,warningCodes:snapshot.warnings.map(w=>w.code),generatedAtUtc:snapshot.createdAt,displayTimezone:snapshot.period.timezone,watermarkText:"مسودة اختبار — بيانات اصطناعية غير معتمدة",redactedFieldCodes:guardian?["PEER_RANK","COHORT_STATS","UNAPPROVED_NOTES"]:["IDENTITY_LABEL","FREE_TEXT_NOTES"]},sections};
}
export function documentModelHash(model){return sha256Hex(canonicalizeJcs(model));}
