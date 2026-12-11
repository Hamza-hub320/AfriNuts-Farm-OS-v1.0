package com.afrinuts.farmos.ui.plant;

import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseActivity;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.AccessMap;

public class LotDetailActivity extends BaseActivity {
    public static final String EXTRA_BATCH_ID="plant_batch_id";
    @Override protected boolean checkRoleAccess() {
        UserEntity user = null;
        android.os.StrictMode.ThreadPolicy old = android.os.StrictMode.getThreadPolicy();
        try {
            android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder(old).permitAll().build());
            user = AppDatabase.getInstance(this).userDao().getUserByUid(sessionManager.getUserUid());
        } catch (Exception ignored) {
            // Match the hub gate: a local user lookup failure leaves business roles empty.
        } finally {
            android.os.StrictMode.setThreadPolicy(old);
        }
        String businessRoles = user == null ? "" : user.getBusinessRoles();
        return AccessMap.canOpenHub(5, sessionManager.getUserRole(), businessRoles);
    }
    @Override protected void onCreate(@Nullable Bundle state){super.onCreate(state);if(isFinishing())return;FrameLayout root=new FrameLayout(this);root.setId(android.view.View.generateViewId());root.setBackgroundColor(androidx.core.content.ContextCompat.getColor(this,R.color.background));setContentView(root);String id=getIntent().getStringExtra(EXTRA_BATCH_ID);getSupportFragmentManager().beginTransaction().replace(root.getId(),LotDetailFragment.newInstance(id)).commit();}
}
