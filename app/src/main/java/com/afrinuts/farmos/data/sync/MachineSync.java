package com.afrinuts.farmos.data.sync;

import android.content.Context;
import android.util.Log;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.firebase.firestore.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Role-scoped machine downloads. Local writes use the normal sync queue. */
public final class MachineSync {
    private final Context app;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private ListenerRegistration machines, downtime;
    public MachineSync(Context context){app=context.getApplicationContext();}
    public void start(long farm, java.util.Set<Integer> stages, boolean operator){
        stop();

        FirebaseFirestore fs=FirebaseFirestore.getInstance();
        DocumentReference base=fs.collection("farms").document(String.valueOf(farm));
        Query mq=base.collection("plant_machines"), dq=base.collection("machine_downtimes");
        if(operator){
            java.util.List<Integer> allowed=new java.util.ArrayList<>();
            for(int stage=2;stage<=9;stage++) if(stages.isEmpty()||stages.contains(stage)) allowed.add(stage);
            mq=mq.whereIn("stage",allowed); dq=dq.whereIn("stage",allowed);
        }
        machines=mq.addSnapshotListener((snap,error)->{
            if(error!=null){Log.w("MachineSync","Machine download failed",error);return;}
            if(snap==null || snap.getMetadata().isFromCache())return;
            io.execute(()->{
                PlantMachineDaoAccess.applyMachines(AppDatabase.getInstance(app),snap,farm);
            });
        });
        downtime=dq.addSnapshotListener((snap,error)->{
            if(error!=null){Log.w("MachineSync","Downtime download failed",error);return;}
            if(snap==null || snap.getMetadata().isFromCache())return;
            io.execute(()->PlantMachineDaoAccess.applyDowntime(AppDatabase.getInstance(app),snap,farm));
        });
    }
    public void stop(){if(machines!=null){machines.remove();machines=null;}if(downtime!=null){downtime.remove();downtime=null;}}
    public void close(){stop();io.shutdown();}
    private static final class PlantMachineDaoAccess {
        static void applyMachines(AppDatabase db,QuerySnapshot snap,long farm){
            for(DocumentChange ch:snap.getDocumentChanges()){
                if(ch.getType()==DocumentChange.Type.REMOVED)continue;
                try{
                    PlantMachineEntity remote=ch.getDocument().toObject(PlantMachineEntity.class);
                    if(remote==null || remote.farmId!=farm)continue;
                    PlantMachineEntity local=db.plantMachineDao().machine(remote.id);
                    if(local==null || remote.updatedAt>local.updatedAt)db.plantMachineDao().putMachine(remote);
                }catch(Exception e){Log.w("MachineSync","Invalid machine record",e);}
            }
        }
        static void applyDowntime(AppDatabase db,QuerySnapshot snap,long farm){
            for(DocumentChange ch:snap.getDocumentChanges()){
                if(ch.getType()==DocumentChange.Type.REMOVED)continue;
                try{
                    MachineDowntimeEntity remote=ch.getDocument().toObject(MachineDowntimeEntity.class);
                    if(remote==null || remote.farmId!=farm)continue;
                    MachineDowntimeEntity local=db.plantMachineDao().downtime(remote.id);
                    if(local==null || remote.revision>local.revision)db.plantMachineDao().putDowntime(remote);
                }catch(Exception e){Log.w("MachineSync","Invalid downtime record",e);}
            }
        }
    }
}
