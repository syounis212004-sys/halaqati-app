// Compose horizontal grouping and measured vertical pagination; no data recalculation.
import {groupColumns} from "./column-groups.mjs";
import {planMeasured} from "./measured-plan.mjs";
export function planMatrix({layout,columns,measureGroup}){
 const paper={A4:[210000,297000],A3:[297000,420000],A5:[148000,210000],Letter:[215900,279400]}[layout.paper];
 if(!paper)throw Error("INVALID_PAPER");
 const width=paper[layout.orientation==="landscape"?1:0]-layout.margins.startUm-layout.margins.endUm;
 const groups=groupColumns({availableWidthUm:width,columns});
 let result;
 const pages=[];
 for(const g of groups){
  const measured=measureGroup(g.columnIds);
  const plan=planMeasured({...layout,...measured,groupNumber:g.groupNumber});
  result??=plan;
  for(const p of plan.pages){
   pages.push({...p,groupCount:g.groupCount,placements:p.placements.map(x=>({...x,id:"g"+g.groupNumber+":"+x.id,...(["tableHeader","fragment","continuation"].includes(x.kind)?{columnIds:g.columnIds}: {})}))});
  }
 }
 return {...result,pages:pages.map((p,i)=>({...p,pageNumber:i+1,pageCount:pages.length}))};
}
