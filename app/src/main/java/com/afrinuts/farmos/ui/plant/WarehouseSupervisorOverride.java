package com.afrinuts.farmos.ui.plant;

import android.app.Activity;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.SessionManager;
import java.util.function.Consumer;

/** Supervisors confirm physical warehouse work through an audited override. */
final class WarehouseSupervisorOverride {
    private static final String PREFIX="Supervisor override: ";
    static boolean required(SessionManager session) {
        return session.getUserRole()==UserEntity.UserRole.SUPERVISOR;
    }
    static boolean valid(SessionManager session,String reason) {
        if(!required(session))return true;
        if(reason==null)return false;
        int i=reason.indexOf(PREFIX);
        return i>=0 && !reason.substring(i+PREFIX.length()).trim().isEmpty();
    }
    static String append(String base,String reason) {
        return reason==null?base:base+" · "+PREFIX+reason;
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
        });
    }
    private WarehouseSupervisorOverride() {}
}
