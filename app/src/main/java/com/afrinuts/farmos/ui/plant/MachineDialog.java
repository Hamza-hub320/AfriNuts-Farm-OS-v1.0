package com.afrinuts.farmos.ui.plant;

import android.app.*;
import android.os.Bundle;
import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.data.repository.MachineStore;
import com.afrinuts.farmos.utils.*;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import static com.afrinuts.farmos.ui.plant.MachineUi.*;

public class MachineDialog extends FarmDialogFragment {
    static MachineDialog open(String mode,long farm,String machine,String source,String record){
        MachineDialog d=new MachineDialog();Bundle b=new Bundle();b.putString("mode",mode);b.putLong("farm",farm);
        b.putString("machine",machine);b.putString("source",source);b.putString("record",record);d.setArguments(b);return d;
    }
    private String mode;private long farm;private LinearLayout form;private Context app;
    private EditText name,type,minutes,note,reason,capacity,schedule,rate;
    private Spinner stage,machine,cause,shift,status;
    private TextView date,installed,last,next;private Button save;
    private long dateValue,installedValue,lastValue,nextValue;
    private List<MachineStore.Entry> entries=new ArrayList<>();
    private PlantMachineEntity original;private MachineDowntimeEntity existing;
    private boolean fixed;
    @Override public void onStart(){
        super.onStart();
        if(getResources().getConfiguration().smallestScreenWidthDp>=600 && getDialog()!=null && getDialog().getWindow()!=null){
            android.view.Window w=getDialog().getWindow();
            android.view.WindowManager.LayoutParams p=w.getAttributes();
            p.gravity=Gravity.CENTER;p.y=0;w.setAttributes(p);
        }
    }
    @Override protected int pinnedHeaderChildCount(){return 2;}
    @Override protected int maxSheetBodyHeightDp(){return 600;}
    @Override public boolean isCancelable(){return true;}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        Context c=requireContext();app=c.getApplicationContext();Bundle args=requireArguments();mode=args.getString("mode");farm=args.getLong("farm");
        form=column(c);dateValue=installedValue=System.currentTimeMillis();
        title();
        if("ADD".equals(mode)||"EDIT_MACHINE".equals(mode))machineForm();else downtimeForm();
        return new MaterialAlertDialogBuilder(c).setView(form).create();
    }
    private void title(){
        Context c=requireContext();boolean machine="ADD".equals(mode)||"EDIT_MACHINE".equals(mode);
        TextView h=text(c,"ADD".equals(mode)?"Add machine":"EDIT_MACHINE".equals(mode)?"Edit machine":"EDIT_DOWN".equals(mode)?"Edit downtime":"Record downtime",20,INK,true);
        h.setPadding(0,0,dp(c,45),0);add(form,h,-1,-2,0);
        String sub="ADD".equals(mode)?"Management only":"EDIT_MACHINE".equals(mode)?"Machine record":"Loading machine…";
        subtitle=text(c,sub,14,MUTED,false);add(form,subtitle,-1,-2,8);
    }
    private TextView subtitle;
    private void label(String s){add(form,text(requireContext(),s,14,INK,true),-1,-2,14);}
    private void inputStyle(View v){Context c=requireContext();v.setBackground(bg(c,SAND,16,LINE));v.setPadding(dp(c,14),0,dp(c,14),0);}
    private EditText field(String s,boolean numeric){label(s);EditText e=new EditText(requireContext());e.setTextSize(16);e.setSingleLine(true);if(numeric)e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);inputStyle(e);add(form,e,-1,52,6);return e;}
    private Spinner spinner(String s,String[] options){label(s);Spinner p=new Spinner(requireContext());inputStyle(p);
        p.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        p.setAdapter(new ArrayAdapter<String>(requireContext(),android.R.layout.simple_spinner_item,options){
            @NonNull @Override public View getView(int position,View convert,ViewGroup parent){
                TextView t=text(requireContext(),getItem(position),16,INK,false);
                t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setPadding(0,0,dp(requireContext(),24),0);return t;
            }
            @Override public View getDropDownView(int position,View convert,ViewGroup parent){
                TextView t=text(requireContext(),getItem(position),16,INK,false);
                t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                t.setPadding(dp(requireContext(),16),dp(requireContext(),12),dp(requireContext(),16),dp(requireContext(),12));
                t.setMinHeight(dp(requireContext(),48));t.setBackgroundColor(WHITE);return t;
            }
        });
        p.setPopupBackgroundDrawable(bg(requireContext(),WHITE,16,LINE));
        p.setDropDownVerticalOffset(dp(requireContext(),4));
        FrameLayout wrapper=new FrameLayout(requireContext());wrapper.addView(p,new FrameLayout.LayoutParams(-1,-1));
        ImageView arrow=new ImageView(requireContext());arrow.setImageResource(com.afrinuts.farmos.R.drawable.ic_arrow_drop_down);
        arrow.setColorFilter(MUTED);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(dp(requireContext(),24),dp(requireContext(),24),Gravity.END|Gravity.CENTER_VERTICAL);
        ap.rightMargin=dp(requireContext(),12);wrapper.addView(arrow,ap);add(form,wrapper,-1,52,6);return p;}
    private TextView dateField(String s,long initial,java.util.function.LongConsumer callback,boolean nullable){
        label(s);TextView b=text(requireContext(),initial>0?MachineUi.date(initial):"Not recorded",16,INK,false);
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);inputStyle(b);b.setClickable(true);b.setFocusable(true);
        b.setCompoundDrawablesWithIntrinsicBounds(0,0,com.afrinuts.farmos.R.drawable.ic_arrow_drop_down,0);
        b.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MUTED));
        b.setOnClickListener(v->{Calendar cal=Calendar.getInstance();long current="Date".equals(s)?dateValue:installedValue;if(current>0)cal.setTimeInMillis(current);
            new DatePickerDialog(requireContext(),(picker,y,m,d)->{Calendar x=Calendar.getInstance();x.set(y,m,d,0,0,0);x.set(Calendar.MILLISECOND,0);long t=x.getTimeInMillis();callback.accept(t);b.setText(MachineUi.date(t));},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH)).show();});
        add(form,b,-1,52,6);return b;
    }
    private void actions(String title,Runnable action){
        Context c=requireContext();LinearLayout r=row(c);Button cancel=button(c,"Cancel",false);save=button(c,title,true);
        weight(r,cancel);gap(r,12);weight(r,save);cancel.setOnClickListener(v->dismiss());save.setOnClickListener(v->action.run());add(form,r,-1,60,24);
    }
    private void machineForm(){
        name=field("Machine name",false);String[] stages=new String[9];for(int i=0;i<9;i++)stages[i]=MachineStore.stageLabel(i+1);
        stage=spinner("Stage it serves",stages);type=field("Type",false);
        installed=dateField("Installed date",installedValue,t->installedValue=t,false);
        if("EDIT_MACHINE".equals(mode)){
            String id=requireArguments().getString("machine");
            new Thread(()->{PlantMachineEntity m=AppDatabase.getInstance(app).plantMachineDao().machine(id);
                if(m==null)for(MachineStore.Entry e:MachineStore.catalogue(app,farm,null))if(e.machine.id.equals(id)){m=e.machine;break;}
                final PlantMachineEntity loaded=m;if(loaded!=null&&getActivity()!=null)getActivity().runOnUiThread(()->{
                if(!isAdded())return;original=loaded;name.setText(loaded.name);stage.setSelection(loaded.stage-1);type.setText(loaded.type);installedValue=loaded.installedDate;installed.setText(MachineUi.date(installedValue));
            });}).start();
        }
        actions("ADD".equals(mode)?"Add machine":"Save changes",this::saveMachine);
    }
    private void downtimeForm(){
        machine=spinner("Machine",new String[]{"Loading…"});cause=spinner("Cause",MachineStore.CAUSES);
        minutes=field("Duration (minutes)",true);date=dateField("Date",dateValue,t->dateValue=t,false);
        shift=spinner("Shift",new String[]{"Shift A","Shift B"});label("Note (optional)");note=new EditText(requireContext());note.setMinLines(4);note.setGravity(Gravity.TOP|Gravity.START);note.setHint("What happened?");inputStyle(note);add(form,note,-1,112,6);
        if("EDIT_DOWN".equals(mode)){
            Button delete=button(requireContext(),"Delete downtime",false);
            delete.setTextColor(RED);delete.setOnClickListener(v->{
                if(existing!=null) new DowntimeDeleteDialog().withRecord(existing.id,farm,existing.revision)
                        .show(getChildFragmentManager(),"delete-downtime");
            });
            add(form,delete,-1,48,12);delete.setTag("delete");
        }
        actions("EDIT_DOWN".equals(mode)?"Save changes":"Record downtime",this::saveDowntime);
        save.setEnabled(false);
        loadEntries();
    }
    private void loadEntries(){
        String selected=requireArguments().getString("machine",""),rec=requireArguments().getString("record","");
        new Thread(()->{
            UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(new SessionManager(app).getUserUid());
            List<MachineStore.Entry> list=MachineStore.catalogue(app,farm,null);
            if(u!=null && u.getRole()==UserEntity.UserRole.OPERATOR)
                list.removeIf(entry -> !com.afrinuts.farmos.utils.PlantAssignment.allows(u,entry.machine.stage));
            MachineDowntimeEntity d=rec==null||rec.isEmpty()?null:AppDatabase.getInstance(app).plantMachineDao().downtime(rec);
            if(getActivity()!=null)getActivity().runOnUiThread(()->{
                if(!isAdded())return;entries=list;existing=d;
                String[] names=new String[list.size()];int index=0;
                for(int i=0;i<list.size();i++){names[i]=list.get(i).machine.name;if(list.get(i).machine.id.equals(selected))index=i;}
                if(names.length==0)names=new String[]{"No machines registered"};
                machine.setAdapter(new ArrayAdapter<String>(requireContext(),android.R.layout.simple_spinner_item,names){
                    @NonNull @Override public View getView(int position,View convert,ViewGroup parent){
                        TextView t=text(requireContext(),getItem(position),16,INK,false);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);return t;
                    }
                    @Override public View getDropDownView(int position,View convert,ViewGroup parent){
                        TextView t=text(requireContext(),getItem(position),16,INK,false);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                        t.setPadding(dp(requireContext(),16),dp(requireContext(),12),dp(requireContext(),16),dp(requireContext(),12));t.setMinHeight(dp(requireContext(),48));t.setBackgroundColor(WHITE);return t;
                    }
                });machine.setSelection(index);
                fixed="EDIT_DOWN".equals(mode)||(selected!=null&&!selected.isEmpty())||(u!=null&&u.getRole()==UserEntity.UserRole.OPERATOR);
                machine.setEnabled(!fixed&&list.size()>1);
                if(fixed && machine.getParent() instanceof FrameLayout){
                    FrameLayout wrapper=(FrameLayout)machine.getParent();
                    if(wrapper.getChildCount()>1)wrapper.getChildAt(1).setVisibility(View.GONE);
                }
                if(d!=null){dateValue=d.date;date.setText(MachineUi.date(d.date));minutes.setText(String.valueOf(d.minutes));note.setText(d.note);cause.setSelection(Arrays.asList(MachineStore.CAUSES).indexOf(d.cause));shift.setSelection("Shift B".equals(d.shift)?1:0);}
                save.setEnabled(!list.isEmpty() && (!"EDIT_DOWN".equals(mode) || MachineStore.canEditDowntime(u,d)));
                View delete=form.findViewWithTag("delete");
                if(delete!=null)delete.setVisibility(MachineStore.canEditDowntime(u,d)?View.VISIBLE:View.GONE);
                updateSubtitle();
                machine.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){updateSubtitle();}});
            });
        }).start();
    }
    private void updateSubtitle(){if(!entries.isEmpty()&&machine.getSelectedItemPosition()<entries.size()){
        subtitle.setText(MachineStore.stageLabel(entries.get(machine.getSelectedItemPosition()).machine.stage)+" · "+shift.getSelectedItem());
    }else subtitle.setText("No machines available for this role");}
    private static String val(EditText e){return e==null?"":e.getText().toString().trim();}
    private static double number(EditText e){return val(e).isEmpty()?0:Double.parseDouble(val(e));}
    private void saveMachine(){
        if(val(name).isEmpty()){name.setError("Machine name is required");return;}
        if(val(type).isEmpty()){type.setError("Type is required");return;}
        PlantMachineEntity m=original==null?new PlantMachineEntity():original;
        if("EDIT_MACHINE".equals(mode)&&original==null)return;
        m.farmId=farm;m.stage=stage.getSelectedItemPosition()+1;m.name=val(name);m.type=val(type);m.installedDate=installedValue;
        if(original==null)m.id=MachineStore.legacyId(farm,m.stage,m.name);
        runSave(()->MachineStore.saveMachine(app,m));
    }
    private void saveDowntime(){
        if(entries.isEmpty()){Toast.makeText(requireContext(),"No machine available",Toast.LENGTH_SHORT).show();return;}
        int n;try{n=Integer.parseInt(val(minutes));if(n<=0||n>1440)throw new NumberFormatException();}catch(Exception e){minutes.setError("Enter 1–1440 minutes");return;}
        if(dateValue>System.currentTimeMillis() && !MachineStore.sameDay(dateValue,System.currentTimeMillis())){date.setError("Choose today or earlier");return;}
        if(reason!=null&&val(reason).isEmpty()){reason.setError("Correction reason required");return;}
        MachineStore.Entry e=entries.get(Math.max(0,machine.getSelectedItemPosition()));
        if("EDIT_DOWN".equals(mode)&&existing==null)return;
        MachineDowntimeEntity d=existing==null?new MachineDowntimeEntity():existing;
        if(existing==null)d.id=UUID.randomUUID().toString();
        d.farmId=farm;d.machineId=e.machine.id;d.machineName=e.machine.name;d.stage=e.machine.stage;d.sourceStageRecordId=e.sourceStageRecordId;
        d.cause=(String)cause.getSelectedItem();d.minutes=n;d.date=dateValue;d.shift=(String)shift.getSelectedItem();d.note=val(note);
        String why=val(reason);runSave(()->MachineStore.saveDowntime(app,d,why));
    }
    void deleteRecord(String id,long farm,int revision){
        runSave(()->MachineStore.deleteDowntime(app,id,farm,revision));
    }
    private void runSave(Runnable work){
        save.setEnabled(false);new Thread(()->{try{work.run();if(getActivity()!=null)getActivity().runOnUiThread(()->{if(isAdded())dismiss();});}
            catch(Exception e){if(getActivity()!=null)getActivity().runOnUiThread(()->{if(isAdded()){save.setEnabled(true);Toast.makeText(requireContext(),e.getMessage(),Toast.LENGTH_LONG).show();}});}}).start();
    }
}
