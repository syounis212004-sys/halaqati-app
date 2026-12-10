// Isolated R4 host-style and measured-plan binding. No auth, renderer or export grant.
import {canonicalizeJcs,sha256Hex} from "../node/contracts.mjs";
import {planMeasured} from "../layout/measured-plan.mjs";
import {inventoryDocument} from "./export-preflight.mjs";
const hash=x=>sha256Hex(canonicalizeJcs(x));
const need=(ok,code)=>{if(!ok)throw Error(code)};
const hex=x=>typeof x==="string"&&/^[0-9a-f]{64}$/.test(x);
const obj=x=>x!==null&&typeof x==="object"&&!Array.isArray(x);
const positive=x=>Number.isSafeInteger(x)&&x>0;
const sourceCommit="a57dad372085454523a1f755c0026da2ac1bc03d";
const margins={narrow:{topUm:10000,bottomUm:10000,startUm:10000,endUm:10000},balanced:{topUm:13000,bottomUm:16000,startUm:15000,endUm:15000},wide:{topUm:20000,bottomUm:20000,startUm:20000,endUm:20000}};
// Deliberately supports only the keywords in the pinned StyleConfig proposal.
// Fail on unknown schema vocabulary rather than accepting silently.
function check(v,s){
 const keywords=new Set(["$schema","title","description","default","type","const","enum","pattern","required","properties","additionalProperties","minLength","maxLength","minItems","maxItems","uniqueItems","items"]);
 need(obj(s)&&Object.keys(s).every(k=>keywords.has(k)),"UNSUPPORTED_STYLE_SCHEMA");
 if(s.type){const types=Array.isArray(s.type)?s.type:[s.type];need(types.some(t=>t==="null"?v===null:t==="object"?obj(v):t==="array"?Array.isArray(v):typeof v===t),"STYLE_TYPE");}
 if(Object.hasOwn(s,"const"))need(v===s.const,"STYLE_CONST");
 if(s.enum)need(s.enum.includes(v),"STYLE_ENUM");
 if(typeof v==="string"){if(s.pattern)need(new RegExp(s.pattern).test(v),"STYLE_PATTERN");if(s.minLength!==undefined)need(v.length>=s.minLength,"STYLE_LENGTH");if(s.maxLength!==undefined)need(v.length<=s.maxLength,"STYLE_LENGTH");}
 if(Array.isArray(v)){need(v.length>=(s.minItems??0)&&v.length<=(s.maxItems??Infinity),"STYLE_ITEMS");if(s.uniqueItems)need(new Set(v.map(canonicalizeJcs)).size===v.length,"STYLE_DUPLICATE");if(s.items)for(const item of v)check(item,s.items);}
 if(obj(v)){if(s.required)need(s.required.every(k=>Object.hasOwn(v,k)),"STYLE_REQUIRED");if(s.additionalProperties===false)need(Object.keys(v).every(k=>Object.hasOwn(s.properties,k)),"STYLE_UNKNOWN_KEY");for(const [k,x] of Object.entries(v))if(Object.hasOwn(s.properties??{},k))check(x,s.properties[k]);}
}
function luminance(c){return c.slice(1).match(/../g).map(x=>parseInt(x,16)/255).map(x=>x<=.04045?x/12.92:((x+.055)/1.055)**2.4).reduce((a,x,i)=>a+x*[.2126,.7152,.0722][i],0)}
export function contrast(a,b){const x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05)}
function ink(c){const dark="#111111",white="#ffffff",black="#000000";return [dark,white,black].find(x=>contrast(c,x)>=4.5)}
export function resolveSyntheticStyle(style,schema,environment){
 check(style,schema);
 need(environment?.designCommit===sourceCommit&&hex(environment.fontSha256)&&hex(environment.rendererSha256)&&hex(environment.builtinLogoSha256)&&hex(environment.patternSha256),"UNPINNED_RENDER_ENVIRONMENT");
 // No organization assets, optional catalog, cover or discretionary signature support yet.
 need(!["organization","both"].includes(style.logo)&&style.organizationLogoAssetId===null,"ORG_ASSET_RESOLVER_REQUIRED");
 need(style.orders.length===0,"TRUSTED_ORDER_CATALOG_REQUIRED");
 need(!style.cover&&!style.signature,"DECORATIVE_PAGE_POLICY_REQUIRED");
 const colors=style.economic?{accent:"#333333",header:"#333333",row:"#eeeeee",footer:"#333333"}:{accent:style.accent,header:style.header,row:style.row,footer:style.footer};
 const resolved={version:"r4-synthetic-1",style:structuredClone(style),styleHash:hash(style),environment:structuredClone(environment),margins:structuredClone(margins[style.margins]),fontSizeCssPx:Number(style.fontSize),fontSizeMilliPt:Number(style.fontSize)*750,colors:Object.fromEntries(Object.entries(colors).map(([k,v])=>[k,{background:v,foreground:ink(v)}])),headingColor:contrast(colors.accent,"#ffffff")>=4.5?colors.accent:"#173d33"};
 return {...resolved,resolvedStyleHash:hash(resolved)};
}
export function measurementIdentity(model,resolved){
 const inv=inventoryDocument(model);
 need(model.reportType!=="guardian","GUARDIAN_AUTHORIZATION_REQUIRED");
 need(model.sections.some(s=>s.kind==="notice"&&s.code==="SYNTHETIC_ONLY"),"SYNTHETIC_ONLY");
 const {resolvedStyleHash,...rest}=resolved;
 need(hex(resolvedStyleHash)&&hash(rest)===resolvedStyleHash,"RESOLVED_STYLE_TAMPERED");
 return {documentModelHash:inv.documentModelHash,resolvedStyleHash};
}
// Pure measured geometry regression harness; actual DOM measurements remain a later gate.
export function bindMeasuredPlan(model,resolved,measurement){
 const identity=measurementIdentity(model,resolved);
 need(measurement?.documentModelHash===identity.documentModelHash&&measurement.resolvedStyleHash===identity.resolvedStyleHash,"STALE_MEASUREMENT");
 const {fragments,tableHeaders,headerHeightUm,footerHeightUm}=measurement;
 need(Array.isArray(fragments)&&fragments.length>0&&positive(headerHeightUm)&&positive(footerHeightUm),"INVALID_MEASUREMENT");
 // A measured title+caption is required immediately before the first measured row.
 // Keep it with the first row (the planner inserts the table header atomically).
 const seen=new Set();
 const grouped=fragments.map((f,i)=>{
  need(obj(f)&&typeof f.id==="string"&&f.id.length>0,"INVALID_FRAGMENT");
  if(f.tableId!==undefined&&!seen.has(f.tableId)){
   seen.add(f.tableId);const previous=fragments[i-1];
   need(previous&&previous.role==="tableTitle"&&previous.forTable===f.tableId&&previous.sectionId===f.sectionId,"TABLE_TITLE_REQUIRED");
   need(typeof f.rowId==="string"&&f.rowId.length>0,"TABLE_FIRST_ROW_REQUIRED");
  }
  if(f.role==="tableTitle"){const next=fragments[i+1];need(next&&next.tableId===f.forTable&&next.sectionId===f.sectionId&&!seen.has(f.forTable),"ORPHAN_TITLE");}
  const {role,forTable,...part}=f;
  return {...part,keepWithNext:role==="tableTitle"||part.keepWithNext===true};
 });
 const plan=planMeasured({...identity,paper:resolved.style.paper,orientation:resolved.style.orientation,direction:model.direction,margins:resolved.margins,headerHeightUm,footerHeightUm,fragments:grouped,tableHeaders});
 const inputHash=hash(measurement);
 return {identity,inputHash,plan,planHash:hash(plan),official:false,rendererVerified:false};
}
