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
        if(tablet)com.afrinuts.farmos.utils.TabletSearch.style(root,R.id.workforceSearchLayout);
        RecyclerView list=root.findViewById(R.id.workforceList); list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter=new WorkforceListAdapter(e->{ selectedEmployeeId=e.getEmployeeId(); if(getActivity() instanceof EmployeeSelectionListener)((EmployeeSelectionListener)getActivity()).onEmployeeSelected(e); },tablet); list.setAdapter(adapter);
        TextInputEditText search=root.findViewById(R.id.workforceSearch); search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){query=s.toString().trim().toLowerCase(Locale.ROOT);render();} public void afterTextChanged(Editable e){}});
        ChipGroup chips=root.findViewById(R.id.workforceFilters); chips.setOnCheckedStateChangeListener((g,ids)->{ if(ids.isEmpty())return; int id=ids.get(0); filter=id==R.id.filterOnSite?"PRESENT":id==R.id.filterOff?"OFF":id==R.id.filterLeave?"LEAVE":"ALL";render(); });
        SwipeRefreshLayout refresh=root.findViewById(R.id.workforceRefresh); refresh.setOnRefreshListener(this::load);
        MaterialButton record=root.findViewById(R.id.recordAttendanceButton); com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role=new com.afrinuts.farmos.utils.SessionManager(requireContext()).getUserRole();
        record.setVisibility(AccessMap.canRecordAttendance(role)?View.VISIBLE:View.GONE);
        record.setOnClickListener(v->{ List<EmployeeEntity> scheduled=new ArrayList<>(); Map<String,AttendanceEntity> existing=new HashMap<>(); Set<String> approvedLeaveEmployeeIds=new HashSet<>(); for(WorkforceListAdapter.Row r:allRows) if(isScheduled(r.employee)){ scheduled.add(r.employee); if(r.attendance!=null)existing.put(r.employee.getEmployeeId(),r.attendance); if(r.hasApprovedLeave)approvedLeaveEmployeeIds.add(r.employee.getEmployeeId()); }
            String uid=new com.afrinuts.farmos.utils.SessionManager(requireContext()).getUserUid();
            long attendanceFarmId=farmId;
            io.execute(()->{
                com.afrinuts.farmos.data.local.entity.UserEntity currentUser=uid==null?null:db.userDao().getUserByUid(uid);
                String employeeId=currentUser==null?null:currentUser.getEmployeeId();
                EmployeeEntity currentEmployee=employeeId==null||employeeId.trim().isEmpty()?null:db.employeeDao().getById(employeeId);
                List<EmployeeEntity> dialogEmployees=scopeAttendanceEmployees(scheduled,role,currentUser,currentEmployee);
                if(getActivity()!=null){getActivity().runOnUiThread(()->{
                    if(!isAdded())return;
                    RecordAttendanceDialog d=RecordAttendanceDialog.newInstance(attendanceFarmId,dialogEmployees,existing,approvedLeaveEmployeeIds); d.setOnSavedListener(this::load); d.show(getParentFragmentManager(),"record-attendance");
                });}
            }); });
    }
    private List<EmployeeEntity> scopeAttendanceEmployees(List<EmployeeEntity> scheduled, com.afrinuts.farmos.data.local.entity.UserEntity.UserRole role, com.afrinuts.farmos.data.local.entity.UserEntity currentUser, EmployeeEntity currentEmployee){
        if(role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR){
            if(currentUser==null||currentEmployee==null)return new ArrayList<>();
            String area=normalizeWorkArea(currentEmployee.getWorkArea());
            List<EmployeeEntity> scoped=new ArrayList<>();
            for(EmployeeEntity employee:scheduled){
                String employeeRole=employee.getRole();
                boolean isCeo=employeeRole!=null&&"chief executive officer".equals(employeeRole.trim().toLowerCase(Locale.ROOT));
                if(!employee.getEmployeeId().equals(currentEmployee.getEmployeeId())&&!employee.isSeniorTeam()&&!isCeo&&area.equals(normalizeWorkArea(employee.getWorkArea())))scoped.add(employee);
            }
            return scoped;
        }
        if(role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.MANAGER){
            List<String> businessRoles=currentUser.getBusinessRolesList();
            String requiredArea=businessRoles.contains("FARM_DIRECTOR")?"FIELD":businessRoles.contains("NDC_MANAGER")?"NDC":null;
            if(requiredArea==null)return new ArrayList<>();
            List<EmployeeEntity> scoped=new ArrayList<>();
            for(EmployeeEntity employee:scheduled){
                String employeeRole=employee.getRole();
                if(employeeRole!=null&&employeeRole.toLowerCase(Locale.ROOT).contains("supervisor")&&requiredArea.equals(normalizeWorkArea(employee.getWorkArea())))scoped.add(employee);
            }
            return scoped;
        }
        if(role==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.CEO){
            List<EmployeeEntity> scoped=new ArrayList<>();
            for(EmployeeEntity employee:scheduled)if(employee.isSeniorTeam())scoped.add(employee);
            return scoped;
        }
        return scheduled;
    }
    private String normalizeWorkArea(String workArea){return "NDC".equals(workArea)?"NDC":"FIELD";}
    private void load(){ if(root==null)return; io.execute(()->{ com.afrinuts.farmos.data.local.entity.FarmEntity farm=db.farmDao().getFirstFarm(); long fid=farm==null?-1:farm.getId(); long today=today(); List<EmployeeEntity> employees=new ArrayList<>(fid>0?db.employeeDao().getActive(fid):Collections.emptyList());
        com.afrinuts.farmos.utils.SessionManager session=new com.afrinuts.farmos.utils.SessionManager(requireContext());
        if(session.getUserRole()==com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR){
            com.afrinuts.farmos.data.local.entity.UserEntity me=db.userDao().getUserByUid(session.getUserUid());
            EmployeeEntity self=me==null||me.getEmployeeId()==null?null:db.employeeDao().getById(me.getEmployeeId());
            if(self==null)employees.clear();
            else {String area=normalizeWorkArea(self.getWorkArea());employees.removeIf(e->!area.equals(normalizeWorkArea(e.getWorkArea())));}
        } if(tablet)employees.sort(Comparator.<EmployeeEntity>comparingInt(e->roleOrder(e.getRole())).thenComparing(e->e.getName(),String.CASE_INSENSITIVE_ORDER)); List<AttendanceEntity> attendance=fid>0?db.attendanceDao().getForDate(today,fid):Collections.emptyList(); Map<String,AttendanceEntity> map=new HashMap<>(); for(AttendanceEntity a:attendance)map.put(a.getEmployeeId(),a);
        Set<String> approvedLeaveCandidates=new HashSet<>();
        if(fid>0){try{com.google.firebase.firestore.QuerySnapshot requests=com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(fid)).collection("leave_requests").whereEqualTo("status","APPROVED").get());for(com.google.firebase.firestore.QueryDocumentSnapshot request:requests){Object startValue=request.get("startDate"),endValue=request.get("endDate");if(startValue instanceof Number&&endValue instanceof Number&&((Number)startValue).longValue()<=today&&today<=((Number)endValue).longValue()){String employeeId=request.getString("employeeId");if(employeeId!=null&&!employeeId.isEmpty())approvedLeaveCandidates.add(employeeId);}}}catch(Exception ignored){approvedLeaveCandidates.clear();if(Thread.currentThread().isInterrupted())Thread.currentThread().interrupt();}}
        Set<String> approvedLeaveEmployeeIds=new HashSet<>();List<WorkforceListAdapter.Row> rows=new ArrayList<>();for(EmployeeEntity e:employees){boolean hasApprovedLeave=isScheduled(e)&&approvedLeaveCandidates.contains(e.getEmployeeId());if(hasApprovedLeave)approvedLeaveEmployeeIds.add(e.getEmployeeId());AttendanceEntity a=map.get(e.getEmployeeId());String state=a==null?(hasApprovedLeave?"ABSENT_LEAVE":isScheduled(e)?null:"OFF"):a.getStatus();rows.add(new WorkforceListAdapter.Row(e,a,state,hasApprovedLeave));} if(getActivity()!=null)getActivity().runOnUiThread(()->{farmId=fid; allRows.clear();allRows.addAll(rows); render(); SwipeRefreshLayout r=root.findViewById(R.id.workforceRefresh);r.setRefreshing(false);}); }); }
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
