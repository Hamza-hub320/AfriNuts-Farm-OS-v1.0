const {onDocumentWritten, onDocumentCreated} = require('firebase-functions/v2/firestore');
const {onSchedule} = require('firebase-functions/v2/scheduler');
const {onObjectFinalized} = require('firebase-functions/v2/storage');
const {onCall, HttpsError} = require('firebase-functions/v2/https');
const {initializeApp} = require('firebase-admin/app');
const {getFirestore} = require('firebase-admin/firestore');
const {getStorage} = require('firebase-admin/storage');
const {getMessaging} = require('firebase-admin/messaging');
const D = require('./domain');
const {dispatchReservations,dispatchEligible,bestDispatchBin}=require('./dispatch-bins');
const {isConfirmedDispatch} = require('./dispatch-email-trigger');
const {autoApproveExpense} = require('./expense-auto-approval');
const {reverseExpense} = require('./expense-reversal');
initializeApp();
const db=getFirestore(), farm=id=>db.collection('farms').doc(String(id));
const events=f=>f.collection('warehouse_notification_events');
const data=s=>s?.exists ? s.data() : null;
const now=()=>Date.now();
async function batch(f,id) {
  for(const c of ['rcn_quality_batches','kernel_quality_batches','quality_batches']) {
    const s=await f.collection(c).doc(String(id)).get(); if(s.exists)return s.data();
  }
  return null;
}
// Sale offers and buyer approvals store the public lot number, while warehouse
// locations and parts use the numeric batch document ID.
async function batchByReference(f, reference) {
  const direct=await batch(f,reference);
  if(direct)return direct;
  for(const collection of ['rcn_quality_batches','kernel_quality_batches','quality_batches']) {
    const found=await f.collection(collection).where('batchNumber','==',String(reference)).limit(2).get();
    if(found.size>1)throw new Error('Ambiguous warehouse batch reference');
    if(!found.empty)return found.docs[0].data();
  }
  return null;
}
async function bins(f) { return (await f.collection('warehouse_locations').get()).docs.map(d=>({...d.data(),code:d.data().code||d.id})); }
async function parts(f,id) { return (await f.collection('warehouse_parts').where('batchId','==',Number(id)).get()).docs.map(d=>d.data()).sort((a,b)=>a.partIndex-b.partIndex); }
// One-time correction from the recorded intake count supplied in fix note 32.
async function correctRecordedIntakeCount(f,b) {
  const bags=D.recordedIntakeCorrection(b);
  if(!bags || !b.id)return 0;
  const ref=f.collection('rcn_quality_batches').doc(String(b.id));
  return db.runTransaction(async tx=>{
    const snap=await tx.get(ref);
    if(!snap.exists)return 0;
    const current=snap.data();
    if(current.batchNumber!==b.batchNumber || Number(current.weightKg)!==Number(b.weightKg))return 0;
    if(Number(current.bagCount)>0)return Math.floor(Number(current.bagCount));
    tx.update(ref,{bagCount:bags,bagCountSource:'Fix note 32 — recorded intake count'});
    return bags;
  });
}
async function recordedBags(f,b) {
  if(Number(b?.bagCount)>0)return Math.floor(Number(b.bagCount));
  const corrected=await correctRecordedIntakeCount(f,b);
  if(corrected>0)return corrected;
  const stages=await f.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
  const intake=stages.docs.map(d=>d.data()).find(s=>s.stage===1);
  return Math.max(0,Math.floor(Number(D.json(intake?.stageDataJson,{})['Bag count'])||0));
}
async function writeEvent(f, trigger, b, index, total, fields) {
  if(b.kernelQcVerdict==='PASS') {
    const stages=await f.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
    const gradeStage=stages.docs.map(d=>d.data()).find(s=>s.stage===8);
    const outer=D.json(gradeStage?.stageDataJson,{});
    const mix=D.json(outer['Grade mix JSON (colour → shape → size)'],{});
    const grades=['W180','W240','W320','W450','Broken','Splits'].sort((x,y)=>(Number(mix[y])||0)-(Number(mix[x])||0));
    if(Number(mix[grades[0]])>0)fields.grade=grades[0];
  }
  if(fields.type==='PUTAWAY')fields.planVersion=3;
  const id=D.key(trigger,String(b.id),index), ref=events(f).doc(id);
  await db.runTransaction(async tx=>{
    const source=await tx.get(f.collection(b.productType==='KERNEL'?'kernel_quality_batches':'rcn_quality_batches').doc(String(b.id)));
    if(!source.exists || D.cancelled(source.data()))return;
    const old=await tx.get(ref);
    const readyRef=events(f).doc(D.key(trigger+':ready',String(b.id),index));
    const ready=old.exists && old.data().blocked && !fields.blocked ? await tx.get(readyRef) : null;
    const values={trigger,batchId:b.id,lot:b.batchNumber||String(b.id),programme:D.programme(b),
      grade:D.grade(b),partIndex:index,totalParts:total,recipientRole:'FORKLIFT_OPERATOR',
      state:'OPEN',seenAt:0,createdAt:now(),deliverySequence:0,reminderCount:0,revision:0,supervisorVisible:!!fields.blocked,...fields};
    if(ready){
      if(old.data().state!=='DONE')tx.update(ref,{state:'DONE',resolution:'UNBLOCKED'});
      if(!ready.exists)tx.create(readyRef,values);
      else if(ready.data().state==='OPEN' && fields.type==='PUTAWAY')
        tx.update(readyRef,{...fields,partIndex:index,totalParts:total});
      else if(ready.data().state==='OPEN' && fields.type==='DISPATCH' && ready.data().blocked)
        tx.update(readyRef,{...fields,blocked:false,recipientRole:'FORKLIFT_OPERATOR',supervisorVisible:false});
      return;
    }
    if(old.exists){
      if(old.data().state==='DONE')return;
      if(fields.type==='DISPATCH' && old.data().state==='OPEN' && !old.data().blocked) {
        // Older directed events omitted the buyer reference needed for recovery.
        if(old.data().buyerId!==fields.buyerId || old.data().offer!==fields.offer)
          tx.update(ref,{buyerId:fields.buyerId,offer:fields.offer});
        return;
      }
      if(fields.type==='PUTAWAY' &&
         (old.data().to!==fields.to || old.data().totalParts!==total || old.data().units!==fields.units ||
          old.data().kg!==fields.kg || old.data().estimatedUnits!==fields.estimatedUnits ||
          old.data().programme!==D.programme(b) || old.data().blocked!==fields.blocked ||
          old.data().planVersion!==fields.planVersion))
        tx.update(ref,{...fields,lot:b.batchNumber||String(b.id),programme:D.programme(b),
          partIndex:index,totalParts:total,supervisorVisible:!!fields.blocked,revision:(old.data().revision||0)+1});
      return;
    }
    tx.create(ref,values);
  });
}
async function putaway(f, b, trigger, zone, kg, actor, migration=null) {
  if(!b || D.cancelled(b) || !(kg>0))return;
  const all=await bins(f);
  // A synced historical QC record must not announce stock already stored or dispatched.
  if(all.some(l=>String(l.currentBatchId)===String(b.id) && l.zone===zone)
      && !(await parts(f,b.id)).some(p=>!p.confirmed))return;
  const allParts=await parts(f,b.id);
  const ps=allParts.filter(p=>!p.confirmed);
  // Legacy unconfirmed proposals may point to a different programme's bay.
  const validPlan=ps.every(p=>String(p.code).startsWith('PENDING-') ||
    all.some(l=>l.code===p.code && l.zone===zone && D.bayFits(l,D.programme(b),all)
      && D.fitsPart(l,Number(p.bags),Number(p.kg))));
  if(ps.length && validPlan) {
    const count=zone==='RCN'||(!b.kernelQcVerdict && zone==='HELD')?await recordedBags(f,b):0;
    const used=new Set(allParts.filter(p=>!String(p.code).startsWith('PENDING-')).map(p=>p.code));
    for(const p of ps){
      let dest=String(p.code).startsWith('PENDING-') ? D.bestBin(all.filter(l=>!used.has(l.code)&&D.bayFits(l,D.programme(b),all)),zone,D.programme(b),p.kg,p.bags) : all.find(l=>l.code===p.code);
      if(dest)used.add(dest.code);
      await writeEvent(f,trigger,b,p.partIndex,p.totalParts,{type:'PUTAWAY',
        from:b.kernelQcVerdict?'Packing area':'Intake',to:dest?.code||'',kg:p.kg,units:count?D.unitsForWeight(count,Number(b.weightKg),Number(p.kg)):p.bags,unit:zone==='FINISHED'||b.kernelQcVerdict?'cartons':'bags',
        estimatedUnits:!b.kernelQcVerdict && !count,blocked:!dest,reason:dest?'':'Needs an eligible '+D.programme(b)+' '+zone+' bin',createdBy:actor||'QC',zone});
    }
    return;
  }
  // Reserve directed bins for other open putaways, in the same way the
  // Warehouse task list reserves proposals before planning the next lot.
  const pending=await events(f).where('state','==','OPEN').get();
  const reserved=new Set(pending.docs.map(d=>d.data())
    .filter(e=>e.type==='PUTAWAY' && e.planVersion>=2 && !e.blocked
      && String(e.batchId)!==String(b.id) && e.to).map(e=>e.to));
  const capacity=all.filter(l=>l.zone===zone && D.bayFits(l,D.programme(b),all)
    && String(l.status).toLowerCase()!=='blocked' && Number(l.capacityKg)>0);
  const available=all.filter(l=>!reserved.has(l.code) && D.bayFits(l,D.programme(b),all));
  let units=0;
  if(b.kernelQcVerdict){
    const stages=await f.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
    const pack=stages.docs.map(d=>d.data()).find(s=>s.stage===9);
    units=Number(D.json(pack?.stageDataJson,{})['Carton count'])||0;
  }
  const unit=zone==='FINISHED'||b.kernelQcVerdict?'cartons':'bags';
  const bagCount=unit==='bags'?await recordedBags(f,b):0;
  const estimatedUnits=unit==='bags' && !(bagCount>0);
  if(unit==='bags')units=bagCount||D.estimatedBags(kg);
  const bin=D.bestBin(available,zone,D.programme(b),kg,bagCount);
  const from=b.kernelQcVerdict?'Packing area':'Intake';
  const split=bin?[]:D.splitBins(available,zone,D.programme(b),kg,units);
  if(!bin && !split.length && units>0){
    const partial=D.partialSplit(available.filter(l=>D.eligible(l,zone,D.programme(b),0)),capacity,units,kg);
    if(partial.length>1){
      for(let i=0;i<partial.length;i++){
        const p=partial[i];
        await writeEvent(f,trigger,b,i+1,partial.length,{type:'PUTAWAY',from,to:p.bin?.code||'',
          kg:p.kg,units:p.units,unit,estimatedUnits,provisional:true,blocked:!p.bin,
          reason:p.bin?'':'Needs an eligible '+D.programme(b)+' '+zone+' bin',
          createdBy:actor||'QC',zone});
      }
      return;
    }
  }
  if(split.length){
    for(let i=0;i<split.length;i++)await writeEvent(f,trigger,b,i+1,split.length,{type:'PUTAWAY',
      from,to:split[i].bin.code,kg:split[i].kg,units:split[i].units,unit,estimatedUnits,provisional:true,
      blocked:false,reason:'Proposed split; confirm quantities at putaway',createdBy:actor||'QC',zone,
      ...(migration?{suppressInitial:true,createdAt:migration.createdAt}:{})});
    return;
  }
  await writeEvent(f,trigger,b,1,1,{type:'PUTAWAY',from,to:bin?.code||'',kg,units,unit,estimatedUnits,
    blocked:!bin,reason:bin?'':'Needs an eligible '+D.programme(b)+' '+zone+' bin or sufficient split capacity',
    createdBy:actor||'QC',zone,...(migration?{suppressInitial:true,createdAt:migration.createdAt}:{})});
}
async function qc(f,b,kind) {
  if(!b || D.cancelled(b))return;
  if(kind==='RCN' && D.inspected(b)) {
    const zone=b.qualityGrade==='REJECT' && !['STANDARD','PREMIUM'].includes(b.regradeGrade)?'HELD':'RCN';
    await putaway(f,b,'intake:'+b.inspectionDate+':'+(b.regradeDate||0),zone,Number(b.weightKg),b.inspectedBy);
  }
  if(kind==='KERNEL' && ['PASS','FAIL'].includes(b.kernelQcVerdict)) {
    const stages=await f.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
    const packed=stages.docs.map(d=>d.data()).find(s=>s.stage===9);
    const kg=Number(packed?.outputWeightKg)||Number(b.kernelOutputKg);
    await putaway(f,b,'kernel:'+b.kernelQcDate+':'+b.kernelQcVerdict,
      b.kernelQcVerdict==='PASS'?'FINISHED':'HELD',kg,b.kernelQcBy);
  }
}
async function publishStagingProgress(f,p) {
  const ref=events(f).doc(D.key('staging-ready',p.requestId));
  await db.runTransaction(async tx=>{
    const [picks,old]=await Promise.all([
      tx.get(f.collection('warehouse_processing_picks').where('requestId','==',p.requestId)),tx.get(ref)]);
    if(old.exists)return;
    const rows=picks.docs.map(d=>d.data()).sort((a,b)=>a.partIndex-b.partIndex);
    const fields=require('./staging-ready').stagingFields(rows);
    if(!fields)return;
    const b=await tx.get(f.collection('rcn_quality_batches').doc(String(p.batchId)));
    if(!b.exists||D.cancelled(b.data()))return;
    const batch=b.data();
    tx.create(ref,{type:'STAGING_READY',recipientRole:'SUPERVISOR',supervisorVisible:true,
      state:'OPEN',seenAt:0,createdAt:now(),deliverySequence:0,reminderCount:0,revision:0,blocked:false,
      batchId:p.batchId,lot:batch.batchNumber||String(p.batchId),programme:D.programme(batch),
      grade:D.grade(batch),requestId:p.requestId,plantLine:p.plantLine||1,...fields});
  });
}
// Publish once all physical dispatch picks for an approved sale are complete.
async function publishDispatchReady(f,batchId) {
  if(batchId==null)return;
  const b=await batch(f,batchId);if(!b||D.cancelled(b))return;
  await db.runTransaction(async tx=>{
    const [notices,locations,moves,partDocs]=await Promise.all([
      tx.get(events(f).where('batchId','==',Number(batchId))),
      tx.get(f.collection('warehouse_locations').where('currentBatchId','==',Number(batchId))),
      tx.get(f.collection('location_moves').where('batchId','==',Number(batchId))),
      tx.get(f.collection('warehouse_parts').where('batchId','==',Number(batchId)))]);
    const candidates=notices.docs.map(d=>d.data()).filter(e=>e.type==='DISPATCH'&&e.buyerId&&!e.blocked)
      .sort((a,b)=>(b.createdAt||0)-(a.createdAt||0));
    if(!candidates.length)return;
    const first=candidates[0], picks=candidates.filter(e=>e.trigger===first.trigger);
    const fields=require('./dispatch-ready').dispatchFields(picks,
      locations.docs.map(d=>({...d.data(),code:d.data().code||d.id})),
      moves.docs.map(d=>d.data()),partDocs.docs.map(d=>d.data()));
    if(!fields)return;
    const offers=await tx.get(f.collection('sale_offers').where('buyerId','==',String(first.buyerId)));
    const offer=offers.docs.find(d=>{const o=d.data();return o.status==='ACCEPTED'
      && (o.batchIds||[]).map(String).includes(b.batchNumber)
      && (o.offerNumber===first.offer||d.id===first.offer);});
    if(!offer)return;
    const ref=events(f).doc(D.key('dispatch-ready',String(batchId),String(first.trigger)));
    if((await tx.get(ref)).exists)return;
    tx.create(ref,{type:'DISPATCH_READY',recipientRole:'SUPERVISOR',supervisorVisible:true,
      state:'OPEN',seenAt:0,createdAt:now(),deliverySequence:0,reminderCount:0,revision:0,blocked:false,
      batchId:b.id,lot:b.batchNumber,programme:D.programme(b),grade:D.grade(b),
      buyer:first.buyer||'',buyerId:first.buyerId,offer:first.offer,...fields});
  });
}
async function closeDispatchIfOut(f,ref) {
  await db.runTransaction(async tx=>{
    const snap=await tx.get(ref);if(!snap.exists)return;
    const a=snap.data();if(a.type!=='DISPATCH_READY'||a.state!=='OPEN')return;
    const [locations,moves]=await Promise.all([
      Promise.all((a.dispatchBins||[]).map(b=>tx.get(f.collection('warehouse_locations').doc(b.code)))),
      tx.get(f.collection('location_moves').where('batchId','==',a.batchId))]);
    if(require('./dispatch-ready').allDispatched(a.dispatchBins,locations.map(l=>l.exists?l.data():null),
      moves.docs.map(d=>d.data()),a.batchId))
      tx.update(ref,{state:'DONE',resolution:'DISPATCH_CONFIRMED',closedAt:now()});
  });
}
async function closeStagingIfReleased(f,ref) {
  await db.runTransaction(async tx=>{
    const snap=await tx.get(ref);if(!snap.exists)return;
    const a=snap.data();if(a.type!=='STAGING_READY'||a.state!=='OPEN'||!a.stagingBins?.length)return;
    const batchIds=[String(a.batchId)];
    if(Number.isSafeInteger(Number(a.batchId)))batchIds.push(Number(a.batchId));
    const [locations,moves]=await Promise.all([
      Promise.all(a.stagingBins.map(b=>tx.get(f.collection('warehouse_locations').doc(b.code)))),
      Promise.all(batchIds.map(id=>tx.get(f.collection('location_moves').where('batchId','==',id))))]);
    const audits=[...new Map(moves.flatMap(s=>s.docs).map(d=>[d.id,d])).values()].map(d=>d.data());
    // Every bin needs a post-confirmation exit audit and must be physically vacant.
    const resolution=require('./staging-ready').stagingResolution(a.stagingBins,
      locations.map(l=>l.exists?l.data():null),audits,a.batchId);
    if(resolution)tx.update(ref,{state:'DONE',resolution,closedAt:now()});
  });
}
async function processing(f,p) {
  if(!p)return;
  const b=await batch(f,p.batchId);if(!b || D.cancelled(b))return;
  const trigger='processing:'+p.requestId;
  if(p.status==='CONFIRMED'){
    await close(f,D.key(trigger,String(b.id),p.partIndex),p.confirmedBy,p.confirmedAt);
    await close(f,D.key(trigger+':ready',String(b.id),p.partIndex),p.confirmedBy,p.confirmedAt);
    await publishStagingProgress(f,p);
    return;
  }
  await writeEvent(f,trigger,b,p.partIndex,p.totalParts,{type:'PICK',from:p.sourceBin||'',to:p.stagingBin||'',
    kg:p.kg,units:p.bags,unit:'bags',blocked:p.status==='BLOCKED',
    reason:p.status==='BLOCKED'?'Needs eligible '+D.programme(b)+' Processing staging bins':'',
    createdBy:p.requestedBy||'',zone:'STAGING'});
}
async function close(f,id,who,at) {
  const ref=events(f).doc(id);
  await db.runTransaction(async tx=>{const s=await tx.get(ref);if(s.exists && s.data().state!=='DONE')
    tx.update(ref,{state:'DONE',confirmedBy:who||'Warehouse',confirmedAt:at||now()});});
}
async function suspendDispatch(f,b) {
  if(!b)return;
  const open=await events(f).where('batchId','==',b.id).where('state','==','OPEN').get();
  for(const doc of open.docs) {
    const e=doc.data();
    if(e.type==='DISPATCH' && !e.blocked)
      await doc.ref.update({blocked:true,recipientRole:'SUPERVISOR',supervisorVisible:true,
        reason:'Kernel QC PASS required'});
  }
}
async function dispatch(f, buyerId) {
  const bs=await f.collection('buyers').doc(String(buyerId)).get(); if(!bs.exists)return;
  const buyer=bs.data(), ids=D.approvedIds(buyer);if(!ids.size)return;
  const offers=await f.collection('sale_offers').where('buyerId','==',String(buyerId)).get();
  const all=await bins(f);
  for(const offer of offers.docs) {
    const o=offer.data();if(o.status!=='ACCEPTED')continue;
    for(const id of (o.batchIds||[]).map(String)) {
      if(!ids.has(id))continue;
      const b=await batchByReference(f,id);if(!b || D.cancelled(b))continue;
      const batchId=String(b.id);
      const moves=await f.collection('location_moves').where('batchId','==',Number(batchId)).get();
      if(moves.docs.some(d=>String(d.data().fromCode||'').startsWith('DSP-') && !d.data().toCode))continue;
      const source=all.filter(l=>String(l.currentBatchId)===batchId && ['RCN','FINISHED'].includes(l.zone))
        .sort((a,b)=>String(a.code).localeCompare(String(b.code)));
      // Packed stock cannot be dispatched until Kernel QC passes.
      const stages=await f.collection('processing_stage_records').where('batchId','==',batchId).get();
      const packedStage=stages.docs.map(d=>d.data()).filter(s=>s.stage===9)
        .sort((a,b)=>(b.updatedAt||b.date||0)-(a.updatedAt||a.date||0))[0];
      const packed=!!packedStage || Number(b.kernelOutputKg)>0 || !!b.kernelQcVerdict || source.some(l=>l.zone==='FINISHED');
      let packedKg=Number(packedStage?.outputWeightKg)||Number(b.kernelOutputKg)||0;
      if(packed && !packedKg) {
        const traces=await f.collection('batch_traceability').where('qualityBatchId','==',Number(batchId)).limit(1).get();
        packedKg=Number(traces.docs[0]?.data().weightKg)||0;
      }
      const cartons=Number(D.json(packedStage?.stageDataJson,{})['Carton count'])||0;
      // No directed work exists before QC PASS and a physical source.
      if((packed && b.kernelQcVerdict!=='PASS') || !source.length)continue;
      const ps=await parts(f,batchId), trigger='sale:'+offer.id;
      const bags=packed?0:await recordedBags(f,b);
      const reserved=await dispatchReservations(db,f,all,true);
      const open=await events(f).where('state','==','OPEN').get();
      const directed=new Map(open.docs.filter(d=>d.data().type==='DISPATCH' && !d.data().blocked && d.data().to)
        .map(d=>[d.id,d.data().to]));
      for(let i=0;i<source.length;i++) {
        const p=ps.find(p=>p.code===source[i].code);
        const index=p?.partIndex||i+1, total=p?.totalParts||source.length;
        const key=D.key(trigger,batchId,index), readyKey=D.key(trigger+':ready',batchId,index);
        const existing=await events(f).doc(key).get();
        if(existing.exists && existing.data().state==='DONE' && !existing.data().blocked)continue;
        const ready=existing.exists && existing.data().blocked ? await events(f).doc(readyKey).get():null;
        const current=ready?.exists?ready:existing.exists?existing:null;
        const previous=current?.data();
        const kg=Number(p?.kg)||(packed?packedKg:Number(b.weightKg));
        if(!(kg>0))continue;
        const unavailable=new Set(reserved);
        for(const [eventId,code] of directed)
          if(eventId!==key && eventId!==readyKey)unavailable.add(code);
        const priorBin=all.find(l=>l.code===previous?.to);
        const target=previous && previous.state==='OPEN' && !previous.blocked
          && dispatchEligible(priorBin,D.programme(b),kg,all,unavailable)
          ? priorBin
          : bestDispatchBin(all,D.programme(b),kg,unavailable);
        if(previous && !previous.blocked && previous.state==='OPEN') {
          if(!target) {
            await db.runTransaction(async tx=>{
              const fresh=await tx.get(current.ref);
              if(!fresh.exists || fresh.data().state!=='OPEN' || fresh.data().to!==previous.to)return;
              tx.update(current.ref,{blocked:true,supervisorVisible:true,reason:'Needs eligible Dispatch bin',
                revision:(fresh.data().revision||0)+1});
            });
            continue;
          }
          if(target.code!==previous.to || previous.buyerId!==String(buyerId) || previous.offer!==(o.offerNumber||offer.id)) {
            await db.runTransaction(async tx=>{
              const fresh=await tx.get(current.ref);
              if(!fresh.exists || fresh.data().state!=='OPEN' || fresh.data().to!==previous.to)return;
              tx.update(current.ref,{to:target.code,buyerId:String(buyerId),offer:o.offerNumber||offer.id,
                revision:(fresh.data().revision||0)+1});
            });
          }
          directed.set(current.id,target.code);
          continue;
        }
        await writeEvent(f,trigger,b,index,total,{type:'DISPATCH',from:source[i].code,to:target?.code||'',
          kg,units:p?.bags||(packed?cartons:bags),unit:packed?'cartons':'bags',
          blocked:!target,reason:target?'':'Needs eligible Dispatch bin',buyer:buyer.companyName||'',
          buyerId:String(buyerId),offer:o.offerNumber||offer.id,createdBy:'Set Export'});
        if(target)directed.set(ready?.exists?readyKey:existing.exists&&existing.data().blocked?readyKey:key,target.code);
      }
    }
  }
}
async function disposal(f,s) {
  if(!s)return;
  const audit=(D.json(s.correctionsJson,[])||[]).find(e=>e.event==='DISPOSED');if(!audit)return;
  const b=await batch(f,s.batchId);if(!b)return;
  const all=await bins(f), source=all.filter(l=>l.zone==='HELD'&&String(l.currentBatchId)===String(b.id))
    .sort((a,b)=>String(a.code).localeCompare(String(b.code))), ps=await parts(f,b.id);
  for(let i=0;i<source.length;i++) {
    const p=ps.find(p=>p.code===source[i].code);
    await writeEvent(f,'disposal:'+s.id+':'+audit.when,b,i+1,source.length,{type:'EXIT',from:source[i].code,to:'Destruction / exit',
      kg:p?.kg||b.weightKg,units:p?.bags||0,unit:b.kernelQcVerdict?'cartons':'bags',blocked:false,reason:audit.reason||'',
      createdBy:audit.who||'Disposal'});
  }
}
// Finalize the request in one transaction. All history reads precede writes.
async function cancelBatch(f, ref, requested) {
  return db.runTransaction(async tx=>{
    const current=await tx.get(ref);
    if(!current.exists)return;
    const b=current.data();
    if(b.batchStatus!=='CANCEL_PENDING' || b.cancelRequestedAt!==requested.cancelRequestedAt)return;
    const id=Number(b.id), sid=String(b.id);
    const query=(collection,field,op,value)=>f.collection(collection).where(field,op,value);
    const queries=[
      query('warehouse_parts','batchId','==',id),
      query('warehouse_locations','currentBatchId','==',id),
      query('processing_stage_records','batchId','==',sid),
      query('sale_offers','batchIds','array-contains',sid),
      query('sale_offers','batchIds','array-contains',id),
      query('revenues','batchId','==',id),
      query('invoices','batchId','==',id),
      query('location_moves','batchId','==',id),
      query('warehouse_notification_events','batchId','==',id),
      query('batch_traceability','qualityBatchId','==',id)
    ];
    const [parts,bins,stages,offers,numberOffers,revenue,invoices,moves,notices,traces]=
      await Promise.all(queries.map(q=>tx.get(q)));
    const reason=D.cancelBlock(b,{confirmed:parts.docs.some(d=>d.data().confirmed),
      occupied:!bins.empty,stage:!stages.empty,offer:!offers.empty||!numberOffers.empty,
      financial:!revenue.empty||!invoices.empty,move:!moves.empty});
    if(reason){
      tx.update(ref,{batchStatus:'ACTIVE',cancelRejectedReason:reason,updatedAt:now()});
      return;
    }
    const writes=1+parts.size+notices.size+traces.size;
    if(writes>500)throw new Error('Cancellation exceeds transaction write limit');
    const at=now();
    // Reservations are unconfirmed parts only. Never change occupied bin documents.
    for(const d of parts.docs)tx.delete(d.ref);
    for(const d of notices.docs)if(d.data().state==='OPEN')
      tx.update(d.ref,{state:'DONE',resolution:'BATCH_CANCELLED',closedAt:at});
    for(const d of traces.docs)tx.update(d.ref,{status:'CANCELLED',cancelledAt:at});
    tx.update(ref,{batchStatus:'CANCELLED',cancelledAt:at,cancelRejectedReason:null,updatedAt:at});
  });
}
exports.intake = onDocumentWritten({document:'farms/{farmId}/rcn_quality_batches/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(a?.batchStatus==='CANCEL_PENDING')return cancelBatch(farm(e.params.farmId),e.data.after.ref,a);
  if(D.cancelled(a))return;
  if(a && old?.kernelQcVerdict!==a.kernelQcVerdict && a.kernelQcVerdict!=='PASS')
    await suspendDispatch(farm(e.params.farmId),a);
  // Packing retains the original RCN document and its lot identity.
  if(a && ['PASS','FAIL'].includes(a.kernelQcVerdict)
    && (!old || a.kernelQcDate!==old.kernelQcDate||a.kernelQcVerdict!==old.kernelQcVerdict))
    await qc(farm(e.params.farmId),a,'KERNEL');
  else if(a && D.inspected(a)
    && (!old || !D.inspected(old)||a.inspectionDate!==old.inspectionDate||a.regradeDate!==old.regradeDate))
    await qc(farm(e.params.farmId),a,'RCN');
});
exports.kernel = onDocumentWritten({document:'farms/{farmId}/kernel_quality_batches/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  // Cancellation requests are handled only by the existing RCN intake trigger.
  if(D.cancelled(a))return;
  if(a && old?.kernelQcVerdict!==a.kernelQcVerdict && a.kernelQcVerdict!=='PASS')
    await suspendDispatch(farm(e.params.farmId),a);
  if(a && ['PASS','FAIL'].includes(a.kernelQcVerdict)
    && (!old || a.kernelQcDate!==old.kernelQcDate||a.kernelQcVerdict!==old.kernelQcVerdict))
    await qc(farm(e.params.farmId),a,'KERNEL');
});
exports.processing = onDocumentWritten({document:'farms/{farmId}/warehouse_processing_picks/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);if(a && (!old||a.status!==old.status))
    await processing(farm(e.params.farmId),a);
});
exports.sale = onDocumentWritten({document:'farms/{farmId}/buyers/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(a && [...D.approvedIds(a)].some(id=>!D.approvedIds(old).has(id)))await dispatch(farm(e.params.farmId),e.params.id);
});
exports.dispose = onDocumentWritten({document:'farms/{farmId}/processing_stage_records/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(a && a.correctionsJson!==old?.correctionsJson)await disposal(farm(e.params.farmId),a);
});
exports.offer = onDocumentWritten({document:'farms/{farmId}/sale_offers/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(a && a.status==='ACCEPTED' && a.buyerId && (!old||old.status!==a.status||JSON.stringify(old.batchIds)!==JSON.stringify(a.batchIds)))
    await dispatch(farm(e.params.farmId),a.buyerId);
});
exports.available = onDocumentWritten({document:'farms/{farmId}/warehouse_locations/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(a?.zone==='DISPATCH' && a.currentBatchId!=null)
    await publishDispatchReady(farm(e.params.farmId),a.currentBatchId);
  if(!a || a.currentBatchId!=null || (old && old.currentBatchId==null && old.capacityKg===a.capacityKg
      && old.status===a.status && old.programmeRestriction===a.programmeRestriction))return;
  const f=farm(e.params.farmId), all=await bins(f);
  if(old?.currentBatchId!=null){
    const notices=await events(f).where('batchId','==',old.currentBatchId).where('state','==','OPEN').get();
    for(const d of notices.docs){
      if(d.data().type==='STAGING_READY')await closeStagingIfReleased(f,d.ref);
      if(d.data().type==='DISPATCH_READY')await closeDispatchIfOut(f,d.ref);
    }
  }
  const blocked=await events(f).where('blocked','==',true).get();
  for(const doc of blocked.docs){
    const v=doc.data();if(v.state!=='OPEN')continue;
    if(v.type==='PUTAWAY'){
      const b=await batch(f,v.batchId);if(!b || D.cancelled(b))continue;
      let total=Number(b.weightKg);
      if(b.kernelQcVerdict){
        const stages=await f.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
        const pack=stages.docs.map(d=>d.data()).find(s=>s.stage===9);
        total=Number(pack?.outputWeightKg)||Number(b.kernelOutputKg);
      }
      await putaway(f,b,v.trigger,v.zone,total,v.createdBy);
    }else if(v.type==='DISPATCH' && v.buyerId) await dispatch(f,v.buyerId);
  }
});
exports.move = onDocumentCreated({document:'farms/{farmId}/location_moves/{id}',retry:true},async e=>{
  const m=e.data.data(),f=farm(e.params.farmId);
  if(m.toCode && String(m.toCode).startsWith('DSP-'))await publishDispatchReady(f,m.batchId);
  // Match the actual physical source/destination, never a generic MOVE or a label audit.
  // Historical events may store the batch ID as a string or a number.
  const ids=[String(m.batchId)];
  if(Number.isSafeInteger(Number(m.batchId)))ids.push(Number(m.batchId));
  const snapshots=await Promise.all(ids.map(id=>events(f).where('batchId','==',id).where('state','==','OPEN').get()));
  const open={docs:[...new Map(snapshots.flatMap(s=>s.docs).map(d=>[d.id,d])).values()]};
  const target=m.toCode?data(await f.collection('warehouse_locations').doc(m.toCode).get()):null;
  for(const doc of open.docs) {
    const v=doc.data(), reason=String(m.reason||'').toLowerCase();
    const part=reason.match(/(?:·|\s)(\d+) of (\d+)(?:\s|·|$)/);
    // An audited override can use a different eligible bin than the proposal.
    const putaway=v.type==='PUTAWAY' && target?.zone===v.zone && reason.includes('putaway')
      && !reason.includes('proposal') && (part?Number(part[1])===v.partIndex:v.totalParts===1 || v.to===m.toCode);
    const match=putaway
      || (v.type==='DISPATCH' && v.from===m.fromCode && m.toCode && String(m.toCode).startsWith('DSP-'))
      || (v.type==='EXIT' && v.from===m.fromCode && reason.startsWith('disposal exit'));
    if(match)await close(f,doc.id,m.movedBy,m.movedAt);
    if(v.type==='DISPATCH_READY' && !m.toCode && (v.dispatchBins||[]).some(b=>b.code===m.fromCode))
      await closeDispatchIfOut(f,doc.ref);
    if(v.type==='STAGING_READY' && (v.stagingBins||[]).some(b=>b.code===m.fromCode)
        && require('./staging-ready').stagingExitKind(m.reason))
      await closeStagingIfReleased(f,doc.ref);
  }
});
exports.plan = onDocumentWritten({document:'farms/{farmId}/warehouse_parts/{id}',retry:true},async e=>{
  const p=data(e.data.after);if(!p || !p.code)return;
  const f=farm(e.params.farmId),b=await batch(f,p.batchId);if(!b || D.cancelled(b))return;
  const trigger=b.kernelQcVerdict ? 'kernel:'+b.kernelQcDate+':'+b.kernelQcVerdict
    : 'intake:'+b.inspectionDate+':'+(b.regradeDate||0);
  if(String(p.code).startsWith('DSP-'))await publishDispatchReady(f,p.batchId);
  // Part confirmation can sync before the movement or without its audit write.
  // Close only this part's directed event, including the unblocked replacement.
  if(p.confirmed){
    for(const t of [trigger,trigger+':ready'])
      await close(f,D.key(t,String(b.id),p.partIndex),p.confirmedBy,p.confirmedAt);
    return;
  }
  if(!p.proposal)return;
  // Only a QC-triggered batch may acquire split task events.
  if(!(await events(f).doc(D.key(trigger,String(b.id),1)).get()).exists)return;
  const count=b.kernelQcVerdict?0:await recordedBags(f,b);
  await writeEvent(f,trigger,b,p.partIndex,p.totalParts,{type:'PUTAWAY',from:b.kernelQcVerdict?'Packing area':'Intake',to:p.code,kg:p.kg,units:count?D.unitsForWeight(count,Number(b.weightKg),Number(p.kg)):p.bags,estimatedUnits:!b.kernelQcVerdict && !count,provisional:false,
    unit:b.kernelQcVerdict?'cartons':'bags',blocked:false,reason:'',createdBy:'Warehouse',
    zone:b.kernelQcVerdict?(b.kernelQcVerdict==='PASS'?'FINISHED':'HELD'):'RCN'});
  if(p.partIndex===1){
    const prior=await events(f).where('batchId','==',b.id).get();
    for(const doc of prior.docs){
      const e=doc.data();
      if(e.trigger===trigger && e.state==='OPEN' && e.partIndex>p.totalParts)
        await close(f,doc.id,'Updated putaway plan',now());
    }
  }
});
// Initial task delivery is driven by event creation. Scheduled reminders are
// delivered by remind itself so each run can report actual FCM sends.
async function sendWarehouseEvent(f,farmId,eventId,a,seq,reminderRef=null) {
  const revision=a.revision||0;
  const roles=['STAGING_READY','DISPATCH_READY'].includes(a.type)?['SUPERVISOR']:seq>0||a.blocked?['FORKLIFT_OPERATOR','SUPERVISOR']:['FORKLIFT_OPERATOR'];
  const tokens=await f.collection('warehouse_push_tokens').get();
  let sent=0;
  for(const t of tokens.docs) {
    const token=t.data(); if(!roles.includes(token.role))continue;
    const receipt=reminderRef?.collection('reminder_receipts').doc(D.key(seq,token.token));
    if(receipt && (await receipt.get()).exists)continue;
    if(reminderRef){
      const current=data(await reminderRef.get());
      if(!current||current.state!=='OPEN'||current.blocked)break;
    }
    const u=data(await db.collection('users').doc(token.uid).get());
    if(!u||u.isActive===false||u.role!==token.role||String(u.farmId)!==farmId)continue;
    const type=String(a.type||'').toUpperCase();
    const title=type==='DISPATCH_READY'?'In Dispatch — ready to confirm':type==='STAGING_READY'?'Lot in staging — ready for crew':a.blocked?'Warehouse task blocked':seq>0?(a.seenAt?'Seen, not confirmed':'Not yet seen'):
      ({PUTAWAY:'New putaway task',PICK:'New pick task',DISPATCH:'Dispatch pick',EXIT:'Exit pick'})[type]||'New warehouse task';
    const lot=D.shortLot(a.lot,a.programme);
    const body=type==='DISPATCH_READY'?[lot,(a.dispatchBins||[]).map(b=>b.code).join(', '),a.units+' '+a.unit+' · '+a.kg+' kg',a.buyer,a.offer].filter(Boolean).join(' · '):type==='STAGING_READY'?[lot,(a.stagingBins||[]).map(b=>b.code).join(', '),
      a.units+' bags · '+Number(a.kg).toLocaleString('en-US')+' kg','Line '+(a.plantLine||1)].join(' · '):[lot,'Part '+a.partIndex+' of '+a.totalParts,
      D.quantity(a),a.kg+' kg',
      (a.from||(type==='PUTAWAY'?'Intake':'Source'))+' → '+(a.to||'No bin yet'),a.programme,a.grade,a.blocked?a.reason:''].filter(Boolean).join(' · ');
    const payload={uid:token.uid,type:'warehouse_task',eventId,farmId,
      batchId:String(a.batchId),taskType:type,partIndex:String(a.partIndex),totalParts:String(a.totalParts),
      lot,units:String(a.units|| (a.unit==='bags'?D.estimatedBags(a.kg):0)),unit:String(a.unit||''),kg:String(a.kg||0),
      estimatedUnits:String(!!a.estimatedUnits||(!a.units&&a.unit==='bags')),
      programme:String(a.programme||''),grade:String(a.grade||''),sourceBin:String(a.from||(a.type==='PUTAWAY'?'Intake':'Source')),
      to:String(a.to||''),zone:String(a.zone||''),reason:String(a.reason||''),
      seen:String(!!a.seenAt),createdAt:String(a.createdAt||0),
      delivery:revision+'-'+seq,reminderCount:String(a.reminderCount||0),title,body,blocked:String(!!a.blocked),
      ...(type==='DISPATCH_READY'?{dispatchBins:JSON.stringify(a.dispatchBins||[]),buyer:String(a.buyer||''),offer:String(a.offer||'')}:{}),
      ...(type==='STAGING_READY'?{plantLine:String(a.plantLine||1),stagingBins:JSON.stringify(a.stagingBins||[])}:{})};
    // Firestore triggers can be redelivered. Claim each staging delivery before
    // sending so concurrent invocations cannot send the same notification twice.
    const stagingReceipt=['STAGING_READY','DISPATCH_READY'].includes(type)?
      events(f).doc(eventId).collection('staging_push_receipts').doc(D.key(token.token)):null;
    if(stagingReceipt){
      const claimed=await db.runTransaction(async tx=>{
        if((await tx.get(stagingReceipt)).exists)return false;
        tx.create(stagingReceipt,{claimedAt:now()});return true;
      });
      if(!claimed)continue;
    }
    try {
      await getMessaging().send(D.warehouseMessage(token.token,title,body,payload));
      sent++;
      if(receipt)await receipt.set({sentAt:now()});
    }
    catch(err) {
      if(stagingReceipt)await stagingReceipt.delete();
      if(['messaging/registration-token-not-registered','messaging/invalid-registration-token'].includes(err.code))
        await t.ref.delete();
      else throw err;
    }
  }
  return sent;
}

exports.deliver = onDocumentWritten({document:'farms/{farmId}/warehouse_notification_events/{id}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(process.env.FUNCTIONS_EMULATOR==='true')return;
  if(!a||a.state!=='OPEN'||(!old && a.suppressInitial))return;
  const revision=a.revision||0,seq=a.deliverySequence||0;
  // The scheduler owns reminder deliveries, including retries.
  if(old && (old.deliverySequence||0)!==seq)return;
  if(old && (old.revision||0)===revision)return;
  await sendWarehouseEvent(farm(e.params.farmId),e.params.farmId,e.params.id,a,seq);
});
exports.remind = onSchedule('* * * * *',async()=>{
  const {randomUUID}=require('node:crypto');
  const stats={eventsScanned:0,remindersSent:0,tokensSent:0,errors:0};
  try {
    const repair=await require('./dispatch-repair').repairDispatch(db,batchByReference,dispatch);
    console.log('Dispatch repair',JSON.stringify(repair));
    if(repair.errors)stats.errors+=repair.errors;
  }catch(err){stats.errors++;console.error('Dispatch recovery failed',err.message);}
  // Repair previously recorded Plant verdicts without requiring QC re-entry.
  try {
    const repair=await require('./kernel-repair').repairKernelQc(db,qc);
    console.log('Kernel QC repair',JSON.stringify(repair));
  }catch(err){stats.errors++;console.error('Kernel QC repair scan failed',err.message);}
  try {
    // Farm documents need not exist for their subcollections to exist.
    // Discover open events directly, including orphaned parent paths.
    const allOpen=await db.collectionGroup('warehouse_notification_events').where('state','==','OPEN').get();
    const groups=new Map();
    for(const doc of allOpen.docs){
      const ref=doc.ref.parent.parent;
      if(!ref || ref.parent.id!=='farms')continue;
      if(!groups.has(ref.path))groups.set(ref.path,{id:ref.id,ref,docs:[]});
      groups.get(ref.path).docs.push(doc);
    }
    for(const f of groups.values()) {
      const open={docs:f.docs};
      // Reconcile only currently open staging notices before reminder claims. This
      // also heals previously stale rows after deploy without a manual Firestore edit.
      for(const doc of open.docs){
        if(doc.data().type!=='STAGING_READY')continue;
        try{await closeStagingIfReleased(f.ref,doc.ref);}
        catch(err){stats.errors++;console.error('Staging event reconciliation failed',doc.id,err.message);}
      }
      // Preserve the legacy plan repair, but do not let a failed repair prevent
      // reminders for unrelated tasks.
      const repaired=new Set(),legacy=[];
      for(const doc of open.docs){
        const a=doc.data(),key=String(a.batchId)+':'+a.trigger;
        if(a.type!=='PUTAWAY'||a.planVersion===3||repaired.has(key))continue;
        repaired.add(key);
        try {
          const b=await batch(f.ref,a.batchId);
          if(b&&a.zone)legacy.push({a,b});
        }catch(err){stats.errors++;console.error('Warehouse plan lookup failed',doc.id,err.message);}
      }
      legacy.sort((x,y)=>(Number(x.b.processingDate)||0)-(Number(y.b.processingDate)||0)
        ||String(x.a.batchId).localeCompare(String(y.a.batchId)));
      for(const {a,b} of legacy){
        try {
          let kg=Number(b.weightKg);
          if(b.kernelQcVerdict){
            const stages=await f.ref.collection('processing_stage_records').where('batchId','==',String(b.id)).get();
            const pack=stages.docs.map(d=>d.data()).find(s=>s.stage===9);
            kg=Number(pack?.outputWeightKg)||Number(b.kernelOutputKg);
          }
          await putaway(f.ref,b,a.trigger,a.zone,kg,a.createdBy);
        }catch(err){stats.errors++;console.error('Warehouse plan repair failed',a.batchId,err.message);}
      }
      const bagCounts=new Map();
      for(const doc of open.docs){
        const event=doc.data();
        if(['STAGING_READY','DISPATCH_READY'].includes(event.type))continue;
        if(event.type==='PUTAWAY' && event.unit==='bags' && event.estimatedUnits!==false){
          try {
            const id=String(event.batchId);
            if(!bagCounts.has(id)){
              const b=await batch(f.ref,id);
              bagCounts.set(id,b?await recordedBags(f.ref,b):0);
            }
            const count=bagCounts.get(id);
            if(count>0 && event.partIndex>0 && event.totalParts>=event.partIndex){
              const b=await batch(f.ref,id);
              const units=D.unitsForWeight(count,Number(b?.weightKg),Number(event.kg));
              const kg=Number(b?.weightKg);
              await doc.ref.update({units,...(kg>0?{kg:kg/count*units}:{}),estimatedUnits:false});
            }
          }catch(err){stats.errors++;console.error('Recorded bag reconciliation failed',doc.id,err.message);}
        }
        stats.eventsScanned++;
        const lease=randomUUID();
        try {
          const claim=await db.runTransaction(async tx=>{
            const s=await tx.get(doc.ref);if(!s.exists)return null;
            const a=s.data();if(a.state!=='OPEN')return null;
            const clock=now(),plan=D.reminderPlan(a,s.createTime,clock);
            if(!plan)return null;
            const update={reminderAnchorAt:plan.anchor,reminderCount:plan.count};
            // A delayed run publishes one reminder, even if several intervals elapsed.
            // The next interval starts at publication, avoiding a catch-up burst.
            if(plan.sendDue && !a.reminderPendingSequence){
              update.deliverySequence=plan.generation+1;
              update.reminderCount=plan.count+1;
              update.supervisorVisible=true;
              update.remindedAt=clock;
              update.reminderPendingSequence=plan.generation+1;
            }
            const pending=update.reminderPendingSequence||a.reminderPendingSequence||0;
            if(!pending || Number(a.reminderLeaseUntil||0)>clock){
              if(a.reminderAnchorAt!==plan.anchor || a.reminderCount!==plan.count)tx.update(doc.ref,update);
              return null;
            }
            update.reminderLease=lease;
            update.reminderLeaseUntil=clock+120000;
            tx.update(doc.ref,update);
            return {...a,...update};
          });
          if(!claim)continue;
          // Recheck confirmation immediately before sending.
          const latest=data(await doc.ref.get());
          if(!latest||latest.state!=='OPEN'||latest.blocked)continue;
          const count=process.env.FUNCTIONS_EMULATOR==='true'?0:
            await sendWarehouseEvent(f.ref,f.id,doc.id,claim,claim.reminderPendingSequence,doc.ref);
          if(count>0)stats.remindersSent++;
          stats.tokensSent+=count;
          await db.runTransaction(async tx=>{
            const s=await tx.get(doc.ref);
            if(s.exists && s.data().reminderLease===lease)
              tx.update(doc.ref,{reminderSentSequence:claim.reminderPendingSequence,
                reminderPendingSequence:0,reminderLease:'',reminderLeaseUntil:0});
          });
        }catch(err){
          stats.errors++;
          console.error('Warehouse reminder failed',f.id,doc.id,err.message);
          await db.runTransaction(async tx=>{
            const s=await tx.get(doc.ref);
            if(s.exists && s.data().reminderLease===lease)
              tx.update(doc.ref,{reminderLease:'',reminderLeaseUntil:0});
          }).catch(err=>console.error('Reminder lease release failed',err.message));
        }
      }
    }
  } finally {
    console.log('Warehouse reminder run',JSON.stringify(stats));
  }
});
exports.cleanupTokens = onDocumentWritten({document:'users/{uid}',retry:true},async e=>{
  const a=data(e.data.after),old=data(e.data.before);
  if(!old||!['FORKLIFT_OPERATOR','SUPERVISOR'].includes(old.role))return;
  if(a && a.isActive!==false && a.role===old.role && String(a.farmId)===String(old.farmId))return;
  const q=await farm(old.farmId).collection('warehouse_push_tokens').where('uid','==',e.params.uid).get();
  await Promise.all(q.docs.map(d=>d.ref.delete()));
});

async function runExpenseAutoApproval(farmId,expenseId){
  return autoApproveExpense({db,bucket:getStorage().bucket(),farmId,expenseId});
}
exports.expenseAutoApproval = onDocumentWritten({
  document:'farms/{farmId}/expense_records/{id}',retry:true
},async event=>{
  const after=event.data?.after;if(!after?.exists)return;
  return runExpenseAutoApproval(event.params.farmId,event.params.id);
});
exports.expenseReceiptAutoApproval = onObjectFinalized({retry:true},async event=>{
  const path=String(event.data?.name||'');
  const match=/^farms\/([^/]+)\/expense_attachments\/([^/]+)\//.exec(path);
  if(!match)return;
  return runExpenseAutoApproval(match[1],match[2]);
});

exports.reverseExpense = onCall(async request=>{
  if(!request.auth)throw new HttpsError('unauthenticated','Sign in before reversing an expense.');
  const farmId=String(request.data?.farmId||''),expenseId=String(request.data?.expenseId||''),reason=String(request.data?.reason||'').trim();
  if(!/^\d+$/.test(farmId)||!expenseId||!reason)throw new HttpsError('invalid-argument','Farm, expense and typed reason are required.');
  const profile=data(await db.collection('users').doc(request.auth.uid).get());
  if(!profile||profile.isActive===false||String(profile.farmId)!==farmId)throw new HttpsError('permission-denied','You cannot reverse expenses for this farm.');
  const roles=Array.isArray(profile.businessRoles)?profile.businessRoles.map(String):String(profile.businessRoles||'').split(',');
  const chief=profile.role==='OWNER'||profile.role==='CEO'||(profile.role==='MANAGER'&&roles.some(role=>role.trim().toUpperCase()==='CFO'));
  const capacity=profile.role==='MANAGER'?'CFO':'CEO';
  if(!chief)throw new HttpsError('permission-denied','Only a chief can reverse an expense.');
  try{return await reverseExpense({db,farmId,expenseId,actorUid:request.auth.uid,actorName:profile.name||profile.displayName||'',capacity,reason});}
  catch(error){throw new HttpsError('failed-precondition',error.message||'Expense reversal could not be completed.');}
});

// Dispatch confirmation writes an outbound location move after the warehouse
// transaction. The portal validates that move and the approved sale before mail.
exports.dispatchEmail = onDocumentCreated({
  document: 'farms/{farmId}/location_moves/{id}', retry: true,
  serviceAccount: '579490867111-compute@developer.gserviceaccount.com',
}, async e => {
  const m = e.data?.data();
  if (!isConfirmedDispatch(m)) return;
  const {GoogleAuth} = require('google-auth-library');
  const url = 'https://www.afrinutsexport.com/.netlify/functions/dispatchEmail';
  const client = await new GoogleAuth().getIdTokenClient(url);
  const headers = await client.getRequestHeaders();
  const response = await fetch(url, {
    method: 'POST', headers: {...Object.fromEntries(headers), 'Content-Type': 'application/json'},
    body: JSON.stringify({farmId: e.params.farmId, moveId: e.params.id}),
  });
  if (!response.ok) throw new Error('Dispatch email endpoint returned ' + response.status);
  const result = await response.json();
  if (result.ok !== true) throw new Error('Dispatch email endpoint is not ready');
});

// Notify finance chiefs when a receipt reversal leaves a dispatched sale short.
exports.financeReceiptReversalAlert = onDocumentCreated({
  document:'farms/{farmId}/finance_audit_events/{id}', retry:true
}, async e => {
  const a=data(e.data);
  if(!a || a.kind!=='RECEIPT_REVERSED_AFTER_DISPATCH')return;
  const f=farm(e.params.farmId);
  const tokens=await f.collection('warehouse_push_tokens').get();
  for(const t of tokens.docs) {
    const token=t.data(), u=data(await db.collection('users').doc(token.uid).get());
    if(!u || u.isActive===false || String(u.farmId)!==e.params.farmId)continue;
    const roles=Array.isArray(u.businessRoles)?u.businessRoles:String(u.businessRoles||'').split(',');
    if(!['OWNER','CEO'].includes(u.role) && !(u.role==='MANAGER' && roles.some(r=>String(r).trim().toUpperCase()==='CFO')))continue;
    const claim=e.data.ref.collection('push_receipts').doc(D.key(token.token));
    const claimed=await db.runTransaction(async tx=>{
      if((await tx.get(claim)).exists)return false;
      tx.create(claim,{claimedAt:now()});return true;
    });
    if(!claimed)continue;
    try {
      await getMessaging().send({token:token.token,notification:{
        title:'Receipt reversed after dispatch',
        body:'Review the sale payment audit for '+String(a.saleId||'the sale')+'.'
      },data:{type:'finance_reversal',saleId:String(a.saleId||'')}});
    } catch(err) {
      await claim.delete();
      if(['messaging/registration-token-not-registered','messaging/invalid-registration-token'].includes(err.code))
        await t.ref.delete();
      else throw err;
    }
  }
});
