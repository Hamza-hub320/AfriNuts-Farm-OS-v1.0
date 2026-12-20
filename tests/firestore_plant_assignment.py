import os, json, base64, time, urllib.request, urllib.error
host=os.environ["FIRESTORE_EMULATOR_HOST"]
assert host.startswith(("127.0.0.1:", "localhost:"))
project="demo-farmos"
root=f"http://{host}/v1/projects/{project}/databases/(default)/documents/"
def enc(x):
    return base64.urlsafe_b64encode(json.dumps(x,separators=(",",":")).encode()).decode().rstrip("=")
def token(uid):
    now=int(time.time())
    return enc({"alg":"none","typ":"JWT"})+"."+enc({"sub":uid,"user_id":uid,"aud":project,
        "iss":f"https://securetoken.google.com/{project}","iat":now,"exp":now+3600,"auth_time":now})+"."
def value(x):
    if isinstance(x,bool): return {"booleanValue":x}
    if isinstance(x,int): return {"integerValue":str(x)}
    if isinstance(x,list): return {"arrayValue":{"values":[value(v) for v in x]}}
    if x is None: return {"nullValue":None}
    return {"stringValue":x}
def request(path,auth,method="GET",data=None,expected=200):
    body=None if data is None else json.dumps({"fields":{k:value(v) for k,v in data.items()}}).encode()
    req=urllib.request.Request(root+path,body,{"Content-Type":"application/json","Authorization":"Bearer "+auth},method=method)
    try:
        with urllib.request.urlopen(req) as r: status,body=r.status,r.read()
    except urllib.error.HTTPError as e: status,body=e.code,e.read()
    assert status==expected,(path,status,body.decode()[:600])
for uid,fields in [("all",{"plantLine":1,"plantStages":[],"plantStage":None}),
                   ("seven",{"plantLine":1,"plantStages":[7],"plantStage":7}),
                   ("legacy",{"plantStage":7})]:
    request("users/"+uid,"owner","PATCH",dict(role="OPERATOR",farmId=1,isActive=True,**fields))
for stage in (7,8):
    request(f"farms/1/plant_machines/m{stage}","owner","PATCH",{"stage":stage})
for uid,stage,status in [("all",7,200),("all",8,200),("seven",7,200),("seven",8,403),("legacy",7,200),("legacy",8,403)]:
    request(f"farms/1/plant_machines/m{stage}",token(uid),expected=status)
request("users/seven",token("seven"),"PATCH",
        {"role":"OPERATOR","farmId":1,"isActive":True,"plantLine":1,"plantStages":[],"plantStage":None},403)
def query(uid, stages, expected):
    url=f"http://{host}/v1/projects/{project}/databases/(default)/documents/farms/1:runQuery"
    payload={"structuredQuery":{"from":[{"collectionId":"plant_machines"}],
      "where":{"fieldFilter":{"field":{"fieldPath":"stage"},"op":"IN","value":value(stages)}}}}
    req=urllib.request.Request(url,json.dumps(payload).encode(),
        {"Content-Type":"application/json","Authorization":"Bearer "+token(uid)},method="POST")
    try:
        with urllib.request.urlopen(req) as r: status,body=r.status,r.read()
    except urllib.error.HTTPError as e: status,body=e.code,e.read()
    assert status==expected,(uid,stages,status,body.decode()[:600])
query("all",list(range(2,10)),200)
query("seven",[7],200)
query("seven",[7,8],403)
print("Scoped plant assignment rules passed")
