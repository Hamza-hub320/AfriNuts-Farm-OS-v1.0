import os, json, base64, time, urllib.request, urllib.error
host = os.environ['FIRESTORE_EMULATOR_HOST']
assert host.startswith(('127.0.0.1:', 'localhost:'))
project = 'demo-farmos'
root = f'http://{host}/v1/projects/{project}/databases/(default)/documents/'
def enc(x):
    return base64.urlsafe_b64encode(json.dumps(x,separators=(',',':')).encode()).decode().rstrip('=')
def token(uid):
    now=int(time.time())
    return enc({'alg':'none','typ':'JWT'})+'.'+enc({'sub':uid,'user_id':uid,'aud':project,
        'iss':f'https://securetoken.google.com/{project}','iat':now,'exp':now+3600,'auth_time':now})+'.'
def request(path, auth, method='GET', fields=None, expected=200):
    data=None if fields is None else json.dumps({'fields':{
        k:({'booleanValue':v} if isinstance(v,bool) else {'stringValue':v}) for k,v in fields.items()}}).encode()
    req=urllib.request.Request(root+path,data,{'Authorization':'Bearer '+auth,'Content-Type':'application/json'},method=method)
    try:
        with urllib.request.urlopen(req) as r: status,body=r.status,r.read()
    except urllib.error.HTTPError as e: status,body=e.code,e.read()
    assert status==expected,(path,status,body.decode()[:500])
for uid,role,farm,active in [('owner1','OWNER','1',True),('ceo1','CEO','1',True),
                              ('manager1','MANAGER','1',True),('owner2','OWNER','2',True),
                              ('disabled','OWNER','1',False)]:
    request('users/'+uid,'owner','PATCH',{'role':role,'farmId':farm,'isActive':active})
event='farms/1/warehouse_notification_events/e1'
request(event,'owner','PATCH',{'state':'OPEN','supervisorVisible':False})
for uid,expected in [('owner1',200),('ceo1',200),('manager1',403),('owner2',403),('disabled',403)]:
    request(event,token(uid),expected=expected)
request('farms/1/warehouse_notification_events',token('owner1'),expected=200)
request(event,token('owner1'),'PATCH',{'state':'DONE'},expected=403)
print('Scoped warehouse event reads passed')
