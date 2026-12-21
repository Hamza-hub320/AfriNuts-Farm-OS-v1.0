package com.afrinuts.farmos.ui.plant;

import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.repository.MachineStore;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.*;
import static com.afrinuts.farmos.ui.plant.MachineUi.*;

public class MachineDetailFragment extends Fragment {
    static MachineDetailFragment create(long farm,String id){MachineDetailFragment f=new MachineDetailFragment();Bundle b=new Bundle();b.putLong("farm",farm);b.putString("id",id);f.setArguments(b);return f;}
    private LinearLayout content, fixedHeader;private long farm;private String id;private int generation;private boolean management,editable,canRecord;private UserEntity signedIn;
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater i,@Nullable ViewGroup p,@Nullable Bundle state){
        farm=requireArguments().getLong("farm");id=requireArguments().getString("id");
        Context c=requireContext();LinearLayout root=column(c);pad(root,16);
        fixedHeader=column(c);
        if(getResources().getConfiguration().smallestScreenWidthDp<600)add(root,fixedHeader,-1,-2,0);
        ScrollView scroll=new ScrollView(c);scroll.setFillViewport(true);
        content=column(c);scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));return root;
    }
    @Override public void onViewCreated(@NonNull View v,@Nullable Bundle b){
        AppDatabase db=AppDatabase.getInstance(requireContext());
        db.getInvalidationTracker().addObserver(stageObserver);
        db.plantMachineDao().observeMachines(farm).observe(getViewLifecycleOwner(),x->refresh());
        db.plantMachineDao().observeDowntimes(farm).observe(getViewLifecycleOwner(),x->refresh());
        refresh();
    }
    private final androidx.room.InvalidationTracker.Observer stageObserver=new androidx.room.InvalidationTracker.Observer("processing_stage_records"){
        @Override public void onInvalidated(Set<String> tables){if(getActivity()!=null)getActivity().runOnUiThread(()->refresh());}
    };
    @Override public void onDestroyView(){
        AppDatabase.getInstance(requireContext()).getInvalidationTracker().removeObserver(stageObserver);
        content=null;super.onDestroyView();
    }
    @Override public void onResume(){super.onResume();refresh();}
    private void refresh(){
        if(!isAdded()||content==null)return;Context app=requireContext().getApplicationContext();int g=++generation;
        new Thread(()->{
            UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(new SessionManager(app).getUserUid());
            boolean ok=u!=null&&u.getFarmId()==farm&&AccessMap.canViewMachines(u.getRole(),u.getBusinessRoles());
            MachineStore.Entry found=null;
            if(ok) for(MachineStore.Entry e:MachineStore.catalogue(app,farm,null))
                if(e.machine.id.equals(id) && (u.getRole()!=UserEntity.UserRole.OPERATOR ||
                    com.afrinuts.farmos.utils.PlantAssignment.allows(u,e.machine.stage))) found=e;
            if(found!=null)for(MachineDowntimeEntity d:found.records){
                AppDatabase db=AppDatabase.getInstance(app);
                if(d.createdBy!=null && (d.createdBy.equals(d.createdById)||d.createdBy.matches("[A-Za-z0-9]{24,}")))
                    d.createdBy=com.afrinuts.farmos.utils.AuditActorNames.resolveUid(db,d.createdBy);
                if(d.editedBy!=null && (d.editedBy.equals(d.editedById)||d.editedBy.matches("[A-Za-z0-9]{24,}")))
                    d.editedBy=com.afrinuts.farmos.utils.AuditActorNames.resolveUid(db,d.editedBy);
            }
            MachineStore.Entry result=found;
            if(getActivity()!=null)getActivity().runOnUiThread(()->{
                if(!isAdded()||content==null||g!=generation)return;
                content.removeAllViews();if(result==null){add(content,text(requireContext(),"Machine unavailable for this role.",16,MUTED,true),-1,-2,12);return;}
                management=AccessMap.canManageMachines(u.getRole(),u.getBusinessRoles());
                editable=management;canRecord=AccessMap.canRecordDowntime(u.getRole(),u.getBusinessRoles());signedIn=u;render(result);
            });
        }).start();
    }
    private void dialog(String mode,String record){MachineDialog.open(mode,farm,id,"",record).show(getParentFragmentManager(),"machine_dialog");}
    private void back(){
        if(getResources().getConfiguration().smallestScreenWidthDp>=600 && getActivity() instanceof PlantHubActivity)
            ((PlantHubActivity)getActivity()).focusMachines();
        else requireActivity().finish();
    }
    private LinearLayout section(Context c){
        LinearLayout l=card(c);
        if(getResources().getConfiguration().smallestScreenWidthDp>=600)l.setBackground(bg(c,SAND,24,0));
        l.setPadding(dp(c,20),dp(c,18),dp(c,20),dp(c,18));return l;
    }
    private void render(MachineStore.Entry e){
        Context c=requireContext();PlantMachineEntity m=e.machine;
        boolean tablet=getResources().getConfiguration().smallestScreenWidthDp>=600;
        if(!tablet){
        fixedHeader.removeAllViews();
        LinearLayout header=(LinearLayout)LayoutInflater.from(c).inflate(com.afrinuts.farmos.R.layout.view_farm_detail_header,fixedHeader,false);
        LinearLayout.LayoutParams hp=(LinearLayout.LayoutParams)header.getLayoutParams();hp.setMargins(0,0,0,dp(c,12));header.setLayoutParams(hp);
        ((TextView)header.findViewById(com.afrinuts.farmos.R.id.farmDetailTitle)).setText("Machine details");
        ImageButton back=header.findViewById(com.afrinuts.farmos.R.id.farmDetailBack);
        ImageButton edit=header.findViewById(com.afrinuts.farmos.R.id.farmDetailEdit);
        ImageButton more=header.findViewById(com.afrinuts.farmos.R.id.farmDetailMore);
        for(View v:new View[]{back,edit,more}){v.setElevation(0);v.setStateListAnimator(null);}
        back.setContentDescription("Back to Machines");back.setOnClickListener(v->back());
        edit.setVisibility(management?View.VISIBLE:View.GONE);edit.setContentDescription("Edit machine");
        edit.setOnClickListener(v->dialog("EDIT_MACHINE",""));
        more.setVisibility(management?View.VISIBLE:View.GONE);more.setContentDescription("Machine actions");
        more.setOnClickListener(v->{androidx.appcompat.widget.PopupMenu menu=new androidx.appcompat.widget.PopupMenu(c,more);
            menu.getMenu().add("Refresh machine details").setOnMenuItemClickListener(item->{refresh();return true;});menu.show();});
        fixedHeader.addView(header);
        }
        LinearLayout hero=card(c),h=row(c);hero.setBackground(bg(c,WHITE,28,LINE));
        String current=e.latestStage!=null?com.afrinuts.farmos.utils.LotDisplay.shortId(e.lot):"None";
        if(tablet){
            hero=column(c);
            add(hero,text(c,MachineStore.stageLabel(m.stage).toUpperCase(Locale.ROOT),14,GREEN,true),-1,-2,0);
            add(hero,text(c,m.name,26,INK,true),-1,-2,4);
            LinearLayout description=row(c);
            String type=m.type==null||m.type.trim().isEmpty()?"Type not recorded":m.type;
            if(e.latestStage!=null)type+=" · on "+current+" since "+time(e.latestStage.getDate());
            else type+=" · no current lot";
            description.addView(text(c,type,15,MUTED,false),new LinearLayout.LayoutParams(-2,-2));gap(description,8);
            description.addView(statusPill(c,e.status()));add(hero,description,-1,-2,5);
        } else {
            ImageView icon=new ImageView(c);icon.setImageResource(machineIcon(m.stage));
            icon.setColorFilter(GREEN);icon.setScaleType(ImageView.ScaleType.CENTER);icon.setBackground(bg(c,PALE,99,0));
            h.addView(icon,new LinearLayout.LayoutParams(dp(c,54),dp(c,54)));gap(h,12);
            LinearLayout labels=column(c);add(labels,text(c,m.name,21,INK,true),-1,-2,0);
            add(labels,text(c,MachineStore.stageLabel(m.stage),14,MUTED,false),-1,-2,4);weight(h,labels);add(hero,h,-1,-2,0);
            LinearLayout pills=row(c);pills.addView(statusPill(c,e.status()));gap(pills,8);
            pills.addView(pill(c,"Stage "+m.stage+" of 9",SAND,MUTED));add(hero,pills,-1,-2,12);line(hero);
            LinearLayout facts=row(c);LinearLayout type=column(c);
            add(type,text(c,"TYPE",12,MUTED,true),-1,-2,0);
            add(type,text(c,m.type==null||m.type.isEmpty()?"Not recorded":m.type,15,INK,true),-1,-2,5);weight(facts,type);
            gap(facts,10);LinearLayout lot=column(c);add(lot,text(c,"CURRENT LOT",12,MUTED,true),-1,-2,0);
            add(lot,text(c,current,15,INK,true),-1,-2,5);weight(facts,lot);add(hero,facts,-1,-2,12);
        }
        add(content,hero,-1,-2,tablet?0:12);
        int total=e.total();
        String uptime=tablet && !e.hasTodayData()?"No data yet":String.format(Locale.US,"%.1f%%",100.0*Math.max(0,480-total)/480);
        LinearLayout stats=row(c);weight(stats,stat(c,"Throughput today",e.throughput(),true));gap(stats,10);
        weight(stats,stat(c,"Downtime today",tablet&&!e.hasTodayData()?"No data yet":total+" min",false));gap(stats,10);weight(stats,stat(c,"Uptime",uptime,false));for(int i=0;i<stats.getChildCount();i++){
            View child=stats.getChildAt(i);if(child instanceof LinearLayout){
                ViewGroup.LayoutParams lp=child.getLayoutParams();lp.height=dp(c,tablet?86:104);child.setLayoutParams(lp);
                if(tablet && i>0)child.setBackground(bg(c,SAND,20,0));
            }
        }
        add(content,stats,-1,-2,12);
        LinearLayout causes=section(c);LinearLayout causeHead=row(c);
        weight(causeHead,text(c,"Downtime today — by cause",17,INK,true));
        causeHead.addView(text(c,total+" min",14,MUTED,true));add(causes,causeHead,-1,-2,0);
        causeRows(causes,e.minutes,false);add(causes,text(c,"Uptime is the share of 480 scheduled minutes not down today.",13,MUTED,false),-1,-2,12);add(content,causes,-1,-2,12);
        LinearLayout currentCard=section(c);
        LinearLayout currentHead=row(c);weight(currentHead,text(c,"Current lot",17,INK,true));
        currentHead.addView(text(c,e.status().equals("RUNNING")?"Running":"Idle",14,MUTED,true));
        add(currentCard,currentHead,-1,-2,0);
        if("None".equals(current))add(currentCard,text(c,"No lot is currently being processed on this machine.",14,MUTED,false),-1,-2,10);
        else {fact(currentCard,"Lot",current);fact(currentCard,"Stage",MachineStore.stageLabel(m.stage));fact(currentCard,"On this machine since",time(e.latestStage.getDate())+" · "+e.latestStage.getShift());}
        add(content,currentCard,-1,-2,12);
        LinearLayout history=section(c);LinearLayout historyHead=row(c);
        weight(historyHead,text(c,"Downtime history",17,INK,true));
        historyHead.addView(text(c,e.records.size()+" records",14,MUTED,true));add(history,historyHead,-1,-2,0);
        if(e.records.isEmpty())add(history,text(c,"No downtime recorded.",14,MUTED,false),-1,-2,10);
        for(MachineDowntimeEntity d:e.records){
            LinearLayout record=column(c);line(record);LinearLayout recordHead=row(c);
            weight(recordHead,text(c,date(d.date)+" · "+d.shift,14,MUTED,true));
            recordHead.addView(text(c,d.minutes+" min",15,INK,true));add(record,recordHead,-1,-2,10);
            add(record,text(c,d.cause,16,INK,true),-1,-2,4);add(record,text(c,"Recorded by "+d.createdBy,13,MUTED,false),-1,-2,3);
            if(d.note!=null&&!d.note.isEmpty())add(record,text(c,d.note,13,MUTED,false),-1,-2,3);
            if(d.revision>1)add(record,text(c,"Edited by "+d.editedBy+" · "+date(d.updatedAt)+" "+time(d.updatedAt),13,MUTED,false),-1,-2,3);
            if(MachineStore.canEditDowntime(signedIn,d)){
                add(record,text(c,"Edit downtime ›",13,GREEN,true),-1,-2,5);
                record.setOnClickListener(v->MachineDialog.open("EDIT_DOWN",farm,id,"",d.id)
                        .show(getParentFragmentManager(),"machine_edit_downtime"));
            }
            add(history,record,-1,-2,0);
        }add(content,history,-1,-2,12);
        LinearLayout maintenance=section(c);LinearLayout maintenanceHead=row(c);
        weight(maintenanceHead,text(c,"Maintenance",17,INK,true));maintenanceHead.addView(text(c,"Machine record",14,MUTED,true));
        add(maintenance,maintenanceHead,-1,-2,0);
        fact(maintenance,"Installed",date(m.installedDate));fact(maintenance,"Last maintenance",m.lastMaintenance>0?date(m.lastMaintenance):"No data yet");fact(maintenance,"Next maintenance",m.nextMaintenance>0?date(m.nextMaintenance):"No data yet");add(content,maintenance,-1,-2,12);
        LinearLayout actions=row(c);
        if(tablet){
            if(editable){
                Button editButton=button(c,"Edit machine",false);weight(actions,editButton);
                editButton.setOnClickListener(v->dialog("EDIT_MACHINE",""));
            }
        } else {
            Button backButton=button(c,"Back to Machines",false);weight(actions,backButton);
            backButton.setOnClickListener(v->back());
        }
        if(canRecord){
            if(actions.getChildCount()>0)gap(actions,10);
            Button record=button(c,"Record downtime",true);weight(actions,record);
            record.setOnClickListener(v->dialog("DOWN",""));
        }
        if(actions.getChildCount()>0)add(content,actions,-1,52,16);
    }
}
