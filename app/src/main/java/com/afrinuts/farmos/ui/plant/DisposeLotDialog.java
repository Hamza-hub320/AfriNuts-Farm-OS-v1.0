package com.afrinuts.farmos.ui.plant;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** FarmDialog shell for the existing held-lot disposal form. */
public final class DisposeLotDialog extends FarmDialogFragment {
    @Override protected boolean shouldSeparateSheetActions(){return false;}
    static DisposeLotDialog newInstance(String reason,String date,String price){
        DisposeLotDialog dialog=new DisposeLotDialog();
        Bundle args=new Bundle();args.putString("reason",reason);args.putString("date",date);args.putString("price",price);
        dialog.setArguments(args);return dialog;
    }
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state){
        LinearLayout form=new LinearLayout(requireContext());form.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(requireContext());title.setText("Dispose lot");form.addView(title);
        EditText reason=field(form,"Reason",requireArguments().getString("reason",""));
        reason.setSingleLine(false);reason.setMinLines(2);reason.setMaxLines(5);
        reason.setGravity(Gravity.TOP|Gravity.START);
        reason.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        label(form,"Method");
        Spinner method=new Spinner(requireContext());
        method.setAdapter(new ArrayAdapter<>(requireContext(),android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Destruction","Non-food industrial use","Return to supplier","Other"}));
        android.graphics.drawable.Drawable arrow=androidx.core.content.ContextCompat.getDrawable(
                requireContext(),com.afrinuts.farmos.R.drawable.ic_chevron_down).mutate();
        arrow.setTint(0xFF59544C);
        android.graphics.drawable.LayerDrawable background=new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{inputBackground(),arrow});
        background.setLayerInset(1,0,0,dp(14),0);
        background.setLayerSize(1,dp(18),dp(18));
        background.setLayerGravity(1,Gravity.END|Gravity.CENTER_VERTICAL);
        method.setBackground(background);method.setPadding(dp(14),0,dp(40),0);
        form.addView(method,new LinearLayout.LayoutParams(-1,dp(52)));
        EditText when=field(form,"Date",requireArguments().getString("date",""));
        EditText witness=field(form,"Witness name","");
        EditText note=field(form,"Other method note","");
        EditText price=field(form,"Price paid per kg (XOF)",requireArguments().getString("price",""));
        price.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        TextView help=new TextView(requireContext());help.setText("Default from farm-gate grade rule; edit if the actual paid rate differs.");
        help.setTextSize(13);help.setTextColor(0xFF777168);form.addView(help);
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel=new Button(requireContext());cancel.setText("Cancel");
        Button confirm=new Button(requireContext());confirm.setText("Confirm disposal");
        actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(60),1));
        actions.addView(confirm,new LinearLayout.LayoutParams(0,dp(60),1));
        LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,-2);row.topMargin=dp(24);form.addView(actions,row);
        cancel.setOnClickListener(v->dismiss());
        confirm.setOnClickListener(v->{
            if(reason.getText().toString().trim().isEmpty()||witness.getText().toString().trim().isEmpty()){
                Toast.makeText(requireContext(),"Reason and witness are required",Toast.LENGTH_LONG).show();return;
            }
            if("Other".equals(String.valueOf(method.getSelectedItem()))&&note.getText().toString().trim().isEmpty()){
                note.setError("Describe the disposal method");return;
            }
            double paidRate;
            try{paidRate=Double.parseDouble(price.getText().toString().replace(",","").trim());}
            catch(Exception ex){price.setError("Enter price paid per kg in XOF");return;}
            if(paidRate<=0){price.setError("Price paid per kg must be greater than zero");return;}
            if(getParentFragment() instanceof FinishedKernelsDetailFragment){
                ((FinishedKernelsDetailFragment)getParentFragment()).confirmDisposal(this,
                        reason.getText().toString().trim(),String.valueOf(method.getSelectedItem()),
                        when.getText().toString().trim(),witness.getText().toString().trim(),
                        note.getText().toString().trim(),paidRate);
            }
        });
        return new MaterialAlertDialogBuilder(requireContext()).setView(form).create();
    }
    private void label(LinearLayout form,String text){
        TextView label=new TextView(requireContext());label.setText(text);label.setTextSize(14);label.setTextColor(0xFF3D3A35);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(12);form.addView(label,p);
    }
    private EditText field(LinearLayout form,String label,String value){
        label(form,label);EditText field=new EditText(requireContext());field.setSingleLine(true);field.setText(value);
        field.setTextSize(15);field.setPadding(dp(14),dp(8),dp(14),dp(8));
        field.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        form.addView(field,new LinearLayout.LayoutParams(-1,dp(52)));return field;
    }
    private android.graphics.drawable.GradientDrawable inputBackground(){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFFF6F1E7);bg.setCornerRadius(dp(16));bg.setStroke(dp(1),0xFFE9E1CF);return bg;
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
