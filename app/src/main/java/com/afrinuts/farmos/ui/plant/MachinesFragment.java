package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.repository.MachineStore;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.*;
import static com.afrinuts.farmos.ui.plant.MachineUi.*;

public class MachinesFragment extends Fragment {
    private long farm;
    private Integer stage;
    private boolean allowed,operator;
    private String roles="",selected;
    private LinearLayout list;
    private int generation;
    private ScrollView scroll;
    private com.afrinuts.farmos.data.sync.MachineSync sync;
    static MachinesFragment newInstance(long farm){MachinesFragment f=new MachinesFragment();Bundle b=new Bundle();b.putLong("farm",farm);f.setArguments(b);return f;}
    @Override public void onCreate(@Nullable Bundle b){super.onCreate(b);farm=requireArguments().getLong("farm");
        if(b!=null)selected=b.getString("selected");}
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state){
        Context c=requireContext();scroll=new ScrollView(c);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        scroll.setPadding(dp(c,8),dp(c,8),dp(c,8),dp(c,72));list=column(c);scroll.addView(list);return scroll;
    }
    @Override public void onViewCreated(@NonNull View v,@Nullable Bundle b){
        AppDatabase db=AppDatabase.getInstance(requireContext());
        db.plantMachineDao().observeMachines(farm).observe(getViewLifecycleOwner(),x->refresh());
        db.plantMachineDao().observeDowntimes(farm).observe(getViewLifecycleOwner(),x->refresh());
        db.qualityBatchDao().getBatchesByFarmIdLiveData(farm).observe(getViewLifecycleOwner(),x->refresh());
        db.getInvalidationTracker().addObserver(observer);
        refresh();
    }
    private final androidx.room.InvalidationTracker.Observer observer=new androidx.room.InvalidationTracker.Observer("processing_stage_records"){
        @Override public void onInvalidated(Set<String> tables){if(getActivity()!=null)getActivity().runOnUiThread(()->refresh());}
    };
    @Override public void onDestroyView(){AppDatabase.getInstance(requireContext()).getInvalidationTracker().removeObserver(observer);list=null;super.onDestroyView();}
    @Override public void onSaveInstanceState(@NonNull Bundle b){super.onSaveInstanceState(b);b.putString("selected",selected);}
    @Override public void onStart(){super.onStart();refresh();}
    @Override public void onStop(){if(sync!=null){sync.close();sync=null;}super.onStop();}
    void refresh(){
        if(!isAdded()||list==null)return;
        final Context app=requireContext().getApplicationContext();final int g=++generation;
        new Thread(()->{
            SessionManager session=new SessionManager(app);UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(session.getUserUid());
            boolean ok=u!=null&&u.getFarmId()==farm&&AccessMap.canViewMachines(u.getRole(),u.getBusinessRoles());
            boolean op=u!=null&&u.getRole()==UserEntity.UserRole.OPERATOR;
            Integer assigned=null;
            List<MachineStore.Entry> data=ok?MachineStore.catalogue(app,farm,null):Collections.emptyList();
            if(ok && op) data.removeIf(entry -> !com.afrinuts.farmos.utils.PlantAssignment.allows(u,entry.machine.stage));
            if(getActivity()!=null)getActivity().runOnUiThread(()->{
                if(!isAdded()||list==null||g!=generation)return;allowed=ok;operator=op;stage=assigned;roles=u==null?"":u.getBusinessRoles();
                if(isStarted()&&ok&&(!op || com.afrinuts.farmos.utils.PlantAssignment.line(u)==1)&&sync==null){sync=new com.afrinuts.farmos.data.sync.MachineSync(app);sync.start(farm,com.afrinuts.farmos.utils.PlantAssignment.stages(u),operator);}
                render(data);
            });
        }).start();
    }
    private boolean isStarted(){return getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED);}
    private void render(List<MachineStore.Entry> data){
        Context c=requireContext();list.removeAllViews();
        if(tablet()&&allowed){
            String remembered=((PlantHubActivity)requireActivity()).selectedMachineId();
            if(remembered!=null)selected=remembered;
            boolean found=false;
            for(MachineStore.Entry e:data)if(e.machine.id.equals(selected))found=true;
            if(!found){
                selected=null;
                for(MachineStore.Entry e:data)if(e.machine.stage==4){selected=e.machine.id;break;}
                if(selected==null&&!data.isEmpty())selected=data.get(0).machine.id;
            }
        }
        if(!allowed){if(tablet())((PlantHubActivity)requireActivity()).showNoMachineDetail();add(list,text(c,"Machines are unavailable for your role.",15,MUTED,true),-1,-2,12);return;}
        if(operator)add(list,text(c,"Showing machines for your assignment",14,MUTED,true),-1,-2,8);
        else if(!tablet()) {
            int[] totals=new int[4];for(MachineStore.Entry e:data)for(int i=0;i<4;i++)totals[i]+=e.minutes[i];
            LinearLayout summary=card(c),head=row(c);weight(head,text(c,"Downtime today — by cause",17,INK,true));
            gap(head,6);head.addView(pill(c,duration(total(totals)).toUpperCase(Locale.ROOT)+" TOTAL",SAND,MUTED));add(summary,head,-1,-2,0);
            add(summary,text(c,"Across all "+data.size()+" machines on the line.",13,MUTED,false),-1,-2,6);
            causeRows(summary,totals,true);add(list,summary,-1,-2,8);
        }
        if(data.isEmpty())add(list,text(c,operator?"No machine assigned to your stage.":"No machines recorded. Long-press + to add a machine.",15,MUTED,false),-1,-2,16);
        for(MachineStore.Entry e:data){
            if(tablet()){compact(c,e);continue;}
            LinearLayout card=card(c);if(e.machine.id.equals(selected))card.setBackground(bg(c,PALE,24,GREEN));
            LinearLayout head=row(c);head.addView(pill(c,"STAGE "+e.machine.stage,SAND,MUTED));gap(head,8);
            weight(head,text(c,e.machine.name,16,INK,true));gap(head,6);head.addView(statusPill(c,e.status()));add(card,head,-1,-2,0);
            add(card,text(c,MachineStore.stageLabel(e.machine.stage),13,MUTED,false),-1,-2,8);line(card);
            LinearLayout metrics=row(c);
            weight(metrics,metric(c,"THROUGHPUT",e.throughput()));gap(metrics,8);
            weight(metrics,metric(c,"DOWNTIME TODAY",e.total()+" min"));gap(metrics,8);
            weight(metrics,metric(c,"TOP CAUSE",topCause(e.minutes)));add(card,metrics,-1,-2,12);line(card);
            for(int j=0;j<2;j++){LinearLayout r=row(c);for(int i=0;i<2;i++){
                int k=j*2+i;LinearLayout tile=column(c);pad(tile,10);tile.setBackground(bg(c,SAND,14,0));
                add(tile,text(c,MachineStore.CAUSES[k].toUpperCase(Locale.ROOT),11,MUTED,true),-1,-2,0);add(tile,text(c,e.minutes[k]+" min",14,INK,true),-1,-2,3);weight(r,tile);if(i==0)gap(r,8);
            }add(card,r,-1,-2,8);}
            card.setOnClickListener(v->open(e.machine.id));add(list,card,-1,-2,12);
        }
        if(tablet()){
            PlantHubActivity host=(PlantHubActivity)requireActivity();
            if(selected!=null&&!data.isEmpty())host.showMachineDetail(farm,selected);
            else host.showNoMachineDetail();
        }
    }
    private LinearLayout metric(Context c,String label,String value){
        LinearLayout l=column(c);
        add(l,text(c,label,11,MUTED,true),-1,-2,0);
        add(l,text(c,value,16,INK,true),-1,-2,4);
        return l;
    }
    private void compact(Context c,MachineStore.Entry e){
        boolean active=e.machine.id.equals(selected);
        LinearLayout item=column(c);pad(item,12);
        item.setBackground(bg(c,active?PALE:WHITE,16,0));
        LinearLayout top=row(c);weight(top,text(c,e.machine.name,16,INK,true));gap(top,6);
        top.addView(statusPill(c,e.status()));add(item,top,-1,-2,0);
        LinearLayout bottom=row(c);
        weight(bottom,text(c,MachineStore.stageLabel(e.machine.stage),13,MUTED,false));
        gap(bottom,6);
        TextView metrics=text(c,e.throughput()+" · Down "+e.total()+" min",12,MUTED,true);
        metrics.setGravity(Gravity.END);
        bottom.addView(metrics);add(item,bottom,-1,-2,4);
        item.setSelected(active);
        item.setOnClickListener(v->open(e.machine.id));add(list,item,-1,-2,4);
        if(!active){View divider=new View(c);divider.setBackgroundColor(LINE);add(list,divider,-1,1,2);}
    }
    static String topCause(int[] mins){int max=0,index=-1;for(int i=0;i<mins.length;i++)if(mins[i]>max){max=mins[i];index=i;}return index<0?"None":MachineStore.CAUSES[index];}
    private boolean tablet(){return getResources().getConfiguration().smallestScreenWidthDp>=600;}
    private void open(String id){selected=id;if(tablet())((PlantHubActivity)requireActivity()).showMachineDetail(farm,id);renderSelection();if(tablet())return;
        {android.content.Intent intent=new android.content.Intent(requireContext(),MachineDetailActivity.class);intent.putExtra("machine",id);intent.putExtra("farm",farm);startActivity(intent);}}
    private void renderSelection(){refresh();}
    void focusList(){if(scroll!=null){scroll.smoothScrollTo(0,0);scroll.requestFocus();}}
    void record(){if(!allowed)return;
        String fixed=tablet()&&selected!=null?selected:"";
        MachineDialog.open("DOWN",farm,fixed,"","").show(getParentFragmentManager(),"machine_down");}
    void addMachine(){if(AccessMap.canManageMachines(new SessionManager(requireContext()).getUserRole(),roles))
        MachineDialog.open("ADD",farm,"","","").show(getParentFragmentManager(),"machine_add");}
}
