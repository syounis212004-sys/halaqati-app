import subprocess,re,json,concurrent.futures,pathlib,fitz
base=pathlib.Path('docs/report-studio-r2/system-v2/pdf')
def audit(p):
 try:
  info=subprocess.check_output(['pdfinfo',str(p)],text=True);pages=int(re.search(r'^Pages:\s+(\d+)',info,re.M).group(1));fonts=subprocess.check_output(['pdffonts',str(p)],text=True);t=subprocess.check_output(['pdftotext','-layout',str(p),'-'],text=True);spl=t.split('\f');nonempty=sum(bool(x.strip()) for x in spl)
  fontlines=[line for line in fonts.splitlines()[2:] if 'Cairo' in line];embedded=bool(fontlines) and all(len(line.split())>=5 and line.split()[-5]=='yes' for line in fontlines)
  doc=fitz.open(p);sparse=[]; outside=[]
  for i,page in enumerate(doc,1):
   box=page.rect;clip=fitz.Rect(24,24,box.width-24,box.height-32);text=page.get_text('text',clip=clip);n=len(re.sub(r'\s+','',text))
   if n<70:sparse.append({'page':i,'body_characters':n})
   for word in page.get_text('words'):
    x0,y0,x1,y1,txt,*_=word
    if x0 < -0.5 or y0 < -0.5 or x1 > box.width+0.5 or y1 > box.height+0.5:
     if len(outside)<20:outside.append({'page':i,'text':txt,'bounds':[round(x0,1),round(y0,1),round(x1,1),round(y1,1)]})
  doc.close()
  return {'file':p.name,'pages':pages,'cairo':'Cairo' in fonts,'cairo_embedded':embedded,'out_of_page_words':outside,'nonempty_text_pages':nonempty,'footer_sequences':sum(bool(re.search(rf'\b{i}\s*/\s*{pages}\b',x[-500:])) for i,x in enumerate(spl[:pages],1)),'sparse_body_pages':sparse}
 except Exception as e:return {'file':p.name,'error':str(e)}
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:r=list(ex.map(audit,sorted(base.glob('*.pdf'))))
pathlib.Path('docs/report-studio-r2/system-v2/pdf-audit.json').write_text(json.dumps(r,ensure_ascii=False,indent=2));print('files',len(r),'errors',sum('error'in x for x in r),'cairo',sum(x.get('cairo',False) for x in r),'empty_text_pages',sum(x.get('pages',0)-x.get('nonempty_text_pages',0) for x in r),'cairo_embedded',sum(x.get('cairo_embedded',False) for x in r),'files_with_out_of_page_words',sum(bool(x.get('out_of_page_words',[])) for x in r),'footer_mismatches',sum(x.get('pages',0)-x.get('footer_sequences',0) for x in r),'sparse_body_pages',sum(len(x.get('sparse_body_pages',[])) for x in r))
