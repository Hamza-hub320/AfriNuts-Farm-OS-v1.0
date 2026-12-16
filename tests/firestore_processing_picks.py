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
for uid,role in [('sup','SUPERVISOR'),('fork','FORKLIFT_OPERATOR'),('other','FORKLIFT_OPERATOR')]:
 write('users/'+uid,{'role':role,'farmId':'2' if uid=='other' else '1','isActive':True},'owner',200)
base='farms/1/'
write(base+'rcn_quality_batches/42',{'weightKg':2000.0},'owner',200)
rid='aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'
def pick(i):
 return dict(id=rid+'-'+str(i),requestId=rid,farmId=1,batchId=42,partIndex=i,totalParts=2,bags=12,kg=1000.0,sourceBin='RCN-A-01-'+str(i),stagingBin='STG-A-01-'+str(i),status='PENDING',reason=None,oldestBatch=None,requestedBy='Supervisor',requestedById='sup',shift='A',createdAt=100,updatedAt=100,confirmedAt=0,confirmedBy=None,confirmedById=None,confirmedShift=None)
def path(i):return base+'warehouse_processing_picks/'+rid+'-'+str(i)
write(path(1),pick(1),token('fork'),403)
for i in (1,2):write(path(i),pick(i),token('sup'),200)
def confirmed(i):
 p=pick(i);p.update(status='CONFIRMED',updatedAt=101,confirmedAt=101,confirmedBy='Fork',confirmedById='fork',confirmedShift='A');return p
write(path(2),confirmed(2),token('fork'),403)
write(path(1),confirmed(1),token('other'),403)
write(path(1),confirmed(1),token('fork'),200)
stage=dict(id='STAGE-'+rid+'-1',batchId='42',processingPickId=rid+'-2',stage=1,inputWeightKg=2000.0,outputWeightKg=2000.0,lossKg=0.0,operatorId='sup')
sp=base+'processing_stage_records/'+stage['id']
write(sp,stage,token('fork'),403)
write(path(2),confirmed(2),token('fork'),200)
bad=dict(stage,stage=2)
write(sp,bad,token('fork'),403)
write(sp,stage,token('fork'),200)
print('Scoped processing rules passed')
