#!/usr/bin/env python3
# HTTP smoke against disposable a12_fixture only. No production URL or credentials.
import base64, hashlib, hmac, json, os, time, uuid, urllib.request, urllib.error, subprocess
BASE='http://127.0.0.1:18080'
SECRET=os.environ['FIXTURE_JWT_SECRET'].encode()
def ident(label): return str(uuid.UUID(hashlib.md5(label.encode()).hexdigest()))
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b'=').decode()
def jwt(label):
    a=b64(b'{"alg":"HS256","typ":"JWT"}')
    b=b64(json.dumps({'sub':ident(label),'role':'authenticated','exp':int(time.time())+300},separators=(',',':')).encode())
    return a+'.'+b+'.'+b64(hmac.new(SECRET,(a+'.'+b).encode(),hashlib.sha256).digest())
def call(path,label=None,method='GET',payload=None,prefer=None):
    headers={'Accept':'application/json'}
    if label: headers['Authorization']='Bearer '+jwt(label)
    if payload is not None: headers['Content-Type']='application/json'
    if prefer: headers['Prefer']=prefer
    req=urllib.request.Request(BASE+path,method=method,data=json.dumps(payload).encode() if payload is not None else None,headers=headers)
    try:
        with urllib.request.urlopen(req,timeout=10) as res:
            raw=res.read(); return res.status,json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        raw=e.read()
        try: body=json.loads(raw)
        except ValueError: body=raw.decode(errors='replace')
        return e.code,body
def expect(ok,message):
    if not ok: raise AssertionError(message)
    print('PASS:',message)
def students(label):
    status,body=call('/students?select=id',label)
    expect(status==200 and isinstance(body,list),'student endpoint returns array: '+label)
    return {x['id'] for x in body}
def delta(label,cursor=None):
    status,body=call('/rpc/rc_mobile_delta_v2',label,'POST',{'p_dataset':'students','p_cursor':cursor,'p_from':None,'p_to':None})
    expect(status==200 and isinstance(body,dict),'delta V2 HTTP response: '+label)
    return body
def sql(query):
    # Hardwired disposable container; never execute on production.
    return subprocess.check_output(['docker','exec','a12-http-db','psql','-X','-At','-U','postgres','-d','a12_fixture','-v','ON_ERROR_STOP=1','-c',query],text=True).strip()
expect(sql('select current_database()')=='a12_fixture','isolated fixture database')
for _ in range(60):
    try:
        s,_=call('/'); 
        if s in (200,401,403): break
    except (urllib.error.URLError,TimeoutError): pass
    time.sleep(1)
else: raise AssertionError('PostgREST unavailable')
for label in ['admin-frozen','guardian-frozen','guardian-inactive','guardian-pending']:
    s,p=call('/profiles?select=id,role,active,frozen,approval_status&id=eq.'+ident(label),label)
    expect(s==200 and isinstance(p,list) and len(p)==1,'blocked actor can retrieve own status: '+label)
    expect(not students(label),'blocked actor cannot read roster: '+label)
    expect(delta(label).get('fallback_required') is True,'blocked actor delta fail closed: '+label)
expect(students('teacher-A')=={ident('sA')},'teacher A scoped roster')
expect(students('teacher-B')=={ident('sB')},'teacher B scoped roster')
expect(students('owner')=={ident('sA'),ident('sB'),ident('sI')},'platform owner cross-association access')
active=delta('teacher-A');expect(active.get('fallback_required') is False and active.get('snapshot') is True,'active V2 snapshot preserved')
owner=delta('owner');expect(owner.get('fallback_required') is False,'owner V2 accessible')
old=delta('admin-A')
expect(old.get('fallback_required') is False,'ordinary admin active before freeze')
sql("update public.profiles set frozen=true where id='"+ident('admin-A')+"'::uuid")
expect(not students('admin-A'),'revoked ordinary admin loses HTTP roster access')
expect(delta('admin-A',old.get('cursor')).get('fallback_required') is True,'old cursor rejected after freeze')
sql("update public.profiles set frozen=false where id='"+ident('admin-A')+"'::uuid")
expect(ident('sA') in students('admin-A'),'unfreeze restores scoped access')
expect(delta('admin-A').get('fallback_required') is False,'unfreeze permits fresh V2 snapshot')
for name in ['b1_shadow_meta','b2_mobile_delta_v3']:
    s,_=call('/rpc/'+name,'teacher-A','POST',{})
    expect(s in (401,403,404),'dormant private function unavailable via HTTP: '+name)
expect(sql("select count(*) from pg_trigger t join pg_proc p on p.oid=t.tgfoid where p.proname in ('b1_capture_global_event','b1_capture_recitation_scope','b1_invalidate_shadow') and t.tgenabled in ('O','A')")=='0','B1 no active shadow triggers')
print('A12/B1/B2 HTTP CONTRACT VERIFIED — isolated PostgREST, synthetic identities only')
