package com.afrinuts.farmos.data.repository;

import android.content.Context;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Machine catalogue and audited downtime writes. Recorded stage names supply legacy entries. */
public final class MachineStore {
    public static final String[] STAGES={"Intake / storage","Calibration","Steaming / roasting","Shelling / cutting","Borma drying","Humidification","Peeling","Grading / colour sorting","Packing / metal detection"};
    public static final String[] CAUSES={"Material starvation","Power","Machine","Maintenance"};
    public static final String[] MACHINE_NAMES={"Steamer / roaster","Sheller / cutter","Borma dryer","Humidifier","Peeler","Grader / colour sorter","Packer / metal detector"};
    private static final String[] LEGACY_DEFAULTS={"Steamer 1","Sheller 1","Borma dryer 1","Humidification chamber","Peeling line","Colour sorter 1","Packing station · Metal detector"};
    public static String builtinId(int stage){return "builtin-"+stage;}
    private static boolean defaultName(int stage,String name){
        return stage>=3&&stage<=9&&(MACHINE_NAMES[stage-3].equalsIgnoreCase(name)||LEGACY_DEFAULTS[stage-3].equalsIgnoreCase(name));
    }
    private MachineStore(){}
    public static String stageLabel(int n){return n>=1&&n<=9?"Stage "+n+" of 9 — "+STAGES[n-1]:"Stage not assigned";}
    public static boolean sameDay(long a,long b){
        Calendar x=Calendar.getInstance(),y=Calendar.getInstance();x.setTimeInMillis(a);y.setTimeInMillis(b);
        return x.get(Calendar.YEAR)==y.get(Calendar.YEAR)&&x.get(Calendar.DAY_OF_YEAR)==y.get(Calendar.DAY_OF_YEAR);
    }
    public static String legacyId(long farm,int stage,String name){
        return "legacy-"+UUID.nameUUIDFromBytes((farm+":"+stage+":"+name.trim().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
    }
    public static final class Entry {
        public PlantMachineEntity machine;
        public String sourceStageRecordId="";
        public StageRecordEntity latestStage;
        public String lot="";
        public double outputKg, durationMinutes;
        public boolean stageRecordedToday;
        public boolean hasTodayData(){return stageRecordedToday || total()>0;}
        public String status(){return latestStage==null?"IDLE":"RUNNING";}
        public String throughput(){
            if(durationMinutes<=0 || outputKg<=0)return "No data yet";
            return new java.text.DecimalFormat("#,##0.#").format(outputKg*60/durationMinutes)+" kg/h";
        }
        public final List<MachineDowntimeEntity> records=new ArrayList<>();
        public final int[] minutes=new int[4];
        public int total(){int n=0;for(int x:minutes)n+=x;return n;}
    }
    public static List<Entry> catalogue(Context c,long farm,Integer onlyStage){
        AppDatabase db=AppDatabase.getInstance(c);
        Map<String,Entry> entries=new LinkedHashMap<>();
        for(PlantMachineEntity m:db.plantMachineDao().machines(farm)){
            if(onlyStage!=null&&m.stage!=onlyStage)continue;
            Entry e=new Entry();e.machine=m;entries.put(m.id,e);
        }
        // The line defines one standard machine for stages 3–9. Operational values remain unrecorded.
        for(int stage=3;stage<=9;stage++){
            if(onlyStage!=null&&stage!=onlyStage)continue;
            final int n=stage;boolean present=false;
            for(Entry e:entries.values())if(e.machine.stage==n&&defaultName(n,e.machine.name)){present=true;break;}
            if(!present&&!entries.containsKey(builtinId(stage))){Entry e=new Entry();PlantMachineEntity m=new PlantMachineEntity();
                m.id=builtinId(stage);m.farmId=farm;m.stage=stage;m.name=MACHINE_NAMES[stage-3];e.machine=m;entries.put(m.id,e);}
        }
        Map<String,QualityBatchEntity> lots=new HashMap<>();
        for(QualityBatchEntity b:db.qualityBatchDao().getBatchesByFarmId(farm))lots.put(String.valueOf(b.getId()),b);
        Map<String,StageRecordEntity> latest=new HashMap<>();
        List<StageRecordEntity> stages=db.stageRecordDao().getAll();
        for(StageRecordEntity s:stages)if(lots.containsKey(s.getBatchId())){
            StageRecordEntity prev=latest.get(s.getBatchId());
            if(prev==null||s.getStage()>prev.getStage()||(s.getStage()==prev.getStage()&&s.getDate()>prev.getDate()))latest.put(s.getBatchId(),s);
        }
        for(StageRecordEntity s:stages){
            if(!lots.containsKey(s.getBatchId())||s.getStage()<1||s.getStage()>9||s.getMachine()==null||s.getMachine().trim().isEmpty()||s.getStage()<3
                    ||(onlyStage!=null&&s.getStage()!=onlyStage))continue;
            String id=defaultName(s.getStage(),s.getMachine().trim())?builtinId(s.getStage()):legacyId(farm,s.getStage(),s.getMachine());
            Entry e=entries.get(id);
            if(e==null){
                // A manually registered machine may have a different ID but the same name and stage.
                for(Entry candidate:entries.values())if(candidate.machine.stage==s.getStage()&&candidate.machine.name.equalsIgnoreCase(s.getMachine().trim())){e=candidate;break;}
            }
            if(e==null){e=new Entry();PlantMachineEntity m=new PlantMachineEntity();m.id=id;m.farmId=farm;m.stage=s.getStage();m.name=s.getMachine().trim();e.machine=m;e.sourceStageRecordId=s.getId();entries.put(id,e);}
            if(e.sourceStageRecordId.isEmpty() && e.machine.name.equalsIgnoreCase(s.getMachine().trim()))e.sourceStageRecordId=s.getId();
            if(sameDay(s.getDate(),System.currentTimeMillis()))e.stageRecordedToday=true;
            if(sameDay(s.getDate(),System.currentTimeMillis())&&s.getOutputWeightKg()>0){
                // Only an explicitly recorded duration can support a measured rate.
                double minutes=recordedMinutes(s.getStageDataJson(),s.getStage());
                if(minutes>0){e.outputKg+=s.getOutputWeightKg();e.durationMinutes+=minutes;}
            }
            if(latest.get(s.getBatchId())==s && s.getStage()<9 && (e.latestStage==null||s.getDate()>e.latestStage.getDate())){
                e.latestStage=s;e.lot=lots.get(s.getBatchId()).getBatchNumber();
            }
        }
        for(MachineDowntimeEntity d:db.plantMachineDao().downtimes(farm)){
            Entry e=entries.get(d.machineId);
            if(e!=null)includeDowntime(e,d,System.currentTimeMillis());
        }
        List<Entry> result=new ArrayList<>(entries.values());
        result.sort(Comparator.comparingInt((Entry e)->e.machine.stage).thenComparing(e->e.machine.name,String.CASE_INSENSITIVE_ORDER));
        return result;
    }
    public static void includeDowntime(Entry entry,MachineDowntimeEntity record,long today){
        if(record.deletedAt>0)return;
        entry.records.add(record);
        if(sameDay(record.date,today))
            for(int i=0;i<CAUSES.length;i++)if(CAUSES[i].equals(record.cause))entry.minutes[i]+=record.minutes;
    }
    /** Stage forms 3, 5 and 6 record Time in hours. Explicit minute fields stay in minutes. */
    public static double recordedMinutes(String json,int stage){
        try{
            JsonObject obj=JsonParser.parseString(json).getAsJsonObject();
            for(String key:new String[]{"Duration (minutes)","Time (minutes)"}){
                if(obj.has(key)){double n=obj.get(key).getAsDouble();if(Double.isFinite(n)&&n>0)return n;}
            }
            if((stage==3||stage==5||stage==6)&&obj.has("Time")){
                double n=obj.get("Time").getAsDouble();if(Double.isFinite(n)&&n>0)return n*60;
            }
        }catch(Exception ignored){}
        return 0;
    }
    private static UserEntity user(Context c){
        SessionManager session=new SessionManager(c);
        if(!session.isLoggedIn())throw new IllegalStateException("Sign in again");
        UserEntity u=AppDatabase.getInstance(c).userDao().getUserByUid(session.getUserUid());
        if(u==null)throw new IllegalStateException("User record unavailable");
        return u;
    }
    private static void queue(AppDatabase db,String type,String id,long farm){
        SyncEntity q=db.syncDao().getSyncItemByStringId(type,id);
        if(q==null)db.syncDao().insert(new SyncEntity(type,id,String.valueOf(farm),SyncEntity.SyncAction.UPDATE));
        else {q.setStatus(SyncEntity.SyncStatus.PENDING);q.setAction(SyncEntity.SyncAction.UPDATE);q.setAttemptCount(0);q.setErrorMessage(null);db.syncDao().update(q);}
    }
    public static void saveMachine(Context c,PlantMachineEntity m){
        AppDatabase db=AppDatabase.getInstance(c);UserEntity u=user(c);
        if(!AccessMap.canManageMachines(u.getRole(),u.getBusinessRoles())||u.getFarmId()!=m.farmId)throw new IllegalStateException("Management only");
        if(m.stage<1||m.stage>9||m.name.trim().isEmpty()||m.type.trim().isEmpty()||m.installedDate<=0)throw new IllegalArgumentException("Complete all machine fields");
        m.updatedAt=System.currentTimeMillis();if(m.createdBy==null||m.createdBy.isEmpty())m.createdBy=u.getUid();
        db.runInTransaction(()->{
            for(Entry e:catalogue(c,m.farmId,m.stage))if(!e.machine.id.equals(m.id)&&e.machine.name.equalsIgnoreCase(m.name))
                throw new IllegalArgumentException("A machine with this name already exists");
            db.plantMachineDao().putMachine(m);queue(db,"plant_machines",m.id,m.farmId);
        });
        SyncManager.getInstance(c).triggerAutoSync();
    }
    public static boolean canEditDowntime(UserEntity u, MachineDowntimeEntity d) {
        if(u==null || d==null || d.deletedAt>0 || u.getFarmId()!=d.farmId
                || !AccessMap.canRecordDowntime(u.getRole(),u.getBusinessRoles()))return false;
        if(AccessMap.canManageMachines(u.getRole(),u.getBusinessRoles())
                || AccessMap.isNdcSupervisor(u.getRole(),u.getBusinessRoles())
                || u.getRole()==UserEntity.UserRole.MANAGER && AccessMap.canRecordDowntime(u.getRole(),u.getBusinessRoles()))return true;
        return u.getRole()==UserEntity.UserRole.OPERATOR && com.afrinuts.farmos.utils.PlantAssignment.allows(u,d.stage) && Objects.equals(u.getUid(),d.createdById);
    }
    private static void auditEdit(MachineDowntimeEntity d,MachineDowntimeEntity old,UserEntity u,String reason,long now){
        JsonArray history;
        try{history=JsonParser.parseString(old.historyJson).getAsJsonArray();}catch(Exception e){history=new JsonArray();}
        JsonObject audit=new JsonObject();audit.add("before",new Gson().toJsonTree(old));
        audit.addProperty("reason",reason);audit.addProperty("who",u.getName());
        audit.addProperty("uid",u.getUid());audit.addProperty("role",u.getRole().name());
        audit.addProperty("when",now);history.add(audit);
        d.createdBy=old.createdBy;d.createdById=old.createdById;d.createdAt=old.createdAt;
        d.editedBy=u.getName();d.editedById=u.getUid();d.editReason=reason;
        d.historyJson=history.toString();d.revision=old.revision+1;d.updatedAt=now;
    }
    public static void deleteDowntime(Context c,String id,long farm,int expectedRevision){
        AppDatabase db=AppDatabase.getInstance(c);UserEntity u=user(c);
        db.runInTransaction(()->{
            MachineDowntimeEntity old=db.plantMachineDao().downtime(id);
            if(old==null || old.farmId!=farm || !canEditDowntime(u,old))
                throw new IllegalStateException("You cannot delete this downtime record");
            if(old.revision!=expectedRevision)throw new IllegalStateException("Downtime changed. Reopen the record.");
            MachineDowntimeEntity d=new Gson().fromJson(new Gson().toJson(old),MachineDowntimeEntity.class);
            long now=System.currentTimeMillis();auditEdit(d,old,u,"Deleted downtime",now);d.deletedAt=now;
            db.plantMachineDao().putDowntime(d);queue(db,"machine_downtimes",id,farm);
        });
        SyncManager.getInstance(c).triggerAutoSync();
    }
    public static boolean containsRevision(MachineDowntimeEntity record,long revision,long updatedAt){
        try{
            for(com.google.gson.JsonElement item:JsonParser.parseString(record.historyJson).getAsJsonArray()){
                JsonObject before=item.getAsJsonObject().getAsJsonObject("before");
                if(before!=null && before.get("revision").getAsLong()==revision
                        && before.get("updatedAt").getAsLong()==updatedAt)return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    public static void saveDowntime(Context c,MachineDowntimeEntity d,String editReason){
        AppDatabase db=AppDatabase.getInstance(c);UserEntity u=user(c);
        if(!AccessMap.canRecordDowntime(u.getRole(),u.getBusinessRoles())||u.getFarmId()!=d.farmId
            ||(u.getRole()==UserEntity.UserRole.OPERATOR&&!com.afrinuts.farmos.utils.PlantAssignment.allows(u,d.stage)))
            throw new IllegalStateException("This machine is outside your assigned stage");
        if(d.stage<1||d.stage>9||d.minutes<=0||d.minutes>1440||!Arrays.asList(CAUSES).contains(d.cause)
            ||d.date<=0||d.date>System.currentTimeMillis()||(!"Shift A".equals(d.shift)&&!"Shift B".equals(d.shift)))
            throw new IllegalArgumentException("Check the downtime fields");
        db.runInTransaction(()->{
            boolean exists=false;
            for(Entry entry:catalogue(c,d.farmId,d.stage))if(entry.machine.id.equals(d.machineId) && entry.machine.name.equals(d.machineName)){exists=true;break;}
            if(!exists)throw new IllegalArgumentException("Machine unavailable");
            MachineDowntimeEntity old=db.plantMachineDao().downtime(d.id);
            long now=System.currentTimeMillis();
            if(old==null){
                d.createdBy=u.getName();d.createdById=u.getUid();d.createdAt=now;d.revision=1;d.updatedAt=now;
            }else{
                if(!canEditDowntime(u,old) || old.farmId!=d.farmId)
                    throw new IllegalStateException("You cannot edit this downtime record");
                if(old.revision!=d.revision)throw new IllegalStateException("Downtime changed. Reopen the record.");
                if(!Objects.equals(old.machineId,d.machineId)||old.stage!=d.stage || !Objects.equals(old.machineName,d.machineName))
                    throw new IllegalArgumentException("Machine cannot change");
                auditEdit(d,old,u,editReason==null||editReason.trim().isEmpty()?"Updated downtime":editReason.trim(),now);
                d.deletedAt=0;
            }
            db.plantMachineDao().putDowntime(d);queue(db,"machine_downtimes",d.id,d.farmId);
        });
        SyncManager.getInstance(c).triggerAutoSync();
    }
}
