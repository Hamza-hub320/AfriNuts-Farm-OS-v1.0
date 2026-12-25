package com.afrinuts.farmos.ui.compliance;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.CertificationEntity;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.repository.OrganicInputRepository;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AddOrganicInputDialog extends FarmDialogFragment {
    private static final String ARG_FARM="farm_id", ARG_CERT="certification_id";
    public interface OnOrganicInputAddedListener { void onOrganicInputAdded(); }
    private OnOrganicInputAddedListener listener;
    private long farmId;
    private String certificationId;
    private OrganicInputRepository repository;
    private View form;
    private TextInputEditText name, source, applicationDate, quantity, unit, operator, approvalDate, url;
    private TextInputLayout nameLayout, applicationLayout, quantityLayout;
    private MaterialAutoCompleteTextView type, block;
    private com.google.android.material.checkbox.MaterialCheckBox compliance;
    private Button save;
    private final Calendar appDate=Calendar.getInstance(), approval=Calendar.getInstance();
    private boolean hasApproval;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private String selectedBlock;
    private int selectedType;
    public static AddOrganicInputDialog newInstance(long farmId,String certificationId) {
        AddOrganicInputDialog d=new AddOrganicInputDialog(); Bundle b=new Bundle(); b.putLong(ARG_FARM,farmId); b.putString(ARG_CERT,certificationId); d.setArguments(b); return d;
    }
    public void setOnOrganicInputAddedListener(OnOrganicInputAddedListener listener){this.listener=listener;}
    @Override public void onCreate(@Nullable Bundle state){super.onCreate(state); if(getArguments()!=null){farmId=getArguments().getLong(ARG_FARM);certificationId=getArguments().getString(ARG_CERT);} repository=new OrganicInputRepository(requireContext(),farmId);}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        if(!CertsEditGuard.canEdit(requireContext()))return CertsEditGuard.deniedDialog(requireContext());
        form=LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_organic_input,null);
        bind(); setUpChoices(); setDate(applicationDate,appDate,false); setDate(approvalDate,approval,true);
        save.setText("Save"); save.setOnClickListener(v->submit()); form.findViewById(R.id.btnCancel).setOnClickListener(v->dismiss());
        AlertDialog dialog=new MaterialAlertDialogBuilder(requireContext()).setView(form).setCancelable(false).create(); return dialog;
    }
    private void bind(){
        name=form.findViewById(R.id.etInputName); source=form.findViewById(R.id.etInputSource); applicationDate=form.findViewById(R.id.etApplicationDate); quantity=form.findViewById(R.id.etQuantity); unit=form.findViewById(R.id.etUnit); operator=form.findViewById(R.id.etOperator); approvalDate=form.findViewById(R.id.etApprovalDate); url=form.findViewById(R.id.etDocumentUrl); type=form.findViewById(R.id.etInputType); block=form.findViewById(R.id.etBlock); compliance=form.findViewById(R.id.cbCompliance); save=form.findViewById(R.id.btnSave); nameLayout=form.findViewById(R.id.tilInputName); applicationLayout=form.findViewById(R.id.tilApplicationDate); quantityLayout=form.findViewById(R.id.tilQuantity);
        ((TextView)form.findViewById(R.id.tvProgramme)).setText("Organic (ECOCERT) · " + certificationId);
    }
    private void setUpChoices(){
        List<String> types=new ArrayList<>(); for(OrganicInputEntity.InputType t:OrganicInputEntity.InputType.values())types.add(t.getDisplayName());
        type.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_dropdown_item_1line,types)); type.setText(types.get(0),false); type.setOnItemClickListener((p,v,pos,id)->selectedType=pos);
        android.content.Context appContext=requireContext().getApplicationContext();
        executor.execute(()->{List<com.afrinuts.farmos.data.local.entity.BlockEntity> rows=AppDatabase.getInstance(appContext).blockDao().getBlocksByFarmId(farmId); List<String> names=new ArrayList<>();names.add("Farm-wide (all blocks)"); if(rows!=null)for(com.afrinuts.farmos.data.local.entity.BlockEntity b:rows)names.add(b.getBlockName()); if(isAdded())requireActivity().runOnUiThread(()->{block.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_dropdown_item_1line,names));block.setText(names.get(0),false);block.setOnItemClickListener((p,v,pos,id)->{selectedBlock=pos==0?null:names.get(pos);});});});
    }
    private void setDate(TextInputEditText field,Calendar calendar,boolean optional){
        field.setText(optional?"":format(calendar)); field.setOnClickListener(v->{int y=calendar.get(Calendar.YEAR),m=calendar.get(Calendar.MONTH),d=calendar.get(Calendar.DAY_OF_MONTH); new DatePickerDialog(requireContext(),(picker,year,month,day)->{calendar.set(year,month,day,0,0,0);calendar.set(Calendar.MILLISECOND,0);if(optional)hasApproval=true;field.setText(format(calendar));},y,m,d).show();});
    }
    private String format(Calendar c){return new SimpleDateFormat("MMM dd, yyyy",Locale.getDefault()).format(c.getTime());}
    private void submit(){
        if(!CertsEditGuard.canEdit(getContext())){CertsEditGuard.showDenied(getContext());return;}
        nameLayout.setError(null); applicationLayout.setError(null); quantityLayout.setError(null);
        String inputName=text(name);
        if(inputName.isEmpty()){nameLayout.setError("Input name required");return;}
        if(appDate.getTimeInMillis()<=0){applicationLayout.setError("Please select an application date");return;}
        Double amount=null; String q=text(quantity); if(!q.isEmpty())try{amount=Double.parseDouble(q);}catch(NumberFormatException e){quantityLayout.setError("Quantity must be a number");return;}
        final Double parsedAmount=amount;
        save.setEnabled(false); save.setText("Saving...");
        executor.execute(()->{
            try{
                CertificationEntity cert=AppDatabase.getInstance(requireContext().getApplicationContext()).certificationDao().getCertificationById(certificationId);
                OrganicInputEntity item=build(); item.setCertificationName(certificationDisplayName(cert));
                item.setQuantity(parsedAmount);
                repository.insertOrganicInput(item,new OrganicInputRepository.InsertCallback(){
                    @Override public void onSuccess(String id){if(!isAdded())return;Toast.makeText(requireContext(),"Input added! ID: "+id,Toast.LENGTH_SHORT).show();if(listener!=null)listener.onOrganicInputAdded();dismiss();}
                    @Override public void onError(String error){if(!isAdded())return;save.setEnabled(true);save.setText("Save");Toast.makeText(requireContext(),"❌ Error: "+error,Toast.LENGTH_LONG).show();}
                });
            }catch(Exception e){if(isAdded())requireActivity().runOnUiThread(()->{save.setEnabled(true);save.setText("Save");Toast.makeText(requireContext(),"❌ Error: "+e.getMessage(),Toast.LENGTH_LONG).show();});}
        });
    }
    private OrganicInputEntity build(){
        OrganicInputEntity i=new OrganicInputEntity();i.setCertificationId(certificationId);i.setFarmId(farmId);i.setInputType(OrganicInputEntity.InputType.values()[selectedType]);i.setInputName(text(name));i.setInputSource(emptyNull(text(source)));i.setApplicationDate(appDate.getTimeInMillis());i.setBlockId(selectedBlock);i.setUnit(emptyNull(text(unit)));i.setOperatorId(emptyNull(text(operator)));i.setCertificationCompliance(compliance.isChecked());i.setApprovalDate(hasApproval?approval.getTimeInMillis():0);i.setDocumentUrl(emptyNull(text(url)));return i;
    }
    private static String text(TextInputEditText e){return e.getText()==null?"":e.getText().toString().trim();}
    private static String emptyNull(String s){return s.isEmpty()?null:s;}
    private static String certificationDisplayName(CertificationEntity cert){
        if(cert==null)return "Organic (ECOCERT)";
        String name=cert.getCertificationName()==null?"Organic":cert.getCertificationName();
        String body=cert.getCertificationBody();
        return body==null||body.trim().isEmpty()||name.toLowerCase(Locale.ROOT).contains(body.toLowerCase(Locale.ROOT))
                ? name : name+" ("+body+")";
    }
}
