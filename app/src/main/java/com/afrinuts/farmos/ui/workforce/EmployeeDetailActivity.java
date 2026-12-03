package com.afrinuts.farmos.ui.workforce;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.afrinuts.farmos.R;
public class EmployeeDetailActivity extends AppCompatActivity {
 public static final String EXTRA_EMPLOYEE_ID="farm_open_employee_id";
 @Override protected void onCreate(Bundle state){super.onCreate(state);String id=getIntent().getStringExtra(EXTRA_EMPLOYEE_ID);if(id==null){finish();return;}LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(0xFFFAF7F0);page.setPadding(dp(16),dp(12),dp(16),dp(16));FrameLayout head=new FrameLayout(this);ImageButton back=new ImageButton(this);back.setImageResource(R.drawable.ic_finance_back_chevron);back.setScaleType(ImageButton.ScaleType.CENTER);back.setPadding(dp(12),dp(12),dp(12),dp(12));back.setBackgroundResource(R.drawable.bg_farm_action_circle);back.setContentDescription("Back");FrameLayout.LayoutParams backParams=new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.START|Gravity.CENTER_VERTICAL);head.addView(back,backParams);back.setOnClickListener(v->finish());TextView title=new TextView(this);title.setText("Employee details");title.setTextSize(17);title.setTextColor(0xFF1C1B1A);title.setTypeface(null,android.graphics.Typeface.BOLD);title.setGravity(Gravity.CENTER);FrameLayout.LayoutParams titleParams=new FrameLayout.LayoutParams(-1,dp(44),Gravity.CENTER);head.addView(title,titleParams);page.addView(head,new LinearLayout.LayoutParams(-1,dp(44)));FrameLayout frame=new FrameLayout(this);page.addView(frame,new LinearLayout.LayoutParams(-1,0,1));setContentView(page);frame.setId(View.generateViewId());getSupportFragmentManager().beginTransaction().replace(frame.getId(),EmployeeDetailFragment.newInstance(id)).commit();}
 private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
}
