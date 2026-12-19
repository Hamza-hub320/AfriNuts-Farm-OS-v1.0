package com.afrinuts.farmos.ui.quality;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.QualityBatchEntity;
import com.afrinuts.farmos.data.local.entity.SyncEntity;
import com.afrinuts.farmos.data.sync.SyncManager;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Locale;

/** Shared cancellation sheet. The server verifies history before finalizing the request. */
public final class CancelBatchDialog extends FarmDialogFragment {
    private Runnable saved;
    public static CancelBatchDialog forBatch(long id){
        CancelBatchDialog d=new CancelBatchDialog();Bundle b=new Bundle();b.putLong("id",id);d.setArguments(b);return d;
    }
    public void onSaved(Runnable r){saved=r;}
    public static boolean allowed(SessionManager s){return s.isOwner()||s.isCEO();}
    public static String block(AppDatabase db,QualityBatchEntity b){
        if(b==null)return "Batch unavailable";
        if(b.isCancelled())return "Batch is already cancelled or awaiting cancellation";
        if(b.getLocationCode()!=null&&!b.getLocationCode().isEmpty())return "Putaway already confirmed — use Correct QC / disposal";
        if(b.isKernel()||b.getKernelQcDate()>0||b.getKernelOutputKg()>0)return "Batch is packed or processed";
        for(com.afrinuts.farmos.data.local.entity.WarehousePartEntity p:db.warehouseDao().batchParts(b.getFarmId(),b.getId()))
            if(p.confirmed)return "Putaway already confirmed — use Correct QC / disposal";
        for(com.afrinuts.farmos.data.local.entity.WarehouseLocationEntity l:db.warehouseDao().locations(b.getFarmId()))
            if(java.util.Objects.equals(l.getCurrentBatchId(),b.getId()))return "Bin occupied — use Correct QC / disposal";
        if(!db.stageRecordDao().getByBatchId(String.valueOf(b.getId())).isEmpty())return "Processing history exists";
        if(!db.revenueDao().getRevenuesByBatchId(b.getId()).isEmpty())return "Financial history exists";
        return null;
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        SessionManager session=new SessionManager(requireContext());
        long id=requireArguments().getLong("id");
        android.content.Context app=requireContext().getApplicationContext();
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16),dp(16),dp(16),dp(16));
        TextView title=new TextView(requireContext());title.setText("Cancel batch");title.setTextSize(22);form.addView(title);
        TextView info=new TextView(requireContext());info.setText("Checking batch history…");form.addView(info);
        TextView warning=new TextView(requireContext());warning.setText("Open putaway tasks and the live trace will be withdrawn. The cancellation stays in the audit record.");
        form.addView(warning);
        TextView label=new TextView(requireContext());label.setText("Reason *");form.addView(label);
        EditText reason=new EditText(requireContext());reason.setMinLines(2);reason.setMaxLines(5);reason.setGravity(Gravity.TOP);reason.setHint("Enter cancellation reason");form.addView(reason);
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);
        Button back=new Button(requireContext());back.setText("Close");
        Button confirm=new Button(requireContext());confirm.setText("Cancel batch");confirm.setEnabled(false);
        actions.addView(back,new LinearLayout.LayoutParams(0,dp(52),1));
        actions.addView(confirm,new LinearLayout.LayoutParams(0,dp(52),1));form.addView(actions);
        back.setOnClickListener(v->dismiss());
        new Thread(()->{
            AppDatabase db=AppDatabase.getInstance(app);
            QualityBatchEntity b=db.qualityBatchDao().getBatchById(id);
            String problem=block(db,b);
            String supplier=b!=null&&b.getSupplierId()!=null&&db.supplierDao().getSupplierById(b.getSupplierId())!=null
                ?db.supplierDao().getSupplierById(b.getSupplierId()).getName():"—";
            String summary=b==null?"Batch unavailable":b.getBatchNumber()+" · "+supplier+" · "+
                String.format(Locale.getDefault(),"%,.0f kg",b.getWeightKg())+
                (b.getBagCount()>0?" · "+b.getBagCount()+" bags":"");
            if(getActivity()!=null)requireActivity().runOnUiThread(()->{
                info.setText(summary+(problem==null?"":"\nCannot cancel: "+problem));
                confirm.setEnabled(allowed(session)&&problem==null);
            });
        }).start();
        confirm.setOnClickListener(v->{
            String why=reason.getText().toString().trim();
            if(why.isEmpty()||why.length()>1000){reason.setError("Enter a reason (up to 1,000 characters)");return;}
            if(!allowed(session))return;
            confirm.setEnabled(false);
            new Thread(()->{
                String error=null;
                try{
                    AppDatabase db=AppDatabase.getInstance(app);
                    db.runInTransaction(()->{
                        QualityBatchEntity b=db.qualityBatchDao().getBatchById(id);
                        String problem=block(db,b);
                        if(problem!=null)throw new IllegalStateException(problem);
                        long now=System.currentTimeMillis();
                        b.setBatchStatus("CANCEL_PENDING");b.setCancelledBy(session.getUserUid());
                        b.setCancelReason(why);b.setCancelRequestedAt(now);b.setCancelledAt(0);
                        b.setCancelRejectedReason(null);b.setUpdatedAt(now);b.setSynced(false);
                        db.qualityBatchDao().update(b);
                    });
                    SyncManager.getInstance(app).queueForSync("quality_batch",id,SyncEntity.SyncAction.UPDATE);
                    SyncManager.getInstance(app).triggerAutoSync();
                }catch(Exception e){error=e.getMessage()==null?"Unable to request cancellation":e.getMessage();}
                final String failure=error;
                if(getActivity()!=null)requireActivity().runOnUiThread(()->{
                    if(failure!=null){info.setText("Cannot cancel: "+failure);confirm.setEnabled(true);return;}
                    Toast.makeText(app,"Cancellation queued for verification",Toast.LENGTH_LONG).show();
                    if(saved!=null)saved.run();dismiss();
                });
            }).start();
        });
        ScrollView scroll=new ScrollView(requireContext());scroll.addView(form);
        return new MaterialAlertDialogBuilder(requireContext()).setView(scroll).create();
    }
}
