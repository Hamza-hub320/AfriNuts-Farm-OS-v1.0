package com.afrinuts.farmos.ui.compliance;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import android.widget.LinearLayout;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import com.afrinuts.farmos.data.repository.OrganicInputRepository;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.button.MaterialButton;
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

public class EditOrganicInputDialog extends FarmDialogFragment {
    private static final String ARG_ID="input_id";
    public interface OnOrganicInputUpdatedListener { void onOrganicInputUpdated(); }
    private OnOrganicInputUpdatedListener listener;
    private String inputId;
    private long farmId;
    private OrganicInputEntity item;
    private OrganicInputRepository repository;
    private View form;
    private TextInputEditText name, source, applicationDate, quantity, unit, operator, approvalDate, url;
    private TextInputLayout nameLayout, applicationLayout, quantityLayout;
    private MaterialAutoCompleteTextView type, block;
    private com.google.android.material.checkbox.MaterialCheckBox compliance;
    private Button save;
    private final Calendar appDate=Calendar.getInstance(), approval=Calendar.getInstance();
    private boolean hasApproval;
    private boolean deleteActionAdded;
    private String selectedBlock;
    private int selectedType;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    public static EditOrganicInputDialog newInstance(String inputId) {
        EditOrganicInputDialog d=new EditOrganicInputDialog();Bundle b=new Bundle();b.putString(ARG_ID,inputId);d.setArguments(b);return d;
    }
    public void setOnOrganicInputUpdatedListener(OnOrganicInputUpdatedListener listener){this.listener=listener;}
    @Override public void onStart(){
        super.onStart();
        if(form!=null)compactEditFields(form);
    }
    @Override public void onCreate(@Nullable Bundle state){super.onCreate(state);if(getArguments()!=null)inputId=getArguments().getString(ARG_ID);}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        if(!CertsEditGuard.canEdit(requireContext()))return CertsEditGuard.deniedDialog(requireContext());
        form=LayoutInflater.from(requireContext()).inflate(R.layout.dialog_edit_organic_input,null);
        bind(); ((TextView)form.findViewById(R.id.tvDialogTitle)).setText("Edit input");
        save.setText("Save");form.findViewById(R.id.btnCancel).setOnClickListener(v->dismiss());save.setOnClickListener(v->submit());
        AlertDialog dialog=new MaterialAlertDialogBuilder(requireContext()).setView(form).setCancelable(false).create();
        android.content.Context app=requireContext().getApplicationContext();
        executor.execute(()->{
            try {
                AppDatabase db=AppDatabase.getInstance(app);item=db.organicInputDao().getInputById(inputId);
                if(item==null)return;farmId=item.getFarmId();repository=new OrganicInputRepository(app,farmId);
                List<com.afrinuts.farmos.data.local.entity.BlockEntity> rows=db.blockDao().getBlocksByFarmId(farmId);
                List<String> blockNames=new ArrayList<>();blockNames.add("Farm-wide (all blocks)");if(rows!=null)for(com.afrinuts.farmos.data.local.entity.BlockEntity b:rows)blockNames.add(b.getBlockName());
                if(isAdded())requireActivity().runOnUiThread(()->{if(!isAdded())return;populate(blockNames);});
            } catch(Exception e){android.util.Log.e("OrganicInputDialog","Unable to load input",e);}
        });
        return dialog;
    }
    private void bind(){
        name=form.findViewById(R.id.etInputName);source=form.findViewById(R.id.etInputSource);applicationDate=form.findViewById(R.id.etApplicationDate);quantity=form.findViewById(R.id.etQuantity);unit=form.findViewById(R.id.etUnit);operator=form.findViewById(R.id.etOperator);approvalDate=form.findViewById(R.id.etApprovalDate);url=form.findViewById(R.id.etDocumentUrl);type=form.findViewById(R.id.etInputType);block=form.findViewById(R.id.etBlock);compliance=form.findViewById(R.id.cbCompliance);save=form.findViewById(R.id.btnSave);nameLayout=form.findViewById(R.id.tilInputName);applicationLayout=form.findViewById(R.id.tilApplicationDate);quantityLayout=form.findViewById(R.id.tilQuantity);
    }
    private void populate(List<String> blockNames){
        ((TextView)form.findViewById(R.id.tvProgramme)).setText(inputId+" · Organic (ECOCERT)");
        List<String> types=new ArrayList<>();for(OrganicInputEntity.InputType t:OrganicInputEntity.InputType.values())types.add(t.getDisplayName());
        type.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_dropdown_item_1line,types));
        selectedType=item.getInputType()==null?0:item.getInputType().ordinal();type.setText(types.get(selectedType),false);type.setOnItemClickListener((p,v,pos,id)->selectedType=pos);
        block.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_dropdown_item_1line,blockNames));
        selectedBlock=item.getBlockId();int bi=selectedBlock==null?0:blockNames.indexOf(selectedBlock);if(bi<0)bi=0;block.setText(blockNames.get(bi),false);block.setOnItemClickListener((p,v,pos,id)->selectedBlock=pos==0?null:blockNames.get(pos));
        name.setText(item.getInputName());source.setText(item.getInputSource());quantity.setText(item.getQuantity()==null?"":String.valueOf(item.getQuantity()));unit.setText(item.getUnit());operator.setText(item.getOperatorId());url.setText(item.getDocumentUrl());compliance.setChecked(item.isCertificationCompliance());
        appDate.setTimeInMillis(item.getApplicationDate());applicationDate.setText(format(appDate));applicationDate.setOnClickListener(v->pickDate(appDate,applicationDate,false));
        hasApproval=item.getApprovalDate()>0;if(hasApproval){approval.setTimeInMillis(item.getApprovalDate());approvalDate.setText(format(approval));}else approvalDate.setText("");approvalDate.setOnClickListener(v->pickDate(approval,approvalDate,true));
        addDeleteActionForChief();
    }
    private void addDeleteActionForChief(){
        if(deleteActionAdded||!AccessMap.canDeleteCerts(new SessionManager(requireContext()).getUserRole()))return;
        View actionView=form.findViewById(R.id.dialogActionRow);
        if(!(actionView.getParent() instanceof LinearLayout))return;
        LinearLayout parent=(LinearLayout)actionView.getParent();
        MaterialButton delete=new MaterialButton(requireContext());
        delete.setText("Delete input");
        delete.setAllCaps(false);
        delete.setTextColor(0xffb3402a);
        delete.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xfff8e4dd));
        delete.setCornerRadius(dp(24));
        delete.setElevation(0);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(48));
        params.topMargin=dp(12);
        parent.addView(delete,parent.indexOfChild(actionView),params);
        delete.setOnClickListener(v->confirmDeleteInput());
        deleteActionAdded=true;
    }
    private void confirmDeleteInput(){
        if(item==null||!isAdded())return;
        String quantityText=item.getQuantity()==null?"Quantity not recorded":item.getQuantity()+" "+(item.getUnit()==null?"":item.getUnit());
        String blockText=item.getBlockId()==null||item.getBlockId().trim().isEmpty()?"Farm-wide (all blocks)":"Block · "+item.getBlockId();
        String summary=item.getInputName()+"\n"+item.getFormattedApplicationDate()+" · "+quantityText+"\n"+blockText;
        ConfirmOrganicInputDeletionDialog dialog=ConfirmOrganicInputDeletionDialog.newInstance(item.getInputId(),item.getFarmId(),summary);
        dialog.setOnDeletedListener(()->{if(listener!=null)listener.onOrganicInputUpdated();dismiss();});
        dialog.show(getParentFragmentManager(),"confirm-organic-input-delete");
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void compactEditFields(View view){
        if(view instanceof TextInputLayout){
            ViewGroup.LayoutParams raw=view.getLayoutParams();
            if(raw instanceof ViewGroup.MarginLayoutParams){
                ViewGroup.MarginLayoutParams margins=(ViewGroup.MarginLayoutParams)raw;
                margins.leftMargin=dp(8);margins.rightMargin=dp(8);view.setLayoutParams(margins);
            }
        }
        if(view instanceof TextInputEditText){
            TextInputEditText field=(TextInputEditText)view;
            field.setMinHeight(dp(48));
            field.setPadding(field.getPaddingLeft(),dp(10),field.getPaddingRight(),dp(10));
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)compactEditFields(group.getChildAt(i));
        }
    }
    private void pickDate(Calendar c,TextInputEditText field,boolean optional){new DatePickerDialog(requireContext(),(p,y,m,d)->{c.set(y,m,d,0,0,0);c.set(Calendar.MILLISECOND,0);field.setText(format(c));if(optional)hasApproval=true;},c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();}
    private String format(Calendar c){return new SimpleDateFormat("MMM dd, yyyy",Locale.getDefault()).format(c.getTime());}
    private void submit(){
        if(!CertsEditGuard.canEdit(getContext())){CertsEditGuard.showDenied(getContext());return;}
        nameLayout.setError(null);applicationLayout.setError(null);quantityLayout.setError(null);
        String nm=text(name);if(nm.isEmpty()){nameLayout.setError("Input name required");return;}if(item==null||appDate.getTimeInMillis()<=0){applicationLayout.setError("Please select an application date");return;}
        Double amount=null;String q=text(quantity);if(!q.isEmpty())try{amount=Double.parseDouble(q);}catch(NumberFormatException e){quantityLayout.setError("Quantity must be a number");return;}final Double parsed=amount;
        item.setInputName(nm);item.setInputSource(emptyNull(text(source)));item.setInputType(OrganicInputEntity.InputType.values()[selectedType]);item.setApplicationDate(appDate.getTimeInMillis());item.setBlockId(selectedBlock);item.setQuantity(parsed);item.setUnit(emptyNull(text(unit)));item.setOperatorId(emptyNull(text(operator)));item.setCertificationCompliance(compliance.isChecked());item.setApprovalDate(hasApproval?approval.getTimeInMillis():0);item.setDocumentUrl(emptyNull(text(url)));
        save.setEnabled(false);save.setText("Saving...");
        repository.updateOrganicInput(item,new OrganicInputRepository.RepositoryCallback<Boolean>(){
            @Override public void onSuccess(Boolean result){if(!isAdded())return;Toast.makeText(requireContext(),"Input updated!",Toast.LENGTH_SHORT).show();if(listener!=null)listener.onOrganicInputUpdated();dismiss();}
            @Override public void onError(String error){if(!isAdded())return;save.setEnabled(true);save.setText("Save");Toast.makeText(requireContext(),"❌ Error: "+error,Toast.LENGTH_LONG).show();}
        });
    }
    private static String text(TextInputEditText e){return e.getText()==null?"":e.getText().toString().trim();}
    private static String emptyNull(String s){return s.isEmpty()?null:s;}
}
