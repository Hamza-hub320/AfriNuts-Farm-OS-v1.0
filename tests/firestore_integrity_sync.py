import os, json, base64, time, urllib.request, urllib.error

host = os.environ['FIRESTORE_EMULATOR_HOST']
assert host.startswith(('127.0.0.1:', 'localhost:'))
project = 'demo-farmos'
root = f'http://{host}/v1/projects/{project}/databases/(default)/documents/'

def encode(value):
    return base64.urlsafe_b64encode(json.dumps(value).encode()).decode().rstrip('=')

def token(uid):
    now = int(time.time())
    return encode({'alg':'none','typ':'JWT'})+'.'+encode({
        'sub':uid,'user_id':uid,'aud':project,'iss':f'https://securetoken.google.com/{project}',
        'iat':now,'exp':now+3600,'auth_time':now,'firebase':{'sign_in_provider':'custom'}
    })+'.'

def value(v):
    if v is None: return {'nullValue':None}
    if isinstance(v, bool): return {'booleanValue':v}
    if isinstance(v, int): return {'integerValue':str(v)}
    return {'stringValue':v}

def write(path, fields, auth, expected):
    req = urllib.request.Request(root+path, json.dumps({'fields':{k:value(v) for k,v in fields.items()}}).encode(),
                                 {'Content-Type':'application/json','Authorization':'Bearer '+auth}, method='PATCH')
    try:
        with urllib.request.urlopen(req) as response: code = response.status; body = response.read()
    except urllib.error.HTTPError as error: code = error.code; body = error.read()
    assert code == expected, (path, code, body[:500])

for uid, role in [('ceo','CEO'),('owner','OWNER'),('sup','SUPERVISOR'),('other','SUPERVISOR')]:
    write('users/'+uid, {'role':role,'farmId':'1','isActive':True}, 'owner', 200)
path = 'farms/1/integrity_findings/23'
finding = {'id':23,'farmId':1,'ownerId':'sup','ownerName':'Supervisor','assignedBy':'ceo','assignedAt':100,'status':'OPEN'}
write(path, finding, token('ceo'), 200)
write(path, finding, token('owner'), 200)
write(path, dict(finding, status='UNDER_REVIEW'), token('sup'), 200)
write(path, dict(finding, ownerId='other'), token('sup'), 403)
write(path, finding, token('other'), 403)
write('farms/1/integrity_findings/24', {'id':24,'status':'OPEN'}, token('ceo'), 200)
write('farms/1/integrity_findings/24', {'id':24,'status':'UNDER_REVIEW'}, token('sup'), 403)
print('Integrity rules passed: internal writes, assigned update, reassignment and unassigned denial')
