package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Button;
import android.text.Editable;
import android.text.TextWatcher;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.function.Consumer;

/** Supervisors confirm physical warehouse work through an audited override. */
final class WarehouseSupervisorOverride {
    private static final String PREFIX="Supervisor override: ";
    private static final String ROLE_SUFFIX=" · Role: SUPERVISOR";
    static boolean required(SessionManager session) {
        return session.getUserRole()==UserEntity.UserRole.SUPERVISOR;
    }
    static boolean valid(SessionManager session,String reason) {
        if(!required(session))return true;
        if(reason==null)return false;
        int i=reason.indexOf(PREFIX);
        if(i<0)return false;
        String typed=reason.substring(i+PREFIX.length());
        int suffix=typed.indexOf(ROLE_SUFFIX);
        return !(suffix<0?typed:typed.substring(0,suffix)).trim().isEmpty();
    }
    static String append(String base,String reason) {
        return reason==null?base:base+" · "+PREFIX+reason.trim()+ROLE_SUFFIX;
    }
    /** Inline reason required for a Supervisor's physical confirmation. */
    static final class Gate {
        private final SessionManager session;
        private final EditText input;
        Gate(Activity host,SessionManager session,LinearLayout form) {
            this.session=session;
            if(!required(session)){input=null;return;}
            input=new EditText(host);
            input.setHint("Enter reason for Supervisor override");
            input.setMinLines(2);
            input.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
            float d=host.getResources().getDisplayMetrics().density;
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xFFF6F1E7);bg.setCornerRadius(16*d);bg.setStroke(Math.max(1,Math.round(d)),0xFFE9E1CF);
            input.setBackground(bg);int pad=Math.round(12*d);input.setPadding(pad,pad,pad,pad);
            android.widget.TextView label=new android.widget.TextView(host);
            label.setText("Supervisor override reason (required)");
            label.setTextColor(0xFF3D3A35);label.setTypeface(null,android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.topMargin=Math.round(16*d);form.addView(label,lp);
            form.setFocusableInTouchMode(true);form.requestFocus();
            form.addView(input,new LinearLayout.LayoutParams(-1,-2));
        }
        void bind(Button button) {
            if(input==null)return;
            Runnable update=()->{boolean ready=!input.getText().toString().trim().isEmpty();
                button.setEnabled(ready);button.setAlpha(ready?1f:.45f);};
            update.run();
            input.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){update.run();}
                public void afterTextChanged(Editable s){}
            });
        }
        String apply(String base) {
            if(!required(session))return base;
            String why=input==null?"":input.getText().toString().trim();
            if(why.isEmpty()){if(input!=null)input.setError("A reason is required");return null;}
            return append(base,why);
        }
    }
    static void authorize(Activity host,SessionManager session,String base,Consumer<String> confirm) {
        if(!required(session)){confirm.accept(base);return;}
        LinearLayout form=new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText reason=new EditText(host);
        reason.setHint("Why are you confirming this task?");
        reason.setMinLines(2);
        reason.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
        form.addView(reason,new LinearLayout.LayoutParams(-1,-2));
        WarehouseSheet.show(host,"Supervisor override",session.getUserName(),form,"Cancel","Confirm override",dialog->{
            String why=reason.getText().toString().trim();
            if(why.isEmpty()){reason.setError("A reason is required");return false;}
            confirm.accept(append(base,why));return true;
        },button->{
            Runnable update=()->{boolean ready=!reason.getText().toString().trim().isEmpty();button.setEnabled(ready);button.setAlpha(ready?1f:.45f);};
            update.run();
            reason.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){update.run();}
                public void afterTextChanged(Editable s){}
            });
        });
    }
    private WarehouseSupervisorOverride() {}
}
