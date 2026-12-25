package com.afrinuts.farmos.ui.farm;

import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.BaseHubActivity;
import com.afrinuts.farmos.ui.blocks.BlocksFragment;
import com.afrinuts.farmos.ui.tasks.TasksFragment;
import com.afrinuts.farmos.ui.workers.WorkerDashboardFragment;
import com.afrinuts.farmos.ui.workforce.WorkforceFragment;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.ui.suppliers.SuppliersFragment;
import com.afrinuts.farmos.data.remote.WeatherResponse;
import com.afrinuts.farmos.data.repository.WeatherRepository;
import com.afrinuts.farmos.ui.settings.SettingsActivity;
import com.afrinuts.farmos.ui.users.UsersListActivity;
import com.afrinuts.farmos.ui.auth.LoginActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.gson.Gson;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FarmHubActivity extends BaseHubActivity implements
        com.afrinuts.farmos.ui.blocks.BlocksFragment.BlockSelectionListener,
        com.afrinuts.farmos.ui.blocks.BlockDetailFragment.Listener,
        com.afrinuts.farmos.ui.suppliers.SuppliersFragment.SupplierSelectionListener,
        com.afrinuts.farmos.ui.suppliers.SupplierDetailFragment.Listener,
        com.afrinuts.farmos.ui.tasks.TasksFragment.TaskSelectionListener,
        com.afrinuts.farmos.ui.tasks.TaskDetailFragment.Listener,
        com.afrinuts.farmos.ui.workers.WorkerDashboardFragment.WorkerSelectionListener,
        WorkforceFragment.EmployeeSelectionListener {

    public static final String EXTRA_OPEN_SUPPLIER_ID = "farm_open_supplier_id";
    public static final String EXTRA_OPEN_BLOCK_ID = "farm_open_block_id";
    public static final String EXTRA_OPEN_TASK_ID = "farm_open_task_id";
    public static final String EXTRA_OPEN_WORKER_NAME = "farm_open_worker_name";
    public static final String EXTRA_OPEN_EMPLOYEE_ID = "farm_open_employee_id";

    private ViewPager2 viewPager;
    private TabLayout tabLayout;
    private FloatingActionButton fabAdd;
    private FarmPagerAdapter pagerAdapter;

    // Track which tabs are visible based on role
    private List<TabItem> visibleTabs = new ArrayList<>();
    private int currentPosition = 0;
    private android.widget.FrameLayout detailContainer;

    @Override
    protected int getLayoutResourceId() {
        return R.layout.activity_farm_hub;
    }

    @Override
    protected int getCurrentNavItem() {
        return 1;
    }

    @Override
    protected void onHubCreate(Bundle savedInstanceState) {
        initViews();
        determineVisibleTabs();
        setupViewPager();
        setupFab();
        setupFarmHeader();
        openRequestedSupplier();
        openRequestedBlock();
        openRequestedTask();
        openRequestedWorker();
        openRequestedEmployee();
    }

    private void openRequestedBlock() {
        if (getIntent() == null || !getIntent().hasExtra(EXTRA_OPEN_BLOCK_ID)) return;
        long blockId = getIntent().getLongExtra(EXTRA_OPEN_BLOCK_ID, -1);
        if (blockId < 0) return;
        for (int i = 0; i < visibleTabs.size(); i++) {
            if (visibleTabs.get(i).type == TabType.BLOCKS) {
                viewPager.setCurrentItem(i, false);
                Fragment fragment = pagerAdapter.getFragment(i);
                if (fragment instanceof BlocksFragment) {
                    viewPager.post(() -> ((BlocksFragment) fragment).openBlockById(blockId));
                }
                return;
            }
        }
    }

    private void openRequestedSupplier() {
        if (getIntent() == null || !getIntent().hasExtra(EXTRA_OPEN_SUPPLIER_ID)) return;
        long supplierId = getIntent().getLongExtra(EXTRA_OPEN_SUPPLIER_ID, -1);
        if (supplierId < 0) return;
        for (int i = 0; i < visibleTabs.size(); i++) {
            if (visibleTabs.get(i).type == TabType.SUPPLIERS) {
                viewPager.setCurrentItem(i, false);
                Fragment fragment = pagerAdapter.getFragment(i);
                if (fragment instanceof SuppliersFragment) {
                    ((SuppliersFragment) fragment).openSupplierById(supplierId);
                }
                return;
            }
        }
    }

    private void openRequestedTask() {
        if (getIntent() == null || !getIntent().hasExtra(EXTRA_OPEN_TASK_ID)) return;
        long id = getIntent().getLongExtra(EXTRA_OPEN_TASK_ID, -1);
        if (id < 0) return;
        for (int i = 0; i < visibleTabs.size(); i++) if (visibleTabs.get(i).type == TabType.TASKS) {
            viewPager.setCurrentItem(i, false);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.detailContainer, com.afrinuts.farmos.ui.tasks.TaskDetailFragment.newInstance(id), "tablet-task-detail")
                    .commit();
            return;
        }
    }

    private void openRequestedWorker() {
        if (getIntent() == null) return;
        String name = getIntent().getStringExtra(EXTRA_OPEN_WORKER_NAME);
        if (name == null || name.trim().isEmpty()) return;
        for (int i = 0; i < visibleTabs.size(); i++) if (visibleTabs.get(i).type == TabType.WORKERS) {
            viewPager.setCurrentItem(i, false);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.detailContainer, com.afrinuts.farmos.ui.workers.WorkerDetailFragment.newInstance(name), "tablet-worker-detail")
                    .commit();
            return;
        }
    }

    private void openRequestedEmployee() {
        if (getIntent() == null) return;
        String id = getIntent().getStringExtra(EXTRA_OPEN_EMPLOYEE_ID);
        if (id == null || id.trim().isEmpty()) return;
        for (int i = 0; i < visibleTabs.size(); i++) if (visibleTabs.get(i).type == TabType.WORKFORCE) {
            viewPager.setCurrentItem(i, false);
            if (detailContainer == null) {
                Intent intent = new Intent(this, com.afrinuts.farmos.ui.workforce.EmployeeDetailActivity.class);
                intent.putExtra(com.afrinuts.farmos.ui.workforce.EmployeeDetailActivity.EXTRA_EMPLOYEE_ID, id);
                startActivity(intent);
                return;
            }
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.detailContainer, com.afrinuts.farmos.ui.workforce.EmployeeDetailFragment.newInstance(id), "tablet-employee-detail")
                    .commit();
            return;
        }
    }

    private void setupFarmHeader() {
        TextView date = findViewById(R.id.farmDate);
        TextView weatherChip = findViewById(R.id.farmWeatherChip);
        View profile = findViewById(R.id.farmProfileButton);
        wireNotificationBell(R.id.farmNotificationButton);
        if (profile instanceof TextView) ((TextView) profile).setText(new com.afrinuts.farmos.data.local.entity.UserEntity(sessionManager.getUserName(), null, null, null, null).getInitials());
        if (date != null) {
            date.setText(new SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(new Date()) + " · Odienné");
        }
        if (profile != null) {
            profile.setOnClickListener(v -> showFarmAccountMenu(profile));
        }
        if (sessionManager.isSupervisor() && sessionManager.getSupervisorArea() == null
                && viewPager != null && viewPager.getParent() instanceof android.widget.LinearLayout) {
            TextView notice = new TextView(this);
            notice.setText(com.afrinuts.farmos.utils.AccessMap.supervisorAreaDeniedMessage());
            notice.setTextColor(0xFF625D55);
            notice.setTextSize(13);
            notice.setPadding(dp(14), dp(10), dp(14), dp(10));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xFFF3EAD8);
            bg.setCornerRadius(dp(16));
            notice.setBackground(bg);
            android.widget.LinearLayout host = (android.widget.LinearLayout) viewPager.getParent();
            android.widget.LinearLayout.LayoutParams params = new android.widget.LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(8);
            host.addView(notice, host.indexOfChild(viewPager), params);
        }
        if (detailContainer != null && weatherChip != null) {
            android.graphics.drawable.Drawable weatherIcon = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_wb_sunny);
            if (weatherIcon != null) {
                int iconSize = dp(19);
                weatherIcon.setBounds(0, 0, iconSize, iconSize);
                androidx.core.graphics.drawable.DrawableCompat.setTint(weatherIcon, 0xFFCC8A18);
                weatherChip.setCompoundDrawables(weatherIcon, null, null, null);
                weatherChip.setCompoundDrawablePadding(dp(8));
            }
        }
        if (weatherChip == null) return;

        WeatherRepository repository = new WeatherRepository(this);
        repository.getCurrentWeather(new WeatherRepository.WeatherCallback() {
            @Override public void onSuccess(WeatherResponse weather) {
                if (weather == null || weather.getCurrent() == null) return;
                runOnUiThread(() -> {
                    String condition = weather.getCurrent().getCondition() == null ? "" : weather.getCurrent().getCondition().getText();
                    weatherChip.setText(String.format(Locale.getDefault(), "%.0f° · %s", weather.getCurrent().getTempC(), condition));
                    weatherChip.setOnClickListener(v -> {
                        Intent intent = new Intent(FarmHubActivity.this, com.afrinuts.farmos.ui.weather.WeatherActivity.class);
                        intent.putExtra("weather_json", new Gson().toJson(weather));
                        startActivity(intent);
                    });
                });
            }
            @Override public void onError(String error) {
                runOnUiThread(() -> {
                    weatherChip.setText("Weather");
                    weatherChip.setOnClickListener(v -> startActivity(new Intent(FarmHubActivity.this,
                            com.afrinuts.farmos.ui.weather.WeatherActivity.class)));
                });
            }
        });
    }

    private void showFarmAccountMenu(View anchor) {
        String uid = sessionManager.getUserUid();
        new Thread(() -> {
            com.afrinuts.farmos.data.local.entity.UserEntity currentUser = null;
            try {
                if (uid != null) currentUser = com.afrinuts.farmos.data.local.database.AppDatabase
                        .getInstance(getApplicationContext()).userDao().getUserByUid(uid);
            } catch (Exception ignored) { }
            boolean canAddLeave = sessionManager.isCEO() || sessionManager.isOwner()
                    || (currentUser != null && currentUser.getBusinessRolesList().contains("HR"));
            runOnUiThread(() -> showFarmAccountMenu(anchor, canAddLeave));
        }, "account-menu-role-check").start();
    }

    private void showFarmAccountMenu(View anchor, boolean canAddLeave) {
        if (isFinishing() || anchor.getWindowToken() == null) return;
        PopupWindow popup = new PopupWindow(this);
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), 0xFFE9E1CF);
        menu.setBackground(bg);
        if (sessionManager.canManageUsers()) addMenuRow(menu, popup, "Team", R.drawable.ic_person_add, () ->
                startActivity(new Intent(this, UsersListActivity.class)));
        addMenuRow(menu, popup, "Settings", R.drawable.ic_settings, () -> startActivity(new Intent(this, SettingsActivity.class)));
        if (sessionManager.isOwner() || sessionManager.isCEO() || sessionManager.isManager())
            addMenuRow(menu, popup, "Sync Center", R.drawable.ic_sync, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.sync.SyncCenterActivity.class)));
        if (com.afrinuts.farmos.utils.AccessMap.canOpenScreen("IntegrityCenterActivity", sessionManager.getUserRole()))
            addMenuRow(menu, popup, "Integrity Center", R.drawable.ic_security, () ->
                    startActivity(new Intent(this, com.afrinuts.farmos.ui.integrity.IntegrityCenterActivity.class)));
        if (canAddLeave) addMenuRow(menu, popup, "Add leave request", R.drawable.ic_calendar_add, () ->
                com.afrinuts.farmos.ui.workforce.AddLeaveRequestDialog.newInstance()
                        .show(getSupportFragmentManager(), "AddLeaveRequestDialog"));
        View divider = new View(this);
        divider.setBackgroundColor(0xFFE9E1CF);
        menu.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        addMenuRow(menu, popup, "Logout", R.drawable.ic_logout, () -> com.afrinuts.farmos.ui.LogoutConfirmationDialog.show(this, () -> {
                    sessionManager.logout();
                    com.afrinuts.farmos.data.notifications.WarehousePushTokens.signOut();
                    Intent intent = new Intent(this, LoginActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                }));
        popup.setContentView(menu);
        popup.setWidth(dp(220));
        popup.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setElevation(dp(8));
        popup.showAsDropDown(anchor, -dp(176), dp(8));
    }

    private void addMenuRow(LinearLayout menu, PopupWindow popup, String title, int iconRes, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0xFFEFEAE2),
                new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT), null));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(title.equals("Logout") ? 0xFFB3402A : 0xFF1C1B1A);
        row.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView text = new TextView(this);
        text.setText(title);
        text.setTextColor(title.equals("Logout") ? 0xFFB3402A : 0xFF1C1B1A);
        text.setTextSize(15);
        text.setTypeface(Typeface.create(ResourcesCompat.getFont(this, R.font.manrope_medium), Typeface.NORMAL));
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1);
        textParams.setMarginStart(dp(12));
        row.addView(text, textParams);
        menu.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
        row.setOnClickListener(v -> { popup.dismiss(); action.run(); });
    }

    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    /**
     * Determine which tabs to show based on user role
     */
    private void determineVisibleTabs() {
        visibleTabs.clear();

        for (String key : com.afrinuts.farmos.utils.AccessMap.farmTabs(sessionManager.getUserRole(), sessionManager.getBusinessRoles())) {
            switch (key) {
                case "BLOCKS": visibleTabs.add(new TabItem("Blocks", R.drawable.ic_view_list, TabType.BLOCKS)); break;
                case "SUPPLIERS": visibleTabs.add(new TabItem(detailContainer == null ? "Sup." : "Suppliers", R.drawable.ic_people, TabType.SUPPLIERS)); break;
                case "TASKS": visibleTabs.add(new TabItem("Tasks", R.drawable.ic_task, TabType.TASKS)); break;
                case "WORKERS": visibleTabs.add(new TabItem(detailContainer == null ? "Crew" : "Workers", R.drawable.ic_people, TabType.WORKERS)); break;
                case "WORKFORCE": visibleTabs.add(new TabItem(detailContainer == null ? "Staff" : "Workforce", R.drawable.ic_people, TabType.WORKFORCE)); break;
                default: throw new IllegalStateException("Unknown Farm tab: " + key);
            }
        }
    }

    private void initViews() {
        viewPager = findViewById(R.id.viewPager);
        tabLayout = findViewById(R.id.tabLayout);
        fabAdd = findViewById(R.id.fabAdd);
        detailContainer = findViewById(R.id.detailContainer);

        // Initially hide FAB until we know which tab is active
        fabAdd.hide();
    }

    private void setupViewPager() {
        pagerAdapter = new FarmPagerAdapter(this, visibleTabs);
        viewPager.setAdapter(pagerAdapter);

        new TabLayoutMediator(tabLayout, viewPager, (tab, position) -> {
            TabItem tabItem = visibleTabs.get(position);
            tab.setText(tabItem.title);
            TextView label = new TextView(this);
            label.setTextAppearance(getResources().getConfiguration().smallestScreenWidthDp >= 600
                    ? R.style.TextAppearance_PlantTabletTab : R.style.TextAppearance_FinanceTab);
            label.setText(tabItem.title);
            label.setGravity(Gravity.CENTER);
            label.setIncludeFontPadding(false);
            label.setTextColor(position == viewPager.getCurrentItem() ? Color.WHITE : 0xFF59544C);
            label.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            tab.setCustomView(label);
        }).attach();
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600) {
            com.afrinuts.farmos.utils.TabletTabs.fill(tabLayout);
        }
        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { setFarmTabLabelColor(tab, true); }
            @Override public void onTabUnselected(TabLayout.Tab tab) { setFarmTabLabelColor(tab, false); }
            @Override public void onTabReselected(TabLayout.Tab tab) { setFarmTabLabelColor(tab, true); }
        });
        for (int i = 0; i < tabLayout.getTabCount(); i++) {
            TabLayout.Tab tab = tabLayout.getTabAt(i);
            if (tab != null) setFarmTabLabelColor(tab, tab.isSelected());
        }

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                currentPosition = position;
                updateFabForTab(position);
                if (detailContainer != null) {
                    showDetailPlaceholder();
                    Fragment current = pagerAdapter.getFragment(position);
                    if (visibleTabs.get(position).type == TabType.BLOCKS && current instanceof BlocksFragment) {
                        ((BlocksFragment) current).showSelectedTabletDetail();
                    } else if (visibleTabs.get(position).type == TabType.SUPPLIERS && current instanceof SuppliersFragment) {
                        ((SuppliersFragment) current).showSelectedTabletDetail();
                    } else if (visibleTabs.get(position).type == TabType.TASKS && current instanceof TasksFragment) {
                        ((TasksFragment) current).showSelectedTabletDetail();
                    } else if (visibleTabs.get(position).type == TabType.WORKERS && current instanceof WorkerDashboardFragment) {
                        ((WorkerDashboardFragment) current).showSelectedTabletDetail();
                    }
                }
            }
        });
    }

    @Override public boolean onBlockSelected(com.afrinuts.farmos.data.local.entity.BlockEntity block) {
        if (detailContainer == null || block == null) return false;
        if (!isCurrentTabletTab(TabType.BLOCKS)) return true;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, com.afrinuts.farmos.ui.blocks.BlockDetailFragment.newInstance(block.getId()), "tablet-block-detail")
                .commit();
        return true;
    }

    @Override public void onBlockDeleted(long blockId) {
        showDetailPlaceholder();
        Toast.makeText(this, "Block deleted", Toast.LENGTH_SHORT).show();
    }

    @Override public boolean onSupplierSelected(com.afrinuts.farmos.data.local.entity.SupplierEntity supplier) {
        if (detailContainer == null || supplier == null) return false;
        if (!isCurrentTabletTab(TabType.SUPPLIERS)) return true;
        for (int i = detailContainer.getChildCount() - 1; i >= 0; i--) {
            View child = detailContainer.getChildAt(i);
            if (child instanceof TextView) detailContainer.removeViewAt(i);
        }
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, com.afrinuts.farmos.ui.suppliers.SupplierDetailFragment.newInstance(supplier.getId()), "tablet-supplier-detail")
                .commitNow();
        return true;
    }

    @Override public void onSupplierDeleted(long supplierId) {
        showDetailPlaceholder();
        Toast.makeText(this, "Supplier deleted", Toast.LENGTH_SHORT).show();
    }

    @Override public boolean onTaskSelected(com.afrinuts.farmos.data.local.entity.TaskEntity task) {
        if (detailContainer == null || task == null) return false;
        if (!isCurrentTabletTab(TabType.TASKS)) return true;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, com.afrinuts.farmos.ui.tasks.TaskDetailFragment.newInstance(task.getId()), "tablet-task-detail")
                .commitNow();
        return true;
    }

    private boolean isCurrentTabletTab(TabType expected) {
        return detailContainer != null && currentPosition >= 0 && currentPosition < visibleTabs.size()
                && visibleTabs.get(currentPosition).type == expected;
    }

    @Override public void onTaskDeleted(long taskId) {
        showDetailPlaceholder();
        Toast.makeText(this, "Task deleted", Toast.LENGTH_SHORT).show();
    }

    @Override public void onTaskAccessDenied() {
        showDetailPlaceholder();
        Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.taskAreaDeniedMessage(), Toast.LENGTH_LONG).show();
    }

    @Override public boolean onWorkerSelected(String workerName) {
        if (detailContainer == null || workerName == null) return false;
        if (!isCurrentTabletTab(TabType.WORKERS)) return true;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, com.afrinuts.farmos.ui.workers.WorkerDetailFragment.newInstance(workerName), "tablet-worker-detail")
                .commitNow();
        return true;
    }

    @Override public boolean onEmployeeSelected(EmployeeEntity employee) {
        if (employee == null) return false;
        if (detailContainer == null) {
            Intent intent = new Intent(this, com.afrinuts.farmos.ui.workforce.EmployeeDetailActivity.class);
            intent.putExtra(com.afrinuts.farmos.ui.workforce.EmployeeDetailActivity.EXTRA_EMPLOYEE_ID, employee.getEmployeeId());
            startActivity(intent);
            return true;
        }
        if (!isCurrentTabletTab(TabType.WORKFORCE)) return true;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, com.afrinuts.farmos.ui.workforce.EmployeeDetailFragment.newInstance(employee.getEmployeeId()), "tablet-employee-detail")
                .commitNow();
        return true;
    }

    private void showDetailPlaceholder() {
        if (detailContainer == null) return;
        boolean isWorkforce = currentPosition >= 0 && currentPosition < visibleTabs.size()
                && visibleTabs.get(currentPosition).type == TabType.WORKFORCE;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContainer, DetailPlaceholderFragment.newInstance(isWorkforce))
                .commitNow();
    }

    public static class DetailPlaceholderFragment extends Fragment {
        private static final String ARG_IS_WORKFORCE = "isWorkforce";

        public static DetailPlaceholderFragment newInstance(boolean isWorkforce) {
            Bundle args = new Bundle();
            args.putBoolean(ARG_IS_WORKFORCE, isWorkforce);
            DetailPlaceholderFragment fragment = new DetailPlaceholderFragment();
            fragment.setArguments(args);
            return fragment;
        }

        @Override public View onCreateView(@NonNull android.view.LayoutInflater inflater,
                android.view.ViewGroup container, Bundle state) {
            TextView empty = new TextView(requireContext());
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(32), dp(32), dp(32), dp(32));
            Bundle args = getArguments();
            boolean workforce = args != null && args.getBoolean(ARG_IS_WORKFORCE, false);
            empty.setText(workforce
                    ? "Choose an employee to view their details."
                    : "Choose a supplier, block, or task to view its details.");
            if (workforce) empty.setBackgroundResource(R.drawable.bg_workforce_tablet_pane);
            empty.setSingleLine(true);
            empty.setTextSize(15.5f);
            empty.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD));
            empty.setTextColor(0xFF59544C);
            empty.setTextSize(18);
            return empty;
        }
        private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    }

    private void setFarmTabLabelColor(TabLayout.Tab tab, boolean selected) {
        View customView = tab == null ? null : tab.getCustomView();
        if (customView instanceof TextView) {
            ((TextView) customView).setTextColor(selected ? Color.WHITE : 0xFF59544C);
        }
    }

    private void updateFabForTab(int position) {
        if (position >= visibleTabs.size()) {
            fabAdd.hide();
            return;
        }

        TabItem tabItem = visibleTabs.get(position);

        // Clear any existing click listeners
        fabAdd.setOnClickListener(null);

        // Set FAB based on tab type
        if (tabItem.type == TabType.BLOCKS && com.afrinuts.farmos.utils.AccessMap.canUseFab("ADD_BLOCK", sessionManager.getUserRole(), sessionManager.getBusinessRoles())) {
            fabAdd.setImageResource(R.drawable.ic_add);
            fabAdd.setOnClickListener(v -> {
                Fragment fragment = pagerAdapter.getFragment(position);
                if (fragment instanceof BlocksFragment) {
                    ((BlocksFragment) fragment).showAddBlockDialog();
                } else {
                    Toast.makeText(this, "Error: Fragment not ready", Toast.LENGTH_SHORT).show();
                }
            });
            fabAdd.show();
        }
        else if (tabItem.type == TabType.TASKS && com.afrinuts.farmos.utils.AccessMap.canUseFab("ADD_TASK", sessionManager.getUserRole(), sessionManager.getBusinessRoles())) {
            fabAdd.setImageResource(R.drawable.ic_add);
            fabAdd.setOnClickListener(v -> {
                Fragment fragment = pagerAdapter.getFragment(position);
                if (fragment instanceof TasksFragment) {
                    ((TasksFragment) fragment).showAddTaskDialog();
                } else {
                    Toast.makeText(this, "Error: Fragment not ready", Toast.LENGTH_SHORT).show();
                }
            });
            fabAdd.show();
        }
        else if (tabItem.type == TabType.SUPPLIERS && com.afrinuts.farmos.utils.AccessMap.canUseFab("ADD_SUPPLIER", sessionManager.getUserRole(), sessionManager.getBusinessRoles())) {
            fabAdd.setImageResource(R.drawable.ic_add);
            fabAdd.setOnClickListener(v -> {
                Fragment fragment = pagerAdapter.getFragment(position);
                if (fragment instanceof SuppliersFragment && fragment.isAdded()
                        && fragment.getView() != null) {
                    ((SuppliersFragment) fragment).showAddSupplierDialog();
                }
                else {
                    Toast.makeText(this, "Error: Fragment not ready", Toast.LENGTH_SHORT).show();
                }
            });
            fabAdd.show();
        }
        else {
            fabAdd.hide();
        }
    }

    private void setupFab() {
        if (visibleTabs.isEmpty()) {
            fabAdd.hide();
            return;
        }

        // Set initial state based on first tab
        // Delay to ensure fragment is ready
        viewPager.post(() -> {
            currentPosition = viewPager.getCurrentItem();
            updateFabForTab(currentPosition);
        });
    }

    @Override
    protected boolean checkRoleAccess() {
        return com.afrinuts.farmos.utils.AccessMap.canOpenScreen(
                getClass().getSimpleName(), sessionManager.getUserRole());
    }

    @Override
    protected String getAccessDeniedMessage() {
        return "Farm operations are only accessible to Owners, Managers, CEO, Workers, and Field Officers";
    }

    // Tab types
    private enum TabType {
        BLOCKS, TASKS, WORKERS, WORKFORCE, SUPPLIERS
    }

    // Tab item class
    private static class TabItem {
        String title;
        int iconRes;
        TabType type;

        TabItem(String title, int iconRes, TabType type) {
            this.title = title;
            this.iconRes = iconRes;
            this.type = type;
        }
    }

    // ViewPager Adapter
    private static class FarmPagerAdapter extends FragmentStateAdapter {

        private final List<TabItem> tabs;
        private final BlocksFragment blocksFragment;
        private final TasksFragment tasksFragment;
        private final WorkerDashboardFragment workerFragment;
        private final WorkforceFragment workforceFragment;
        private final SuppliersFragment suppliersFragment; // Add SuppliersFragment

        public FarmPagerAdapter(FarmHubActivity activity, List<TabItem> tabs) {
            super(activity);
            this.tabs = tabs;

            // Create fragments
            this.blocksFragment = new BlocksFragment();
            this.tasksFragment = new TasksFragment();
            this.workerFragment = new WorkerDashboardFragment();
            this.workforceFragment = new WorkforceFragment();
            this.suppliersFragment = new SuppliersFragment(); // Initialize SuppliersFragment
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            TabItem tab = tabs.get(position);
            switch (tab.type) {
                case BLOCKS:
                    return blocksFragment;
                case TASKS:
                    return tasksFragment;
                case WORKERS:
                    return workerFragment;
                case WORKFORCE:
                    return workforceFragment;
                case SUPPLIERS:
                    return suppliersFragment;
                default:
                    return tasksFragment;
            }
        }

        @Override
        public int getItemCount() {
            return tabs.size();
        }

        public Fragment getFragment(int position) {
            TabItem tab = tabs.get(position);
            switch (tab.type) {
                case BLOCKS:
                    return blocksFragment;
                case TASKS:
                    return tasksFragment;
                case WORKERS:
                    return workerFragment;
                case WORKFORCE:
                    return workforceFragment;
                case SUPPLIERS:
                    return suppliersFragment;
                default:
                    return tasksFragment;
            }
        }
    }
}
