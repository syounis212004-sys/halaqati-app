"""Synthetic P5 browser layout spike; not an approved exporter or production template."""
import argparse
import base64
import html
import json
import re
import subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright

PAPERS = {"A4": (210, 297), "A3": (297, 420), "A5": (148, 210), "Letter": (215.9, 279.4)}
CASES = [(1,"A4"),(3,"A4"),(44,"A4"),(121,"A4"),(200,"A4"),(44,"A3"),(44,"A5"),(44,"Letter")]
ROOT = Path(__file__).resolve().parents[2]

def markup(n, paper, font):
    w,h = PAPERS[paper]
    names = ["طالب تجريبي عبد الرحمن محمد أحمد إبراهيم", "طالب تجريبي محمود سامي حسن عبد الله", "طالب تجريبي عبد الكريم يوسف أحمد"]
    esc = html.escape
    rows = []
    for i in range(1,n+1):
        name = names[(i-1)%len(names)]
        note = "حفظ ومراجعة — سورة النّاس، الآيات ١–٦" if i%4 else "تثبيت ومراجعة الورد السابق مع متابعة أحكام التلاوة والوقف والابتداء"
        rows.append(f'<tr><td class="ref"><bdi>STUD{i:04d}</bdi></td><td>{esc(name)}</td><td>{esc(note)}</td><td><bdi>{i%13+1}</bdi></td><td>{["حاضر","غير مرصود","بعذر"][i%3]}</td></tr>')
    font64 = base64.b64encode(font.read_bytes()).decode("ascii")
    return f'''<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8">
<style>
@font-face{{font-family:Cairo;src:url(data:font/ttf;base64,{font64}) format("truetype");font-weight:200 1000;font-style:normal;font-display:block}}
@page{{size:{w}mm {h}mm;margin:0}}
*{{box-sizing:border-box}}
html,body{{margin:0;padding:0;background:white;color:#182c36;font-family:Cairo,sans-serif;font-size:10pt;line-height:1.48}}
.sheet{{width:{w}mm;height:{h-1}mm;padding:10mm;display:flex;flex-direction:column;break-after:page;overflow:visible}}
.sheet:last-child{{break-after:auto}}
.head{{flex:none;border-bottom:1px solid #14645b;padding-bottom:3mm;margin-bottom:3mm}}
.brand{{font-size:10pt;font-weight:700;color:#14645b}}
h1{{font-size:17pt;line-height:1.35;margin:1mm 0}}
.meta{{font-size:9pt;color:#41525d}}
.kpis{{display:flex;gap:3mm;margin-top:3mm}}
.kpi{{flex:1;border:1px solid #c7d6d2;padding:2mm;border-radius:2mm}}
.kpi strong{{display:block;font-size:13pt}}
.body{{flex:1;min-height:0}}
table{{width:100%;border-collapse:collapse;table-layout:fixed;font-size:9pt}}
th,td{{padding:1.6mm 1.4mm;border:0.4pt solid #c8d3d6;vertical-align:top;overflow-wrap:anywhere}}
th{{background:#e4efec;font-weight:700}}
tbody tr:nth-child(even){{background:#f5f8f7}}
.ref{{direction:ltr;font-size:8.5pt}}
.foot{{flex:none;display:flex;justify-content:space-between;align-items:center;border-top:1px solid #c8d3d6;margin-top:3mm;height:8mm;font-size:8.5pt}}
.page-counter{{direction:ltr;white-space:nowrap;font-variant-numeric:tabular-nums;min-width:25mm}}
@media print{{body{{-webkit-print-color-adjust:exact;print-color-adjust:exact}}}}
</style><body>
<template id="page"><article class="sheet"><header class="head"><div class="brand">حلقاتي | استوديو التقارير</div><h1>كشف متابعة الحلقة</h1>
<div class="meta">فترة تجريبية: <bdi>2026-11-01 — 2026-11-30</bdi> · بيانات اصطناعية، غير معتمدة</div>
<div class="kpis"><div class="kpi">عدد الطلاب في العينة<strong>{n}</strong></div><div class="kpi">نوع العرض<strong>متابعة تعليمية</strong></div></div></header>
<main class="body"><table><colgroup><col style="width:19%"><col style="width:29%"><col style="width:30%"><col style="width:9%"><col style="width:13%"></colgroup>
<thead><tr><th>الرمز</th><th>اسم الطالب</th><th>النشاط والتسميع</th><th>عدد</th><th>الحضور</th></tr></thead><tbody></tbody></table></main>
<footer class="foot"><span>مسودة اختبار — لا توقيع ولا اعتماد رسمي</span><bdi class="page-counter">PAGE 000 / 000</bdi></footer></article></template>
<template id="rows"><table><tbody>{''.join(rows)}</tbody></table></template><div id="pages"></div></body></html>'''

PAGINATE = r"""() => {
const host=document.querySelector('#pages');
const template=document.querySelector('#page');
const rows=Array.from(document.querySelector('#rows').content.querySelectorAll('tr'));
let current=null;
function newPage(){
 const p=template.content.firstElementChild.cloneNode(true);
 host.append(p);return p;
}
function fits(p){
 const body=p.querySelector('.body').getBoundingClientRect();
 const table=p.querySelector('table').getBoundingClientRect();
 return table.bottom<=body.bottom+0.1 && table.right<=body.right+0.1 && table.left>=body.left-0.1;
}
for(const row of rows){
 if(!current)current=newPage();
 let tb=current.querySelector('tbody');
 let copy=row.cloneNode(true);tb.append(copy);
 if(!fits(current)){
  copy.remove();
  if(!tb.children.length)throw Error('OVERSIZE_ROW '+row.innerText);
  current=newPage();tb=current.querySelector('tbody');tb.append(copy);
  if(!fits(current))throw Error('OVERSIZE_ROW '+row.innerText);
 }
}
const pages=[...host.querySelectorAll('.sheet')];
const manifest=[];
for(const [i,p] of pages.entries()){
 p.querySelector('.page-counter').textContent='PAGE '+(i+1)+' / '+pages.length;
 if(!fits(p))throw Error('SECOND_PASS_OVERFLOW');
 const ids=[...p.querySelectorAll('tbody .ref')].map(x=>x.textContent.trim());
 if(!ids.length)throw Error('EMPTY_PAGE');
 const h=p.querySelector('.head').getBoundingClientRect(),b=p.querySelector('.body').getBoundingClientRect(),f=p.querySelector('.foot').getBoundingClientRect();
 if(h.bottom>b.top+0.1||b.bottom>f.top+0.1)throw Error('BLOCK_OVERLAP');
 for(const cell of p.querySelectorAll('td,th')){
  if(cell.scrollWidth>cell.clientWidth+1)throw Error('CELL_OVERFLOW '+cell.textContent);
 }
 manifest.push({page:i+1,ids});
}
if(manifest.flatMap(p=>p.ids).length!==rows.length)throw Error('COVERAGE');
return manifest;
}"""

def command(*args):
    return subprocess.check_output(args, text=True)

def verify(pdf, manifest, n):
    info = command("pdfinfo",str(pdf))
    m = re.search(r"^Pages:\s+(\d+)",info,re.M)
    assert m and int(m.group(1)) == len(manifest), f"PDF pagination mismatch: {pdf}"
    all_ids = []
    for p in manifest:
        i = str(p["page"])
        txt = command("pdftotext","-f",i,"-l",i,"-layout",str(pdf),"-")
        ids = re.findall(r"STUD\d{4}",txt)
        assert ids == p["ids"], (pdf.name,i,ids,p["ids"])
        assert re.search(r"PAGE\s+"+i+r"\s*/\s*"+str(len(manifest))+r"\b",txt), (pdf.name,i,"page counter")
        assert re.search(r"[\u0600-\u06ff]",txt), "Arabic extraction failed"
        all_ids.extend(ids)
    assert all_ids == [f"STUD{i:04d}" for i in range(1,n+1)]
    fonts = command("pdffonts",str(pdf))
    assert any("cairo" in line.lower() and re.search(r"\byes\s+yes\s+yes\b",line) for line in fonts.splitlines()), fonts
    return {"pdfPages":len(manifest),"rows":n,"fontEmbeddedAndUnicode":True,"bytes":pdf.stat().st_size}

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--font",type=Path,default=ROOT/"source/app/src/main/assets/documents/cairo.ttf")
    ap.add_argument("--out",type=Path,default=Path("out/layout-spike"))
    args=ap.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    results=[]
    with sync_playwright() as pw:
        browser=pw.chromium.launch()
        for n,paper in CASES:
            page=browser.new_page()
            page.route("**/*",lambda route:route.abort())
            page.set_content(markup(n,paper,args.font))
            page.emulate_media(media="print")
            # Templates are inert until cloned; explicitly load the font before measuring.
            page.evaluate("""async () => {
              const regular=await document.fonts.load("400 10pt Cairo","القرآن");
              const bold=await document.fonts.load("700 17pt Cairo","حلقاتي");
              await document.fonts.ready;
              if(!regular.length||!bold.length||regular.some(f=>f.status!=="loaded")||bold.some(f=>f.status!=="loaded"))throw Error("Cairo load failed");
            }""")
            assert page.evaluate("document.fonts.check('10pt Cairo','القرآن')"), "Cairo not ready"
            manifest=page.evaluate(PAGINATE)
            pdf=args.out/f"synthetic-{n}-{paper}.pdf"
            page.pdf(path=str(pdf),prefer_css_page_size=True,print_background=True)
            result=verify(pdf,manifest,n)
            result.update({"paper":paper,"file":pdf.name,"manifest":manifest})
            results.append(result)
            page.close()
            print("PASS",pdf.name,result["pdfPages"],n,flush=True)
        browser.close()
    # Raster previews from actual PDF bytes, not browser screenshots.
    for name in ["synthetic-44-A4","synthetic-44-A5","synthetic-200-A4"]:
        pdf=args.out/(name+".pdf")
        pages=next(r["pdfPages"] for r in results if r["file"]==pdf.name)
        for idx in sorted({1,pages}):
            subprocess.run(["pdftoppm","-f",str(idx),"-l",str(idx),"-r","110","-png","-singlefile",str(pdf),str(args.out/f"{name}-page-{idx}")],check=True)
    (args.out/"verification.json").write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding="utf-8")

if __name__=="__main__":
    main()
