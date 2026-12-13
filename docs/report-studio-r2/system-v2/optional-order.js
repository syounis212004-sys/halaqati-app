/* Layout-only prototype. The host MUST authenticate/authorize the catalog before
 * calling this API: JavaScript objects, global state and DOM are not trust boundaries. */
(()=>{'use strict';
 const fail=(m)=>{throw new Error('OPTIONAL_ORDER_'+m)};
 const validId=x=>typeof x==='string'&&x.length>0&&x.length<=80;
 const unique=items=>Array.isArray(items)&&items.every(validId)&&new Set(items).size===items.length;
 function findTable(model,id){const matches=model.sections.flatMap(s=>s.kind==='table'?[s]:s.kind==='chart'&&s.fallbackTable?[s.fallbackTable]:[]).filter(t=>t.id===id);if(matches.length!==1)fail('TABLE');return matches[0]}
 function authorize(orders,catalog,model){
  if(!Array.isArray(orders)||orders.length>100||!model||!validId(model.reportType)||!Array.isArray(model.sections))fail('INPUT');
  if(!orders.length)return true;
  if(!catalog||catalog.reportType!==model.reportType||!Array.isArray(catalog.groups))fail('CATALOG_REQUIRED');
  const secIds=model.sections.map(x=>x.id);if(!unique(secIds))fail('SECTION_IDS');
  const seenGroups=new Set(),usedMembers=new Set();
  for(const order of orders){
   if(!order||order.family!==model.reportType||!['section','column'].includes(order.kind)||!validId(order.group)||!unique(order.keys)||order.keys.length<2)fail('ORDER');
   const groupKey=order.kind+'\u0000'+order.group;if(seenGroups.has(groupKey))fail('DUPLICATE_GROUP');seenGroups.add(groupKey);
   const candidates=catalog.groups.filter(g=>g&&g.kind===order.kind&&g.id===order.group);
   if(candidates.length!==1)fail('GROUP');const group=candidates[0];
   if(!unique(group.items)||group.items.length<2||order.keys.length!==group.items.length||group.items.some(x=>!order.keys.includes(x)))fail('PERMUTATION');
   let all, protectedItem;
   if(order.kind==='section'){
    all=model.sections;protectedItem=s=>['identity','notice'].includes(s.kind);
   }else{
    const table=findTable(model,group.id);
    if(!table||!Array.isArray(table.columns))fail('TABLE');all=table.columns;
    protectedItem=c=>c.requiredContext!==false||c.repeatOnHorizontalSplit!==false;
   }
   const ids=all.map(x=>x.id);if(!unique(ids))fail('ITEM_IDS');
   const indices=group.items.map(id=>ids.indexOf(id));
   if(indices.some(i=>i<0)||Math.max(...indices)-Math.min(...indices)+1!==indices.length)fail('BARRIER');
   for(let i=0;i<indices.length;i++){
    const memberKey=order.kind+'\u0000'+(order.kind==='column'?group.id+'\u0000':'')+group.items[i];
    if(usedMembers.has(memberKey)||protectedItem(all[indices[i]]))fail('REQUIRED');usedMembers.add(memberKey);
   }
  }
  return true;
 }
 function apply(model,orders,catalog){authorize(orders,catalog,model);const copy=structuredClone(model);for(const order of orders){const group=catalog.groups.find(g=>g.kind===order.kind&&g.id===order.group);const all=order.kind==='section'?copy.sections:findTable(copy,group.id).columns;const first=Math.min(...group.items.map(id=>all.findIndex(x=>x.id===id)));const byId=new Map(all.map(item=>[item.id,item]));all.splice(first,group.items.length,...order.keys.map(key=>byId.get(key)))}return copy}
 globalThis.HalaqatiOptionalOrder=Object.freeze({authorize,apply});
})();
