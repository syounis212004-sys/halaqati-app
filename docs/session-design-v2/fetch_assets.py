from pathlib import Path
import urllib.request, concurrent.futures
root=Path(__file__).parent/'assets'
root.mkdir(exist_ok=True)
m='10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7'
p='2b75f3ad12b420c9504ef05df8d2564a28f8500e'
base=f'https://raw.githubusercontent.com/google/material-design-icons/{m}'
pb=f'https://raw.githubusercontent.com/phosphor-icons/core/{p}'
names=['check_circle','cancel','arrow_forward','search','tune','more_vert','edit','menu_book','history','note_add','mic','check','add','remove','cloud_upload','error','keyboard_arrow_left','save','event','person','schedule','delete','close','bookmark','auto_awesome','list','restart_alt']
jobs=[(n+'.svg',f'{base}/symbols/web/{n}/materialsymbolsrounded/{n}_24px.svg') for n in names]
jobs += [('student.svg',f'{pb}/assets/duotone/user-circle-duotone.svg'),('PHOSPHOR-LICENSE.txt',f'{pb}/LICENSE'),('MATERIAL-LICENSE.txt',f'{base}/LICENSE')]
def get(job):
    name,url=job
    data=urllib.request.urlopen(url,timeout=40).read()
    if name.endswith('.svg'): assert b'<svg' in data
    (root/name).write_bytes(data)
    return name,len(data)
with concurrent.futures.ThreadPoolExecutor(max_workers=10) as ex:
    for x in ex.map(get,jobs): print(*x)
