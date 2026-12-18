package com.afrinuts.farmos.ui.plant;

import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.utils.AccessMap;
import com.afrinuts.farmos.utils.SessionManager;

public class MachineDetailActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);setContentView(com.afrinuts.farmos.R.layout.activity_machine_detail);long farm=getIntent().getLongExtra("farm",-1);String id=getIntent().getStringExtra("machine");
        android.content.Context app=getApplicationContext();
        new Thread(()->{
            UserEntity u=AppDatabase.getInstance(app).userDao().getUserByUid(new SessionManager(app).getUserUid());
            boolean ok=u!=null&&u.getFarmId()==farm&&AccessMap.canViewMachines(u.getRole(),u.getBusinessRoles());
            runOnUiThread(()->{if(!ok||id==null){finish();return;}
                FrameLayout root=findViewById(com.afrinuts.farmos.R.id.machineDetailHost);
                if(state==null)getSupportFragmentManager().beginTransaction().replace(root.getId(),MachineDetailFragment.create(farm,id)).commit();
            });
        }).start();
    }
}
