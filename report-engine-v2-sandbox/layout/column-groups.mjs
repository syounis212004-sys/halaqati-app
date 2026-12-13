// Horizontal grouping spike. Input widths must come from actual renderer measurement.
// All sizes are integer micrometres. Never shrinks text or drops a column.
export function groupColumns({availableWidthUm,columns}){
  const positive=n=>Number.isSafeInteger(n)&&n>0;
  if(!positive(availableWidthUm)||!Array.isArray(columns)||!columns.length)
    throw new Error("INVALID_COLUMN_BUDGET");
  const ids=new Set();
  for(const c of columns){
    if(!c||typeof c.id!=="string"||!c.id||ids.has(c.id)||!positive(c.widthUm)||
       (c.repeat!==undefined&&typeof c.repeat!=="boolean"))
      throw new Error("INVALID_COLUMN");
    ids.add(c.id);
  }
  const repeated=columns.filter(c=>c.repeat===true);
  const variable=columns.filter(c=>c.repeat!==true);
  let reserved=0;
  for(const c of repeated){
    if(c.widthUm>availableWidthUm-reserved)throw new Error("REPEATED_COLUMNS_OVERSIZE");
    reserved+=c.widthUm;
  }
  const room=availableWidthUm-reserved;
  if(variable.length&&!room)throw new Error("NO_VARIABLE_COLUMN_ROOM");
  const groups=[];
  const emit=(selected,used)=>{
    const keys=new Set([...repeated,...selected].map(c=>c.id));
    // Preserve original logical order; renderer decides visual RTL direction.
    groups.push({columnIds:columns.filter(c=>keys.has(c.id)).map(c=>c.id),widthUm:reserved+used});
  };
  let selected=[],used=0;
  for(const c of variable){
    if(c.widthUm>room)throw new Error("COLUMN_OVERSIZE:"+c.id);
    if(c.widthUm>room-used){emit(selected,used);selected=[];used=0;}
    selected.push(c);used+=c.widthUm;
  }
  if(selected.length||!groups.length)emit(selected,used);
  return groups.map((g,i)=>({...g,groupNumber:i+1,groupCount:groups.length}));
}
