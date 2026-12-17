package com.afrinuts.farmos.ui.plant;

import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.annotation.Nullable;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.ui.BaseActivity;
import com.afrinuts.farmos.utils.AccessMap;

/** Phone host for details opened from the Inventory tab. */
public class InventoryDetailActivity extends BaseActivity {
    public static final String EXTRA_BATCH_ID="inventory_batch_id";
    public static final String EXTRA_KIND="inventory_kind";
    void sendInventoryRcn(String batchId){PlantHubActivity.sendRcnLotFromDetail(this,batchId);}
    @Override protected boolean checkRoleAccess(){
        UserEntity user=null; android.os.StrictMode.ThreadPolicy old=android.os.StrictMode.getThreadPolicy();
        try{android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder(old).permitAll().build());user=AppDatabase.getInstance(this).userDao().getUserByUid(sessionManager.getUserUid());}
        catch(Exception ignored){} finally{android.os.StrictMode.setThreadPolicy(old);}
        return AccessMap.canOpenScreen("InventoryDetailActivity",sessionManager.getUserRole(),user==null?"":user.getBusinessRoles());
    }
    @Override protected void onCreate(@Nullable Bundle state){super.onCreate(state);if(isFinishing())return;FrameLayout root=new FrameLayout(this);int id=android.view.View.generateViewId();root.setId(id);root.setBackgroundColor(androidx.core.content.ContextCompat.getColor(this,R.color.background));setContentView(root);String batch=getIntent().getStringExtra(EXTRA_BATCH_ID);String kind=getIntent().getStringExtra(EXTRA_KIND);androidx.fragment.app.Fragment detail="WIP".equals(kind)?LotDetailFragment.newInstance(batch,true):"RCN".equals(kind)?RcnDetailFragment.newInstance(batch):FinishedKernelsDetailFragment.newInstance(batch);getSupportFragmentManager().beginTransaction().replace(id,detail).commit();}
}
