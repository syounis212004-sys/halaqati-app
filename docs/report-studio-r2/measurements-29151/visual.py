import fitz,sys,pathlib,numpy as np
for f in sorted(pathlib.Path(sys.argv[1]).glob('true*.pdf')):
 d=fitz.open(f);e=fitz.open(f.with_name(f.name.replace('true','false')))
 assert len(d)==len(e)
 edge=0
 for i,p in enumerate(d):
  assert p.get_text()==e[i].get_text()
  assert p.get_pixmap().samples==e[i].get_pixmap().samples
  def image(page):
   pix=page.get_pixmap(matrix=fitz.Matrix(2,2))
   return np.frombuffer(pix.samples,dtype='uint8').reshape(pix.height,pix.width,3)
  a,b=image(p),image(e[i])
  assert np.array_equal(a[:,:-1],b[:,:-1]),i
  edge=max(edge,int(np.abs(a[:,-1].astype(int)-b[:,-1]).max()))
 print(f.name,len(d),'identical 72dpi pages, text, and 144dpi interior. 144dpi outermost right pixel max abs difference:',edge)
