import json, statistics as st, pathlib, csv, sys
path=pathlib.Path(sys.argv[1])
rows=[json.loads(s) for s in path.read_text().splitlines()][4:]
assert len(rows)==120
for r in rows:r['readyAndPrintMs']=r['readyMs']+r['printMs']
with path.with_suffix('.csv').open('w') as f:
 w=csv.DictWriter(f,fieldnames=rows[0]);w.writeheader();w.writerows(rows)
with path.with_name('pdf-summary.csv').open('w') as f:
 w=csv.writer(f);w.writerow(['scenario','metric','beforeMedian','afterMedian','beforeP95','afterP95','changeMedianPct','changeP95Pct'])
 for scenario in ['summary_analytic','summary_compact']:
  for k in rows[0]:
   if k in ['type','before','n']:continue
   a,b=([r[k] for r in rows if r['before']==v and r['type']==scenario] for v in [True,False]);assert len(a)==len(b)==30
   x,y,u,v=st.median(a),st.median(b),sorted(a)[28],sorted(b)[28]
   w.writerow([scenario,k,*[round(val,3) for val in (x,y,u,v,(y-x)/x*100 if x else 0,(v-u)/u*100 if u else 0)]])
