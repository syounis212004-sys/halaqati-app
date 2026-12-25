"""Offline PNG renderer. Requires Pillow (RAQM), CairoSVG; uses the app's actual Cairo variable TTF."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, features
import cairosvg, io
R=Path(__file__).resolve().parent
FONT=R/'../../source/app/src/main/res/font/cairo.ttf'
assert features.check_feature('raqm') and FONT.is_file()
S=2; W=390; H=844
out=R/'previews';out.mkdir(exist_ok=True)
dark=dict(bg='#101916',surface='#1b2924',line='#35463e',text='#eff7f2',muted='#aebeb5',green='#8ad4b3',greenbg='#214537',red='#f3a7a5',redbg='#462d2d',gold='#e3c88b')
light=dict(bg='#f4f6f2',surface='#ffffff',line='#d7e1da',text='#18362b',muted='#4e665a',green='#186749',greenbg='#d8eee2',red='#a53538',redbg='#f9e3e2',gold='#795c1d')
class Screen:
 def __init__(self,p=dark):
  self.p=p; self.im=Image.new('RGB',(W*S,H*S),p['bg']);self.d=ImageDraw.Draw(self.im)
  self.txt(18,14,'1:14',12,'text',True,'lm',False);self.txt(372,14,'100%',12,'text',True,'rm',False)
  self.rect(145,829,100,4,2,'muted')
 def color(self,c):return self.p.get(c,c)
 def rect(self,x,y,w,h,r=0,fill='surface',outline=None):
  self.d.rounded_rectangle(tuple(round(v*S) for v in (x,y,x+w,y+h)),radius=r*S,fill=self.color(fill),outline=self.color(outline) if outline else None,width=S)
 def line(self,x,y,x2,y2,c='line',w=1):self.d.line((x*S,y*S,x2*S,y2*S),fill=self.color(c),width=w*S)
 def txt(self,x,y,t,z=14,c='text',bold=False,anchor='rm',rtl=True):
  f=ImageFont.truetype(str(FONT),z*S,layout_engine=ImageFont.Layout.RAQM)
  if bold:f.set_variation_by_axes([700,0][:len(f.get_variation_axes())])
  self.d.text((x*S,y*S),t,font=f,fill=self.color(c),anchor=anchor,direction='rtl' if rtl else 'ltr',language='ar' if rtl else 'en')
 def icon(self,n,x,y,z=24,c='text'):
  data=(R/'assets'/f'{n}.svg').read_text().replace('currentColor',self.color(c))
  if 'fill=' not in data.split('>')[0]:data=data.replace('<svg','<svg fill="'+self.color(c)+'"',1)
  a=Image.open(io.BytesIO(cairosvg.svg2png(bytestring=data.encode(),output_width=z*S,output_height=z*S))).convert('RGBA')
  self.im.paste(a,(round(x*S),round(y*S)),a)
 def header(self,title,sub=None,act='more_vert'):
  self.icon('arrow_forward',350,42,24);self.txt(332,49,title,21,bold=True)
  if sub:self.txt(332,71,sub,12,'muted')
  self.icon(act,16,43,24);self.line(0,89,390,89)
 def button(self,x,y,w,label,icon=None,fill='green',fg='bg'):
  self.rect(x,y,w,48,12,fill,'line' if fill in ('surface','bg') else None)
  self.txt(x+w/2+(12 if icon else 0),y+24,label,14,fg,True,'mm')
  if icon:self.icon(icon,x+10,y+13,22,fg)
 def footer(self,primary,secondary=None,icon=None):
  self.rect(0,758,390,68,0,'bg');self.line(0,758,390,758)
  self.button(126 if secondary else 12,768,252 if secondary else 366,primary,icon)
  if secondary:self.button(12,768,106,secondary,fill='bg',fg='text')
 def identity(self):
  self.icon('student',330,101,44,'green');self.txt(320,113,'أحمد سالم عبد الله',18,bold=True);self.txt(320,137,'الحفظ العام · جلسة اليوم',12,'muted')
 def steps(self,i,y=177):
  self.line(66,y+15,324,y+15,'line',2)
  for j,(x,t) in enumerate(zip([324,195,66],['المقرر','التسميع','الاعتماد'])):
   self.rect(x-16,y,32,32,16,'green' if j==i else 'greenbg' if j<i else 'bg','green' if j<=i else 'line')
   if j<i:self.icon('check',x-10,y+6,20,'green')
   else:self.txt(x,y+16,str(j+1),14,'bg' if j==i else 'muted',True,'mm',False)
   self.txt(x,y+47,t,12,'green' if j==i else 'muted',True,'mm')
 def action(self,y,title,sub,n):
  self.icon(n,344,y+12,24,'green');self.txt(332,y+19,title,15,bold=True)
  if sub:self.txt(332,y+40,sub,12,'muted')
  self.icon('keyboard_arrow_left',14,y+18,20,'muted');self.line(12,y+58,378,y+58)
 def save(self,name):self.im.save(out/(name+'.png'))
names=['أحمد سالم عبد الله','إبراهيم سامي محمد','باسم حسن علي','تامر سمير أحمد','جمال أحمد خالد','حسام محمود سالم','خالد محمود عبد الرحمن','سامي محمد حسن','علي يوسف سالم','محمد عادل حسن']
states=['حاضر','لم يُرصد','غائب','لم يُرصد','غائب بعذر','سُمّع','لم يُرصد','لم يُرصد','لم يُرصد','حاضر']
def roster(name,collapsed=False,p=dark):
 s=Screen(p);s.header('جلسة اليوم',None if collapsed else '22 ديسمبر 2026 · تسميع · جارية','edit')
 y=91
 if not collapsed:
  for x,t,v,c in [(333,'حاضر','3','green'),(240,'غائب','1','red'),(150,'معذور','1','gold'),(57,'نشاط','1','text')]:
   s.txt(x,108,v,21,c,True,'mm',False);s.txt(x,132,t,12,'muted',anchor='mm')
  s.line(12,144,378,144);s.rect(12,153,366,44,12,'surface','line');s.icon('search',341,163,23,'muted');s.txt(331,175,'ابحث عن طالب',14,'muted');y=201
 s.txt(375,y+14,'الطلاب  ·  10',15,bold=True);s.icon('tune',16,y+4,20,'green');s.txt(73,y+14,'الكل',12,'green');
 if collapsed:s.icon('search',83,y+4,20,'green')
 y+=31
 for n,st in zip(names,states):
  if y+60>758:break
  s.rect(12,y,366,60,13,'surface','line');s.icon('student',335,y+12,35,'green')
  s.txt(328,y+20,n,14,bold=True);s.txt(328,y+42,st+' · طبيعي',11,'muted')
  for x,label,ico,c,bg,sel in [(66,'حاضر','check_circle','green','greenbg',st in ('حاضر','سُمّع')),(14,'غائب','cancel','red','redbg',st=='غائب')]:
   s.rect(x+2,y+6,48,48,11,bg if sel else 'surface',c if sel else 'line');s.icon(ico,x+15,y+10,22,c);s.txt(x+26,y+43,label,10,c,True,'mm')
  y+=66
 s.footer('إنهاء الجلسة','خروج مؤقت','check');s.save(name)
roster('01-roster');roster('02-roster-collapsed',True);roster('09-roster-light',p=light)
s=Screen();s.header('جلسة الطالب');s.identity()
for x,t,n in [(258,'حاضر','check_circle'),(135,'طبيعي','person'),(12,'ملاحظة','note_add')]:s.button(x,152,120,t,n,'surface','green')
s.steps(0,213)
s.rect(12,275,366,45,11,'surface','line');s.rect(196,279,178,37,9,'green');s.txt(285,298,'حفظ',14,'bg',True,'mm');s.txt(100,298,'مراجعة',14,'text',True,'mm')
s.rect(12,331,366,224,15,'surface','line');s.rect(374,342,3,202,1,'gold');s.icon('auto_awesome',338,343,22,'gold');s.txt(330,354,'المقرر الذكي اليوم',14,'gold',True);s.txt(357,382,'آخر تسميع · 21 ديسمبر 2026',12,'muted');s.txt(357,406,'حفظ جديد · الزمر 57–67',14);s.line(27,422,362,422);s.txt(357,442,'مقرر الحفظ اليوم',12,'muted');s.txt(357,469,'من سورة الزمر آية 68',20,bold=True);s.txt(357,496,'إلى سورة ص آية 15',20,bold=True);s.txt(357,535,'1.93 صفحة',13,'green',True);s.button(24,503,127,'تعديل المقرر','edit','greenbg','green')
s.action(565,'مراجعة المواضع السابقة','أخطاء الطالب السابقة','history');s.action(629,'إجراءات الطالب','لم يُسمّع · السجلات · الواجب','list');s.footer('تسميع الحفظ',icon='mic');s.save('03-student-duty')
s=Screen();s.header('تعديل المقرر','أحمد سالم عبد الله');s.rect(12,106,366,48,11,'surface','line')
for x,t in zip([333,242,150,59],['آية','صفحات','سور','أجزاء']):
 if t=='آية':s.rect(x-43,110,86,40,9,'green')
 s.txt(x,130,t,14,'bg' if t=='آية' else 'text',True,'mm')
s.txt(378,178,'اتجاه الحفظ / التقدم',16,bold=True);s.button(196,198,182,'من الناس إلى البقرة',fill='green');s.button(12,198,178,'من البقرة إلى الناس',fill='surface',fg='text');s.txt(378,267,'بعد نهاية السورة تنتقل إلى السورة السابقة رقمًا،',12,'muted');s.txt(378,288,'مع بقاء الآيات تصاعدية داخل السورة.',12,'muted');s.txt(378,321,'فلترة السور حسب الجزء',15,bold=True)
for i in range(7):
 x=330-i*52;s.rect(x,343,47,41,9,'greenbg' if i==0 else 'surface','line');s.txt(x+23,364,str(24+i),13,'green' if i==0 else 'text',True,'mm',False)
for x,y,l,v in [(200,397,'سورة البداية','39. الزمر'),(12,397,'سورة النهاية','38. ص'),(200,482,'من آية','68'),(12,482,'إلى آية','15')]:
 s.rect(x,y,178,73,12,'surface','line');s.txt(x+164,y+18,l,12,'muted');s.txt(x+164,y+47,v,17,bold=True);s.icon('keyboard_arrow_left',x+10,y+37,23,'muted')
s.rect(12,572,366,108,14,'surface','line');s.txt(360,591,'المقرر القرآني',12,'muted');s.txt(360,622,'الزمر 68 — ص 15',22,bold=True);s.txt(360,652,'1.93 صفحة',13,'green',True);s.footer('اعتماد الاختيار','إلغاء','check');s.save('04-picker')
def evalbox(s,y):
 s.rect(12,y,366,91,15,'greenbg','line');s.txt(357,y+22,'التقييم التلقائي',12,'muted');s.txt(357,y+57,'ممتاز',25,'green',True);s.txt(32,y+23,'السلامة',12,'muted',anchor='lm');s.txt(32,y+59,'100%',26,'green',True,'lm',False)
s=Screen();s.header('جلسة الطالب');s.identity();s.steps(1);s.rect(12,245,366,91,14,'surface','line');s.txt(360,262,'حفظ · المقرر القرآني',12,'muted');s.txt(360,291,'الزمر 68 — ص 15',20,bold=True);s.txt(360,316,'1.93 صفحة',12,'green')
s.action(346,'تعليم الأخطاء والتلقين','فتح المصحف الحالي بأدواته','menu_book');s.action(409,'مراجعة المواضع السابقة','مصحف الطالب','history');s.txt(378,490,'العدادات اليدوية',15,bold=True)
for x,t in [(200,'الأخطاء'),(12,'التلقين')]:
 s.rect(x,511,178,82,12,'surface','line');s.txt(x+164,529,t,12,'muted');s.rect(x+122,545,39,39,10,'greenbg');s.icon('add',x+130,553,23,'green');s.rect(x+14,545,39,39,10,'greenbg');s.icon('remove',x+22,553,23,'green');s.txt(x+88,565,'0',25,bold=True,anchor='mm',rtl=False)
evalbox(s,605);s.footer('مراجعة التسميع',icon='check');s.save('05-recitation')
s=Screen();s.header('جلسة الطالب');s.identity();s.steps(2);evalbox(s,245);s.rect(12,348,366,170,15,'surface','line');s.txt(359,367,'المقرر القرآني · حفظ',12,'muted');s.txt(359,395,'الزمر 68 — ص 15',20,bold=True)
for y,t,v in [(427,'الكمية','1.93 صفحة'),(461,'الأخطاء','0'),(495,'التلقين','0')]:
 s.line(27,y-16,363,y-16);s.txt(359,y,t,14);s.txt(29,y,v,14,bold=True,anchor='lm')
s.action(526,'مراجعة المقرر','','edit');s.action(586,'تعديل الرصد','','menu_book');s.rect(12,655,366,82,12,'surface','line');s.txt(359,677,'ملاحظة المحفظ (اختياري)',12,'muted');s.footer('حفظ التسميع','إلغاء','save');s.save('06-review')
s=Screen();s.header('إجراءات الطالب','أحمد سالم عبد الله');s.txt(378,109,'الحضور',16,bold=True)
for x,y,t,n in [(200,130,'حاضر','check_circle'),(12,130,'غائب','cancel'),(200,183,'غائب بعذر','event'),(12,183,'متأخر','schedule')]:s.button(x,y,178,t,n,'surface','red' if t=='غائب' else 'green')
s.txt(378,255,'السلوك',16,bold=True)
for x,y,w,t in [(267,274,111,'ممتاز'),(150,274,111,'جيد'),(12,274,132,'طبيعي'),(200,329,178,'يحتاج انتباه'),(12,329,178,'تنبيه')]:s.button(x,y,w,t,fill='greenbg' if t=='طبيعي' else 'surface',fg='green' if t=='طبيعي' else 'text')
s.action(389,'ملاحظة الطالب','السلوك · الدرجة · الواجب · ولي الأمر','note_add');s.action(451,'لم يُسمّع','رصد الحالة دون تسميع','bookmark');s.txt(378,536,'التسميعات المسجلة',16,bold=True);s.rect(12,551,366,132,14,'surface','line');s.txt(358,573,'حفظ · الزمر 57–67',15,bold=True);s.txt(358,601,'ممتاز · 0 خطأ · 0 تلقين',12,'muted');s.button(200,620,164,'تعديل','edit','greenbg','green');s.button(26,620,162,'حذف','delete','redbg','red');s.footer('رجوع');s.save('07-student-actions')
s=Screen();s.header('نظام الأيقونات');s.txt(378,111,'Material Symbols Rounded · Phosphor',12,'muted',rtl=False)
items=[('student','الطالب'),('check_circle','حاضر'),('cancel','غائب'),('menu_book','المصحف'),('mic','تسميع'),('history','المواضع'),('edit','تعديل'),('note_add','ملاحظة'),('save','حفظ'),('tune','فلترة'),('cloud_upload','مزامنة'),('error','تعذر الحفظ')]
for i,(n,t) in enumerate(items):
 x=258-(i%3)*123;y=135+(i//3)*135;s.rect(x,y,120,120,13,'surface','line');s.icon(n,x+39,y+13,42,'red' if n in ('cancel','error') else 'green');s.txt(x+60,y+72,t,14,bold=True,anchor='mm');s.txt(x+60,y+94,n,10,'muted',anchor='mm',rtl=False)
s.save('08-icons')
s=Screen();s.header('تقييم الطالب','جلسة درس');s.identity();s.txt(378,164,'التقييم العام',16,bold=True)
for i,t in enumerate(['التقييم العام','الالتزام','الاستماع والانتباه','المشاركة والتفاعل','السلوك','الاستيعاب']):
 y=184+i*89;s.rect(12,y,366,81,12,'surface','line');s.txt(360,y+17,t,14,bold=True)
 for j in range(5):
  x=310-j*65;s.rect(x,y+34,48,40,10,'greenbg' if j==3 else 'bg','green' if j==3 else 'line');s.txt(x+24,y+54,str(j+1),15,'green' if j==3 else 'muted',True,'mm',False)
s.footer('رجوع');s.save('10-education')
s=Screen();s.header('تقييم التلاوة','أحمد سالم عبد الله');s.steps(1,110);s.action(179,'تعليم أخطاء التلاوة والتصحيحات','المصحف الحالي','menu_book');s.txt(378,255,'أخطاء اللحن الجلي',16,bold=True)
for i,t in enumerate(['الكلمات','الحروف','الحركات']):
 x=258-i*123;s.rect(x,277,120,80,12,'surface','line');s.txt(x+60,293,t,12,'muted',anchor='mm');s.icon('add',x+88,317,22,'green');s.icon('remove',x+10,317,22,'green');s.txt(x+60,328,'0',20,bold=True,anchor='mm',rtl=False)
for i,t in enumerate(['المخارج والصفات','أحكام التجويد','الوقف والابتداء']):
 y=367+i*74;s.txt(378,y+10,t,14,bold=True)
 for j in range(5):
  x=310-j*65;s.rect(x,y+26,48,36,9,'greenbg' if j==4 else 'surface','line');s.txt(x+24,y+44,str(j+1),14,'green' if j==4 else 'muted',True,'mm',False)
s.action(592,'التصحيحات السابقة','مراجعة التصحيحات والالتزام بها','history');s.txt(378,670,'هل راجع الطالب الورد؟',15,bold=True);s.button(200,690,178,'نعم',fill='greenbg',fg='green');s.button(12,690,178,'لا',fill='surface',fg='text');s.footer('مراجعة التسميع','حفظ مسودة','check');s.save('11-tilawah')
print('Rendered',len(list(out.glob('*.png'))),'PNGs with Cairo / RAQM')
