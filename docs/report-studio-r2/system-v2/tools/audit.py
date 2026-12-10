import subprocess,re,json,concurrent.futures,pathlib,fitz,sys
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
def failure_count(results,expected_names):
 names=[x.get('file') for x in results]
 failures=len(expected_names-set(names))+len(set(names)-expected_names)+len(names)-len(set(names))
 for x in results:
  if ('error' in x or not x.get('cairo_embedded') or not x.get('pages') or
      x.get('nonempty_text_pages')!=x.get('pages') or x.get('footer_sequences')!=x.get('pages') or
      x.get('out_of_page_words') or x.get('sparse_body_pages')):failures+=1
 return failures

def main():
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:r=list(ex.map(audit,sorted(base.glob('*.pdf'))))
 pathlib.Path('docs/report-studio-r2/system-v2/pdf-audit.json').write_text(json.dumps(r,ensure_ascii=False,indent=2))
 families=('summary_compact','summary_analytic','recitation_matrix','recitation_log','weekly','monthly','plans','individual','guardian','student_trend','attendance','behavior_individual','behavior_group','points','leaders','awards','program','course_completion','competition')
 expected={f'{family}-{size}.pdf' for family in families for size in ('short','medium','long')}
 expected.update({'custom-A3.pdf','matrix-121x31.pdf','matrix-200x31.pdf','matrix-44-A3.pdf','matrix-44-economy.pdf','matrix-44x31.pdf','state-cached.pdf','state-empty.pdf','state-partial.pdf','state-unknown.pdf','summary-compact-A5.pdf','summary-compact-letter.pdf','summary_analytic-medium-mono.pdf'})
 failures=failure_count(r,expected)
 print('files',len(r),'errors',sum('error'in x for x in r),'cairo_embedded',sum(x.get('cairo_embedded',False) for x in r),'empty_text_pages',sum(x.get('pages',0)-x.get('nonempty_text_pages',0) for x in r),'files_with_out_of_page_words',sum(bool(x.get('out_of_page_words',[])) for x in r),'footer_mismatches',sum(x.get('pages',0)-x.get('footer_sequences',0) for x in r),'sparse_body_pages',sum(len(x.get('sparse_body_pages',[])) for x in r),'failures',failures)
 return 1 if failures else 0

if __name__=='__main__':sys.exit(main())
