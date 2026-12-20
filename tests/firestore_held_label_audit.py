import os, json, base64, time, urllib.request, urllib.error
host=os.environ['FIRESTORE_EMULATOR_HOST']
assert host.startswith(('127.0.0.1:', 'localhost:'))
project='demo-farmos'
root=f'http://{host}/v1/projects/{project}/databases/(default)/documents/'
def enc(x):
    return base64.urlsafe_b64encode(json.dumps(x,separators=(',',':')).encode()).decode().rstrip('=')
def token(uid):
    now=int(time.time())
    return enc({'alg':'none','typ':'JWT'})+'.'+enc({'sub':uid,'user_id':uid,'aud':project,
        'iss':f'https://securetoken.google.com/{project}','iat':now,'exp':now+3600,'auth_time':now})+'.'
def request(path, auth, method='GET', fields=None, expected=200):
    def value(v):
        if isinstance(v,bool): return {'booleanValue':v}
        if isinstance(v,int): return {'integerValue':str(v)}
        return {'stringValue':v}
    data=None if fields is None else json.dumps({'fields':{k:value(v) for k,v in fields.items()}}).encode()
    req=urllib.request.Request(root+path,data,{'Authorization':'Bearer '+auth,'Content-Type':'application/json'},method=method)
    try:
        with urllib.request.urlopen(req) as r: status,body=r.status,r.read()
    except urllib.error.HTTPError as e: status,body=e.code,e.read()
    assert status==expected,(path,status,body.decode()[:500])
for uid,role,farm in [('qc','QC_OFFICER','1'),('other','QC_OFFICER','2'),('driver','FORKLIFT_OPERATOR','1')]:
    request('users/'+uid,'owner','PATCH',{'role':role,'farmId':farm,'isActive':True})
request('farms/1/warehouse_locations/HELD-O01-01-1','owner','PATCH',{'zone':'HELD','currentBatchId':2})
request('farms/1/warehouse_locations/FIN-O01-01-1','owner','PATCH',{'zone':'FINISHED','currentBatchId':2})
base={'batchId':2,'fromCode':'HELD-O01-01-1','toCode':'HELD-O01-01-1','reason':'HELD_LABEL snapshot'}
request('farms/1/location_moves/good',token('qc'),'PATCH',base)
request('farms/1/location_moves/other',token('other'),'PATCH',base,403)
request('farms/1/location_moves/bad',token('qc'),'PATCH',dict(base,reason='Move'),403)
request('farms/1/location_moves/wrong',token('qc'),'PATCH',dict(base,batchId=3),403)
request('farms/1/location_moves/ready',token('qc'),'PATCH',dict(base,fromCode='FIN-O01-01-1',toCode='FIN-O01-01-1'),403)
request('farms/1/location_moves/good',token('qc'),'PATCH',base,403)
print('Scoped Held label audit rules passed')
