package com.afrinuts.farmos.ui.farm;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Generated documents share the Farm sheet appearance. */
public final class GeneratedDocumentDialog extends FarmDialogFragment {
    public static GeneratedDocumentDialog create(String name,String url) {
        GeneratedDocumentDialog dialog=new GeneratedDocumentDialog();
        Bundle args=new Bundle();args.putString("name",name);args.putString("url",url);
        dialog.setArguments(args);return dialog;
    }
    @Override public void onStart() {
        super.onStart();
        // Apply this dialog's hierarchy after the shared sheet restyles its buttons.
        Dialog dialog=getDialog();if(dialog==null)return;
        Button open=dialog.findViewById(com.afrinuts.farmos.R.id.generatedOpen);
        Button copy=dialog.findViewById(com.afrinuts.farmos.R.id.generatedCopy);
        Button close=dialog.findViewById(com.afrinuts.farmos.R.id.generatedClose);
        FarmDialogStyle.styleAction(requireContext(),open,true,false);
        FarmDialogStyle.styleAction(requireContext(),copy,false,false);
        FarmDialogStyle.styleAction(requireContext(),close,false,false);
        if(close!=null) {
            if(close instanceof com.google.android.material.button.MaterialButton) {
                ((com.google.android.material.button.MaterialButton)close).setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
            } else {
                close.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            }
            close.setMinHeight(Math.round(48*requireContext().getResources().getDisplayMetrics().density));
        }
    }
    private int dp(int n){return Math.round(n*requireContext().getResources().getDisplayMetrics().density);}
    @NonNull @Override public Dialog onCreateDialog(Bundle state) {
        String name=requireArguments().getString("name","Document");
        String url=requireArguments().getString("url","");
        android.view.View body=getLayoutInflater().inflate(com.afrinuts.farmos.R.layout.dialog_generated_document,null);
        TextView title=body.findViewById(com.afrinuts.farmos.R.id.generatedTitle);
        title.setText(name+" generated");
        Button open=body.findViewById(com.afrinuts.farmos.R.id.generatedOpen);
        open.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
            catch(Exception e){Toast.makeText(requireContext(),"Unable to open document",Toast.LENGTH_SHORT).show();}});
        Button copy=body.findViewById(com.afrinuts.farmos.R.id.generatedCopy);
        copy.setOnClickListener(v->{ClipboardManager clipboard=(ClipboardManager)requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("Document URL",url));
            Toast.makeText(requireContext(),"Link copied",Toast.LENGTH_SHORT).show();});
        body.findViewById(com.afrinuts.farmos.R.id.generatedClose).setOnClickListener(v->dismiss());
        return new MaterialAlertDialogBuilder(requireContext()).setView(body).create();
    }
}
