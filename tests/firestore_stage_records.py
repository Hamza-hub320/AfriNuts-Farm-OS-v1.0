import os,json,base64,time,urllib.request,urllib.error
host=os.environ['FIRESTORE_EMULATOR_HOST']
assert host.startswith(('127.0.0.1:', 'localhost:'))
project='demo-farmos'
root=f'http://{host}/v1/projects/{project}/databases/(default)/documents/'
def enc(x):
 return base64.urlsafe_b64encode(json.dumps(x,separators=(',',':')).encode()).decode().rstrip('=')
def token(uid):
 now=int(time.time())
 return enc({'alg':'none','typ':'JWT'})+'.'+enc({'sub':uid,'user_id':uid,'aud':project,'iss':f'https://securetoken.google.com/{project}','iat':now,'exp':now+3600,'auth_time':now,'firebase':{'sign_in_provider':'custom'}})+'.'
def val(x):
 if x is None:return {'nullValue':None}
 if isinstance(x,bool):return {'booleanValue':x}
 if isinstance(x,int):return {'integerValue':str(x)}
 if isinstance(x,float):return {'doubleValue':x}
 return {'stringValue':x}
def write(path,data,auth,expected):
 req=urllib.request.Request(root+path,json.dumps({'fields':{k:val(v) for k,v in data.items()}}).encode(),{'Content-Type':'application/json','Authorization':'Bearer '+auth},method='PATCH')
 try:
  with urllib.request.urlopen(req) as r: code=r.status; body=r.read()
 except urllib.error.HTTPError as e:code=e.code;body=e.read()
 print(path,code)
 if code!=expected:raise AssertionError(body.decode()[:1500])

for uid,role,farm in [('op','OPERATOR','1'),('sup','SUPERVISOR','1'),('other','OPERATOR','2')]:
 write('users/'+uid,{'role':role,'farmId':farm,'isActive':True},'owner',200)
base='farms/1/'
write(base+'rcn_quality_batches/42',{'weightKg':2000.0},'owner',200)
def stage(i,uid):
 return dict(id='s'+str(i),batchId='42',stage=i,operatorId=uid,inputWeightKg=1000.0,outputWeightKg=900.0,lossKg=100.0,stageDataJson='{}')
def path(i):return base+'processing_stage_records/s'+str(i)
write(path(2),stage(2,'op'),token('op'),200)
write(path(4),stage(4,'op'),token('op'),200)
corrected=stage(4,'op');corrected['stageDataJson']='{"Uncut (%)":"2"}'
write(path(4),corrected,token('op'),200)
write(path(3),stage(3,'sup'),token('sup'),200)
write(path(5),stage(5,'op'),token('other'),403)
write(path(5),stage(5,'sup'),token('op'),403)
bad=stage(5,'op');bad['inputWeightKg']=-1.0
write(path(5),bad,token('op'),403)
bad=stage(5,'op');bad['batchId']='missing'
write(path(5),bad,token('op'),403)
bad=dict(corrected,batchId='other')
write(path(4),bad,token('op'),403)
write(base+'rcn_quality_batches/42',{'weightKg':999.0},token('op'),403)
write('users/sup',{'role':'OWNER','farmId':'1','isActive':True},token('op'),403)
req=urllib.request.Request(root+path(2),headers={'Authorization':'Bearer '+token('op')},method='DELETE')
try:
 with urllib.request.urlopen(req) as r:status=r.status
except urllib.error.HTTPError as e:status=e.code
assert status==403,status
print('Scoped stage rules passed')
