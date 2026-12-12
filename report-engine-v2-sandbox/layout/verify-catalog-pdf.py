"""Render 19 synthetic DocumentModels through actual local Chromium PDF.
No production role authorization, no external assets, no approved report claims."""
import argparse
import base64
import hashlib
import html
import json
import re
import subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright
ROOT = Path(__file__).resolve().parents[2]

E=lambda v:html.escape(str(v),quote=True)
def display(c):
    k=c["kind"]
    if k=="missing": return "غير متاح ("+c["reason"]+")"
    if k=="boolean": return "نعم" if c["value"] else "لا"
    if k=="decimal": return c["display"]+(" "+c["unit"] if c.get("unit") else "")
    if k in ("date","datetime","range"): return c["display"]
    if k in ("integer","text"): return str(c["value"])
    raise ValueError("UNSUPPORTED_CELL")
def cell(c):
    return '<bdi>'+E(display(c))+'</bdi>'
def markup(model,font):
    # Visible row references are diagnostic-only synthetic coverage markers.
    seq=0
    blocks=[]
    expected=[]
    accent={"إداري":"#185c65","تعليمي":"#155e4b","تربوي":"#655087","برامج":"#825321","مسابقات":"#3d5180"}
    category=next((display(f["cell"]) for s in model["sections"] if s["kind"]=="identity" for f in s["fields"] if f["label"]=="التصنيف"),"")
    color=accent.get(category,"#185c65")
    def add(content):
        nonlocal seq
        seq+=1
        code=f"ITEM{seq:04d}"
        expected.append(code)
        blocks.append(f'<section class="block"><span class="marker">{code}</span>{content}</section>')
    for s in model["sections"]:
        k=s["kind"]
        if k=="notice":
            add('<div class="notice">'+E(s["message"])+'</div>')
        elif k=="identity":
            add('<h2>'+E(s["title"])+'</h2><dl>'+''.join('<div><dt>'+E(f["label"])+'</dt><dd>'+cell(f["cell"])+'</dd></div>' for f in s["fields"])+'</dl>')
        elif k=="kpis":
            # Group at most three KPI cards per row. No KPI invented by renderer.
            for i in range(0,len(s["items"]),3):
                add('<h2>المؤشرات</h2><div class="cards">'+''.join('<div class="card"><span>'+E(x["label"])+'</span><strong>'+cell(x["cell"])+'</strong></div>' for x in s["items"][i:i+3])+'</div>')
        elif k in ("table","chart"):
            t=s if k=="table" else s["fallbackTable"]
            # Section/table content is never collapsed; split by semantic rows.
            cols=t["columns"]
            for r in t["rows"]+t.get("summaryRows",[]):
                # Table layout: 4 columns per chunk; repeat required context.
                fixed=[c for c in cols if c["requiredContext"] or c["repeatOnHorizontalSplit"]]
                variable=[c for c in cols if c not in fixed]
                room=4-len(fixed)
                if room<1 and variable: raise ValueError("TABLE_CONTEXT_TOO_WIDE")
                chunks=[variable[i:i+room] for i in range(0,len(variable),room)] if variable else [[]]
                for g,chunk in enumerate(chunks,1):
                    use=[c for c in cols if c in fixed or c in chunk]
                    if not use: raise ValueError("NO_COLUMNS")
                    title=E(t["title"])+(f" · {g}/{len(chunks)}" if len(chunks)>1 else "")
                    header=''.join('<th>'+E(c["label"])+'</th>' for c in use)
                    vals=''.join('<td>'+cell(r["cells"][c["id"]])+'</td>' for c in use)
                    add('<h2>'+title+'</h2><table><thead><tr>'+header+'</tr></thead><tbody><tr>'+vals+'</tr></tbody></table>')
        elif k=="signature":
            if s["decorativeOnly"] is not True or s["blankLines"] is not True: raise ValueError("SIGNATURE_POLICY")
            # Attach blank lines to preceding block, not a signature-only page.
            if not blocks: raise ValueError("ORPHAN_SIGNATURE")
            blocks[-1]=blocks[-1].removesuffix("</section>")+'<div class="signatures">'+''.join('<div>'+E(x)+'<span></span></div>' for x in s["labels"])+'</div></section>'
        else:
            raise ValueError("UNSUPPORTED_SECTION")
    if not blocks: raise ValueError("EMPTY_MODEL")
    font64=base64.b64encode(font.read_bytes()).decode("ascii")
    prov=model["provenance"]
    watermark=prov["watermarkText"]
    if not watermark: raise ValueError("SYNTHETIC_WATERMARK_REQUIRED")
    return f'''<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><style>
@font-face{{font-family:Cairo;src:url(data:font/ttf;base64,{font64}) format("truetype");font-weight:200 1000;font-display:block}}
@page{{size:A4;margin:0}}*{{box-sizing:border-box}}html,body{{margin:0;padding:0;color:#1a2932;background:#fff;font-family:Cairo,sans-serif;font-size:10pt;line-height:1.45}}
.sheet{{width:210mm;height:296mm;padding:11mm;display:flex;flex-direction:column;break-after:page}}.sheet:last-child{{break-after:auto}}
header{{flex:none;border-top:2.5mm solid {color};padding:3mm 0 3mm;border-bottom:1px solid #d6dddd;margin-bottom:3mm}}
.brand{{font-size:9pt;color:{color};font-weight:700}}h1{{font-size:20pt;line-height:1.25;margin:1mm 0 2mm}}
.meta{{font-size:9pt;color:#46555b}}main{{flex:1;min-height:0}}
.block{{position:relative;padding:2mm 0 3mm;break-inside:avoid}}.marker{{display:block;direction:ltr;font-size:7pt;color:#54636b;text-align:left}}
h2{{font-size:12pt;color:{color};line-height:1.4;margin:0 0 1.5mm;border-right:2mm solid {color};padding-right:2mm}}
.notice{{padding:2mm 3mm;background:#f8f0de;border:1px solid #b99f63;font-size:9pt}}
dl,.cards,.signatures{{display:flex;flex-wrap:wrap;gap:2mm;margin:0}}dl div,.card,.signatures div{{flex:1;min-width:0;border:1px solid #d3dede;padding:2mm 3mm}}
dt,.card span{{font-size:9pt;color:#46555b}}dd{{margin:0;font-weight:700}}.card strong{{display:block;font-size:14pt;color:{color}}}
table{{width:100%;border-collapse:collapse;table-layout:fixed;font-size:9.5pt}}th,td{{padding:1.5mm;border:0.4pt solid #ccd6d6;vertical-align:top;overflow-wrap:anywhere}}th{{background:#eaf0ef;text-align:start}}td{{background:#fcfdfd}}
.signatures{{margin-top:4mm;font-size:9pt}}.signatures span{{display:block;border-bottom:1px solid #69777c;height:9mm}}
footer{{flex:none;height:9mm;border-top:1px solid #c9d3d4;display:flex;justify-content:space-between;align-items:center;font-size:8.5pt;margin-top:3mm}}
.counter{{direction:ltr;min-width:28mm;white-space:nowrap}}@media print{{body{{print-color-adjust:exact;-webkit-print-color-adjust:exact}}}}
</style><body><template id="page"><article class="sheet"><header><div class="brand">حلقاتي · {E(category)}</div><h1>{E(model["title"])}</h1><div class="meta">{E(prov["scopeAlias"])} · <bdi>{E(prov["period"]["from"])} — {E(prov["period"]["to"])}</bdi></div><div class="meta">{E(watermark)}</div></header><main></main><footer><span>نموذج تجريبي · لا اعتماد رسمي</span><bdi class="counter">PAGE 000 / 000</bdi></footer></article></template>
<template id="blocks">{''.join(blocks)}</template><div id="pages"></div></body></html>''',expected

PAGINATE=r"""() => {
const host=document.querySelector('#pages'), template=document.querySelector('#page'), blocks=[...document.querySelector('#blocks').content.children];
const fits=p=>{const m=p.querySelector('main'),b=m.getBoundingClientRect(),last=m.lastElementChild;return !!last&&last.getBoundingClientRect().bottom<=b.bottom+0.1;};
const newPage=()=>{const p=template.content.firstElementChild.cloneNode(true);host.append(p);return p;};
let page=newPage();
for(const block of blocks){
 const c=block.cloneNode(true),m=page.querySelector('main');m.append(c);
 if(!fits(page)){c.remove();if(!m.children.length)throw Error('BLOCK_OVERSIZE');page=newPage();page.querySelector('main').append(c);if(!fits(page))throw Error('BLOCK_OVERSIZE');}
}
const pages=[...host.children];
return pages.map((p,i)=>{
 p.querySelector('.counter').textContent='PAGE '+(i+1)+' / '+pages.length;
 if(!fits(p))throw Error('SECOND_PASS_OVERFLOW');
 const m=p.querySelector('main').getBoundingClientRect(),f=p.querySelector('footer').getBoundingClientRect();
 if(m.bottom>f.top+0.1)throw Error('FOOTER_OVERLAP');
 for(const el of p.querySelectorAll('td,th,.card,dd'))if(el.scrollWidth>el.clientWidth+1)throw Error('CELL_OVERFLOW');
 return [...p.querySelectorAll('.marker')].map(x=>x.textContent);
});
}"""
def cmd(*args): return subprocess.check_output(args,text=True)
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("models",type=Path)
    ap.add_argument("--out",type=Path,default=Path("out/catalog-pdf"))
    args=ap.parse_args();args.out.mkdir(parents=True,exist_ok=True)
    models=json.loads(args.models.read_text())
    assert len(models)==19
    font=ROOT/"source/app/src/main/assets/documents/cairo.ttf"
    results=[]
    with sync_playwright() as pw:
        browser=pw.chromium.launch()
        for name,model in models.items():
            source,expected=markup(model,font)
            p=browser.new_page();p.route("**/*",lambda route:route.abort())
            p.set_content(source);p.emulate_media(media="print")
            p.evaluate("""async()=>{const fonts=await Promise.all([document.fonts.load('400 10pt Cairo','القرآن'),document.fonts.load('700 20pt Cairo','حلقاتي')]);await document.fonts.ready;if(fonts.some(a=>!a.length||a.some(f=>f.status!=='loaded')))throw Error('FONT');}""")
            pages=p.evaluate(PAGINATE)
            assert [x for a in pages for x in a]==expected
            dest=args.out/(name+".pdf")
            p.pdf(path=str(dest),prefer_css_page_size=True,print_background=True)
            assert int(re.search(r"^Pages:\s+(\d+)",cmd("pdfinfo",str(dest)),re.M).group(1))==len(pages)
            for i,ids in enumerate(pages,1):
                txt=cmd("pdftotext","-f",str(i),"-l",str(i),"-layout",str(dest),"-")
                assert re.findall(r"ITEM\d{4}",txt)==ids,(name,i,ids)
                assert re.search(r"PAGE\s+"+str(i)+r"\s*/\s*"+str(len(pages))+r"\b",txt)
                assert re.search(r"[\u0600-\u06ff]",txt)
            fonts=cmd("pdffonts",str(dest))
            assert any("cairo" in l.lower() and re.search(r"\byes\s+yes\s+yes\b",l) for l in fonts.splitlines()),fonts
            if name in ("summary_analytic","recitation_matrix","guardian","competition","behavior_group"):
                subprocess.run(["pdftoppm","-f","1","-l","1","-r","100","-png","-singlefile",str(dest),str(args.out/name)],check=True)
            results.append({"reportType":name,"snapshotHash":model["contentHash"],"pages":len(pages),"blocks":len(expected),"sha256":hashlib.sha256(dest.read_bytes()).hexdigest(),"coverage":pages})
            print("PASS",name,"pages",len(pages),"blocks",len(expected),flush=True)
            p.close()
        browser.close()
    (args.out/"verification.json").write_text(json.dumps(results,ensure_ascii=False,indent=2))
if __name__=="__main__":main()
