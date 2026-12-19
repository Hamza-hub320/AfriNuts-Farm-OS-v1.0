package com.afrinuts.farmos.debug;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;
import com.afrinuts.farmos.R;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import androidx.fragment.app.FragmentContainerView;
import com.afrinuts.farmos.data.local.entity.*;
import com.afrinuts.farmos.ui.plant.WarehouseFragment;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Debug-only, in-memory layout fixture. No records are saved or uploaded. */
public class WarehouseFixtureActivity extends AppCompatActivity {
    private static Long fixtureBatchId(boolean samplePart,boolean occupied,long sampleId,long id){
        if(samplePart)return Long.valueOf(sampleId);
        if(occupied)return Long.valueOf(id);
        return null;
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_plant_hub);
        int[] navItems={R.id.navHome,R.id.navFarm,R.id.navFinance,R.id.navAnalytics,R.id.navCompliance,R.id.navPlant};
        int[] navIcons={R.id.navHomeIcon,R.id.navFarmIcon,R.id.navFinanceIcon,R.id.navAnalyticsIcon,R.id.navComplianceIcon,R.id.navPlantIcon};
        int[] navLabels={R.id.navHomeText,R.id.navFarmText,R.id.navFinanceText,R.id.navAnalyticsText,R.id.navComplianceText,R.id.navPlantText};
        float density=getResources().getDisplayMetrics().density;
        for(int i=0;i<navItems.length;i++){
            LinearLayout item=findViewById(navItems[i]);
            android.widget.ImageView icon=findViewById(navIcons[i]);
            TextView label=findViewById(navLabels[i]);
            boolean active=i==5;
            item.setVisibility(android.view.View.VISIBLE);
            item.setGravity(android.view.Gravity.CENTER);
            item.setOrientation(active?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
            item.setBackgroundResource(active?R.drawable.bg_nav_active_pill:0);
            item.setPadding(active?(int)(16*density):0,0,active?(int)(16*density):0,0);
            icon.setColorFilter(active?0xFFFFFFFF:0xFFC9C2B4);
            label.setVisibility(active?android.view.View.VISIBLE:android.view.View.GONE);
            item.setLayoutParams(new LinearLayout.LayoutParams(active?-2:(int)(44*density),(int)(48*density)));
        }
        TextView date=findViewById(R.id.plantDateText);
        date.setText("SIMULATION · 10,000 MT");
        ((TextView)findViewById(R.id.plantProfileButton)).setText("HS");
        ViewPager2 pager=findViewById(R.id.viewPager);
        TabLayout tabs=findViewById(R.id.tabLayout);
        String[] zones={"RCN","STAGING","FINISHED","HELD","DISPATCH"};
        String[] prefixes={"RCN","STG","FIN","HELD","DSP"};
        int[] bays={174,10,34,6,20},levels={3,1,3,3,1};
        double[] cap={1440,2500,1500,1500,2500};
        List<WarehouseLocationEntity> bins=new ArrayList<>();List<QualityBatchEntity> lots=new ArrayList<>();
        List<WarehousePartEntity> parts=new ArrayList<>();
        long id=0,now=System.currentTimeMillis();
        QualityBatchEntity sample=new QualityBatchEntity(1,null,null,QualityBatchEntity.SourceType.OWN_FARM,
            "AFN-COOP-ORG-261218-65D030",now-46*86400000L,0,0,0,0,7200,
            QualityBatchEntity.QualityGrade.PREMIUM,"SIMULATION");
        sample.setId(9000000);sample.setBagCount(90);lots.add(sample);
        for(int z=0;z<5;z++)for(int b=1;b<=bays[z];b++){
            String programme=b%2==1?"ORG":"CONV";
            String bay=(b%2==1?"O":"C")+String.format(Locale.ROOT,"%02d",(b+1)/2);
            for(int r=1;r<=10;r++)for(int l=1;l<=levels[z];l++){
                String code=String.format(Locale.ROOT,"%s-%s-%02d-%d",prefixes[z],bay,r,l);
                long n=++id;boolean occupied=n%100<73;
                boolean samplePart=z==0&&b==1&&l==1&&r<=5;
                if(samplePart){
                    occupied=true;
                    parts.add(new WarehousePartEntity("SIM-PART-"+r,1,sample.getId(),code,r,5,18,1440,
                        true,now,"SIMULATION","Shift A",null,null,0,null,null));
                }else if(occupied){
                    QualityBatchEntity lot=new QualityBatchEntity(1,null,null,
                        "ORG".equals(programme)?QualityBatchEntity.SourceType.OWN_FARM:QualityBatchEntity.SourceType.COOPERATIVE,
                        "SIM-"+programme+"-"+String.format(Locale.ROOT,"%06d",n),now-(n%60)*86400000L,
                        0,0,0,0,cap[z],n%2==0?QualityBatchEntity.QualityGrade.PREMIUM:QualityBatchEntity.QualityGrade.STANDARD,"SIMULATION");
                    lot.setId(n);lots.add(lot);
                }
                bins.add(new WarehouseLocationEntity(code,1,zones[z],bay,String.format(Locale.ROOT,"%02d",r),
                    l,cap[z],programme,occupied?"full":"available",fixtureBatchId(samplePart,occupied,sample.getId(),n),now,true));
            }
        }
        pager.setAdapter(new FragmentStateAdapter(this) {
            @Override public int getItemCount(){return 4;}
            @Override public Fragment createFragment(int position){
                if(position==3){
                    WarehouseFragment fragment=WarehouseFragment.newInstance(1);
                    fragment.setScaleFixture(bins,lots);
                    fragment.setScaleFixtureParts(parts);
                    return fragment;
                }
                return new Fragment(){
                    @Override public android.view.View onCreateView(android.view.LayoutInflater inflater,
                            android.view.ViewGroup parent,Bundle state){
                        TextView label=new TextView(requireContext());
                        label.setText("Preview available on Warehouse");
                        label.setPadding(24,24,24,24);
                        return label;
                    }
                };
            }
        });
        new TabLayoutMediator(tabs,pager,(tab,position)->tab.setText(
                new String[]{"Line","Inventory","Machines","Warehouse"}[position])).attach();
        pager.setCurrentItem(3,false);
        android.view.View fab=findViewById(R.id.fabAction);
        fab.setContentDescription("Add bay / bin preview");
        fab.setOnClickListener(v->{
            Fragment fragment=getSupportFragmentManager().findFragmentByTag("f3");
            if(fragment instanceof WarehouseFragment)((WarehouseFragment)fragment).openSetup();
        });
    }
}
