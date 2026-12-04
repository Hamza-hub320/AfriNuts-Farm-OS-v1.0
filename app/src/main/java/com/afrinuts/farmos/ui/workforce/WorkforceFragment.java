package com.afrinuts.farmos.ui.workforce;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.AttendanceEntity;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.ui.farm.FarmHubActivity;
import com.afrinuts.farmos.utils.AccessMap;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WorkforceFragment extends Fragment {
    public interface EmployeeSelectionListener { boolean onEmployeeSelected(EmployeeEntity employee); }
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<WorkforceListAdapter.Row> allRows = new ArrayList<>();
    private AppDatabase db; private WorkforceListAdapter adapter; private long farmId; private String filter="ALL", query=""; private View root; private boolean tablet; private String selectedEmployeeId;
    public WorkforceFragment() { }
    @Nullable @Override public View onCreateView(@NonNull LayoutInflater i,@Nullable ViewGroup c,@Nullable Bundle s){ root=i.inflate(R.layout.fragment_workforce,c,false); db=AppDatabase.getInstance(requireContext()); setup(); load(); return root; }
    private void setup(){
        tablet=requireActivity().findViewById(R.id.detailContainer)!=null;
        RecyclerView list=root.findViewById(R.id.workforceList); list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter=new WorkforceListAdapter(e->{ selectedEmployeeId=e.getEmployeeId(); if(getActivity() instanceof EmployeeSelectionListener)((EmployeeSelectionListener)getActivity()).onEmployeeSelected(e); },tablet); list.setAdapter(adapter);
        TextInputEditText search=root.findViewById(R.id.workforceSearch); search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString().trim().toLowerCase(Locale.ROOT);render();} public void afterTextChanged(Editable e){}});
        ChipGroup chips=root.findViewById(R.id.workforceFilters); chips.setOnCheckedStateChangeListener((g,ids)->{ if(ids.isEmpty())return; int id=ids.get(0); filter=id==R.id.filterOnSite?"PRESENT":id==R.id.filterOff?"OFF":id==R.id.filterLeave?"LEAVE":"ALL";render(); });
        SwipeRefreshLayout refresh=root.findViewById(R.id.workforceRefresh); refresh.setOnRefreshListener(this::load);
        MaterialButton record=root.findViewById(R.id.recordAttendanceButton); com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role=new com.afrinuts.farmos.utils.SessionManager(requireContext()).getUserRole();
        record.setVisibility(AccessMap.canRecordAttendance(role)?View.VISIBLE:View.GONE);
        record.setOnClickListener(v->{ List<EmployeeEntity> scheduled=new ArrayList<>(); Map<String,AttendanceEntity> existing=new HashMap<>(); for(WorkforceListAdapter.Row r:allRows) if(isScheduled(r.employee)){ scheduled.add(r.employee); if(r.attendance!=null)existing.put(r.employee.getEmployeeId(),r.attendance); }
            RecordAttendanceDialog d=RecordAttendanceDialog.newInstance(farmId,scheduled,existing); d.setOnSavedListener(this::load); d.show(getParentFragmentManager(),"record-attendance"); });
    }
    private void load(){ if(root==null)return; io.execute(()->{ com.afrinuts.farmos.data.local.entity.FarmEntity farm=db.farmDao().getFirstFarm(); long fid=farm==null?-1:farm.getId(); long today=today(); List<EmployeeEntity> employees=fid>0?db.employeeDao().getActive(fid):Collections.emptyList(); if(tablet)employees.sort(Comparator.<EmployeeEntity>comparingInt(e->roleOrder(e.getRole())).thenComparing(e->e.getName(),String.CASE_INSENSITIVE_ORDER)); List<AttendanceEntity> attendance=fid>0?db.attendanceDao().getForDate(today,fid):Collections.emptyList(); Map<String,AttendanceEntity> map=new HashMap<>(); for(AttendanceEntity a:attendance)map.put(a.getEmployeeId(),a); List<WorkforceListAdapter.Row> rows=new ArrayList<>(); for(EmployeeEntity e:employees){ AttendanceEntity a=map.get(e.getEmployeeId()); String state=a==null?(isScheduled(e)?null:"OFF"):a.getStatus(); rows.add(new WorkforceListAdapter.Row(e,a,state)); } if(getActivity()!=null)getActivity().runOnUiThread(()->{farmId=fid; allRows.clear();allRows.addAll(rows); render(); SwipeRefreshLayout r=root.findViewById(R.id.workforceRefresh);r.setRefreshing(false);}); }); }
    private int roleOrder(String role){if(role==null)return 6;switch(role){case "Chief Executive Officer":return 0;case "Chief Operating Officer":return 1;case "Farm Director":return 2;case "Commercial Director":return 3;case "Compliance Officer":return 4;case "Chief Technology Officer":return 5;default:return 6;}}
    private void render(){ if(root==null)return; int total=allRows.size(),onsite=0,off=0,leave=0; ArrayList<WorkforceListAdapter.Row> shown=new ArrayList<>(); for(WorkforceListAdapter.Row r:allRows){String s=r.state;if("PRESENT".equals(s))onsite++;else if("ABSENT_LEAVE".equals(s))leave++;else if("OFF".equals(s)||"ABSENT_UNAUTHORISED".equals(s))off++;
        boolean match="ALL".equals(filter)||("PRESENT".equals(filter)&&"PRESENT".equals(s))||("LEAVE".equals(filter)&&"ABSENT_LEAVE".equals(s))||("OFF".equals(filter)&&("OFF".equals(s)||"ABSENT_UNAUTHORISED".equals(s)));
        String hay=(r.employee.getName()+" "+r.employee.getRole()).toLowerCase(Locale.ROOT); if(match&&(query.isEmpty()||hay.contains(query)))shown.add(r); }
        ((Chip)root.findViewById(R.id.filterAll)).setText("All "+total);((Chip)root.findViewById(R.id.filterOnSite)).setText("On site "+onsite);((Chip)root.findViewById(R.id.filterOff)).setText("Off today "+off);((Chip)root.findViewById(R.id.filterLeave)).setText("On leave "+leave);
        TextView totalCard = root.findViewById(R.id.workforceTotal);
        if (totalCard != null) totalCard.setText(String.valueOf(total));
        TextView onSiteCard = root.findViewById(R.id.workforceOnSite);
        if (onSiteCard != null) onSiteCard.setText(String.valueOf(onsite));
        adapter.submit(shown); adapter.setSelectedEmployeeId(selectedEmployeeId); root.findViewById(R.id.workforceEmpty).setVisibility(total==0?View.VISIBLE:View.GONE);
    }
    private boolean isScheduled(EmployeeEntity e){java.text.SimpleDateFormat formatter=new java.text.SimpleDateFormat("EEE",Locale.US);formatter.setTimeZone(java.util.TimeZone.getTimeZone("Africa/Abidjan"));String d=formatter.format(new Date());String fixed=e.getFixedDays();return fixed!=null&&!fixed.trim().isEmpty()&&fixed.toLowerCase(Locale.ROOT).contains(d.toLowerCase(Locale.ROOT));}
    static long today(){Calendar c=Calendar.getInstance(java.util.TimeZone.getTimeZone("Africa/Abidjan"));c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);return c.getTimeInMillis();}
    @Override public void onResume(){super.onResume();if(root!=null)load();}
}
