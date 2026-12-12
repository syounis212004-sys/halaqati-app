// Vertical pagination reference spike; all dimensions are integer micrometres.
// No renderer, font measurement, horizontal splitting or production integration.
export function paginate({pageHeightUm, topUm, bottomUm, fragments, tableHeaders = {}}) {
  const valid = (x, min = 0) => Number.isSafeInteger(x) && x >= min;
  if (!valid(pageHeightUm,1) || !valid(topUm) || !valid(bottomUm) ||
      topUm >= pageHeightUm || bottomUm >= pageHeightUm - topUm)
    throw new Error("INVALID_PAGE_BUDGET");
  if (!Array.isArray(fragments) || !fragments.length) throw new Error("EMPTY_CONTENT");
  if (!tableHeaders || typeof tableHeaders !== "object" || Array.isArray(tableHeaders)) throw new Error("INVALID_TABLE_HEADER");
  const capacity = pageHeightUm - topUm - bottomUm;
  const seen = new Set();
  for (const f of fragments) {
    if (!f || typeof f.id !== "string" || !f.id || seen.has(f.id) || !valid(f.heightUm,1))
      throw new Error("INVALID_FRAGMENT");
    if (f.keepWithNext !== undefined && typeof f.keepWithNext !== "boolean")
      throw new Error("INVALID_KEEP_FLAG");
    if (f.keepWithPrevious !== undefined && typeof f.keepWithPrevious !== "boolean") throw new Error("INVALID_KEEP_FLAG");
    if (f === fragments[0] && f.keepWithPrevious) throw new Error("DANGLING_KEEP_WITH_PREVIOUS");
    if(f.continuationHeightUm!==undefined && !valid(f.continuationHeightUm,0)) throw Error("INVALID_CONTINUATION");
    seen.add(f.id);
    if (f.tableId !== undefined && (typeof f.tableId !== "string" || !f.tableId ||
        !Object.hasOwn(tableHeaders,f.tableId) || !valid(tableHeaders[f.tableId],1)))
      throw new Error("INVALID_TABLE_HEADER");
  }
  if (fragments.at(-1).keepWithNext) throw new Error("DANGLING_KEEP_WITH_NEXT");
  const pages = [];
  let page = {placements:[],usedUm:0}, previousTable;
  function placeGroup(group, startTable, startUsed, output) {
    let table = startTable, used = startUsed;
    const beginsPage = startUsed===0;
    for (const [index,f] of group.entries()) {
      if (f.tableId !== undefined && f.tableId !== table) {
        const heightUm = tableHeaders[f.tableId];
        if (heightUm > capacity - used) return null;
        output.push({kind:"tableHeader",tableId:f.tableId,yUm:topUm+used,heightUm});
        used += heightUm;
      }
      const marker=beginsPage&&index===0?(f.continuationHeightUm??0):0;
      if (marker > capacity-used || f.heightUm > capacity-used-marker) return null;
      output.push({kind:"fragment",id:f.id,yUm:topUm+used,heightUm:f.heightUm+marker,...(marker?{continuationHeightUm:marker}:{})});
      used += f.heightUm+marker;
      table = f.tableId;
    }
    return {used,table};
  }
  for (let i=0;i<fragments.length;) {
    const start=i;
    while (++i < fragments.length && (fragments[i-1].keepWithNext || fragments[i].keepWithPrevious)) { /* contiguous atomic group */ }
    const group=fragments.slice(start,i);
    let placements=[];
    let result=placeGroup(group,previousTable,page.usedUm,placements);
    if (!result) {
      if (page.placements.length) pages.push(page);
      page={placements:[],usedUm:0}; previousTable=undefined; placements=[];
      result=placeGroup(group,undefined,0,placements);
      if (!result) throw new Error("UNBREAKABLE_OVERSIZE:"+group[0].id);
    }
    page.placements.push(...placements); page.usedUm=result.used; previousTable=result.table;
  }
  if (page.placements.length) pages.push(page);
  return pages.map((p,i)=>({...p,pageNumber:i+1,pageCount:pages.length}));
}
