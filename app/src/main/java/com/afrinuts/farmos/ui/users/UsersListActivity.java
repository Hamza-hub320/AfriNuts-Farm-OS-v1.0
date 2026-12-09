package com.afrinuts.farmos.ui.users;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.ui.BaseActivity;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import android.graphics.drawable.GradientDrawable;

import java.util.ArrayList;
import java.util.List;

public class UsersListActivity extends BaseActivity implements UserDetailFragment.Listener {   // ← BaseActivity, not BaseHubActivity
    public static final String EXTRA_OPEN_USER_ID = "open_user_id";

    private RecyclerView recyclerView;
    private RecyclerView.Adapter<?> adapter;
    private ProgressBar progressBar;
    private LinearLayout emptyView;
    private ChipGroup filterChipGroup;
    private FrameLayout detailContentContainer;
    private TextView detailEmptyState;
    private boolean tablet;
    private boolean keepDetailEmptyAfterDelete;
    private boolean hasPendingOpenUserId;
    private long pendingOpenUserId = -1;
    private long selectedUserId = -1;

    private AppDatabase database;
    private long farmId = 1L;
    private List<UserEntity> allUsers = new ArrayList<>();
    private List<UserEntity> filteredUsers = new ArrayList<>();

    private String currentFilter = "ALL"; // ALL, OWNERS, CEO, MANAGERS, COMPLIANCE, SUPERVISORS, QC_OFFICERS, FIELD_OFFICERS, INVESTORS

    @Override
    protected boolean checkRoleAccess() {
        return com.afrinuts.farmos.utils.AccessMap.canOpenScreen(
                getClass().getSimpleName(), sessionManager.getUserRole());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_users_list);   // ← set layout here

        database = AppDatabase.getInstance(this);

        setupToolbar();
        initViews();
        setupFilters();
        setupFab();
        if (tablet && getIntent().hasExtra(EXTRA_OPEN_USER_ID)) {
            pendingOpenUserId = getIntent().getLongExtra(EXTRA_OPEN_USER_ID, -1);
            hasPendingOpenUserId = true;
        }
        loadData();
    }

    private void setupToolbar() {
        ImageButton back = findViewById(R.id.toolbarBack);
        if (back != null) back.setOnClickListener(v -> finish());
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void initViews() {
        recyclerView = findViewById(R.id.recyclerView);
        progressBar = findViewById(R.id.progressBar);
        emptyView = findViewById(R.id.emptyView);
        filterChipGroup = findViewById(R.id.filterChipGroup);
        detailContentContainer = findViewById(R.id.detailContentContainer);
        detailEmptyState = findViewById(R.id.detailEmptyState);
        tablet = getResources().getConfiguration().screenWidthDp >= 600;

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
    }

    private void setupFilters() {
        Chip chipAll = findViewById(R.id.chipAll);
        Chip chipOwners = findViewById(R.id.chipOwners);
        Chip chipCeo = findViewById(R.id.chipCeo);
        Chip chipManagers = findViewById(R.id.chipManagers);
        Chip chipCompliance = findViewById(R.id.chipCompliance);
        Chip chipSupervisors = findViewById(R.id.chipSupervisors);
        Chip chipQcOfficers = findViewById(R.id.chipQcOfficers);
        Chip chipFieldOfficers = findViewById(R.id.chipFieldOfficers);
        Chip chipInvestors = findViewById(R.id.chipInvestors);

        chipAll.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "ALL";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipOwners.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "OWNERS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipCeo.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "CEO";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipManagers.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "MANAGERS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipCompliance.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "COMPLIANCE";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipSupervisors.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "SUPERVISORS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipQcOfficers.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "QC_OFFICERS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipFieldOfficers.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "FIELD_OFFICERS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        chipInvestors.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                currentFilter = "INVESTORS";
                keepDetailEmptyAfterDelete = false;
                applyFilter();
            }
        });

        Chip[] chips = {chipAll, chipOwners, chipCeo, chipManagers, chipCompliance,
                chipSupervisors, chipQcOfficers, chipFieldOfficers, chipInvestors};
        int[][] checkedStates = {new int[]{android.R.attr.state_checked}, new int[]{}};
        ColorStateList backgrounds = new ColorStateList(checkedStates, new int[]{0xFF0E6B3C, 0xFFF3EAD8});
        ColorStateList textColors = new ColorStateList(checkedStates, new int[]{0xFFFFFFFF, 0xFF59544C});
        float density = getResources().getDisplayMetrics().density;
        for (Chip chip : chips) {
            chip.setChipBackgroundColor(backgrounds);
            chip.setTextColor(textColors);
            chip.setChipStrokeColor(ColorStateList.valueOf(0xFFE9E1CF));
            chip.setChipStrokeWidth(density);
            chip.setChipCornerRadius(999 * density);
            chip.setEnsureMinTouchTargetSize(false);
        }
    }

    private void setupFab() {
        FloatingActionButton fab = findViewById(R.id.fabAddUser);
        if (fab == null) return;
        fab.setOnClickListener(v -> {
            AddUserDialog dialog = AddUserDialog.newInstance();
            dialog.setOnUserAddedListener(() -> {
                loadData();
            });
            dialog.show(getSupportFragmentManager(), "AddUserDialog");
        });
    }

    private void loadData() {
        showLoading(true);

        new Thread(() -> {
            allUsers = database.userDao().getAllUsers();

            runOnUiThread(() -> {
                showLoading(false);

                if (tablet && hasPendingOpenUserId) {
                    hasPendingOpenUserId = false;
                    boolean requestedUserExists = false;
                    for (UserEntity user : allUsers) {
                        if (user.getLocalId() == pendingOpenUserId) {
                            requestedUserExists = true;
                            break;
                        }
                    }
                    selectedUserId = requestedUserExists ? pendingOpenUserId : -1;
                    keepDetailEmptyAfterDelete = !requestedUserExists;
                }

                if (allUsers.isEmpty()) {
                    showEmpty(true);
                    if (tablet) {
                        selectedUserId = -1;
                        showDetailEmptyState();
                    }
                } else {
                    showEmpty(false);
                    applyFilter();
                }
            });
        }).start();
    }

    private void applyFilter() {
        filteredUsers.clear();

        for (UserEntity user : allUsers) {
            switch (currentFilter) {
                case "ALL":
                    filteredUsers.add(user);
                    break;
                case "OWNERS":
                    if (user.getRole() == UserEntity.UserRole.OWNER) {
                        filteredUsers.add(user);
                    }
                    break;
                case "CEO":
                    if (user.getRole() == UserEntity.UserRole.CEO) {
                        filteredUsers.add(user);
                    }
                    break;
                case "MANAGERS":
                    if (user.getRole() == UserEntity.UserRole.MANAGER) {
                        filteredUsers.add(user);
                    }
                    break;
                case "COMPLIANCE":
                    if (user.getRole() == UserEntity.UserRole.COMPLIANCE_OFFICER) {
                        filteredUsers.add(user);
                    }
                    break;
                case "SUPERVISORS":
                    if (user.getRole() == UserEntity.UserRole.SUPERVISOR) {
                        filteredUsers.add(user);
                    }
                    break;
                case "QC_OFFICERS":
                    if (user.getRole() == UserEntity.UserRole.QC_OFFICER) {
                        filteredUsers.add(user);
                    }
                    break;
                case "FIELD_OFFICERS":
                    if (user.getRole() == UserEntity.UserRole.FIELD_OFFICER) {
                        filteredUsers.add(user);
                    }
                    break;
                case "INVESTORS":
                    if (user.getRole() == UserEntity.UserRole.INVESTOR) {
                        filteredUsers.add(user);
                    }
                    break;
            }
        }

        boolean selectionVisible = false;
        for (UserEntity user : filteredUsers) {
            if (user.getLocalId() == selectedUserId) {
                selectionVisible = true;
                break;
            }
        }
        if (tablet && !selectionVisible) {
            selectedUserId = keepDetailEmptyAfterDelete || filteredUsers.isEmpty()
                    ? -1 : filteredUsers.get(0).getLocalId();
        }

        adapter = new UserRowAdapter(filteredUsers, user -> {
            if (tablet) {
                selectUser(user);
            } else {
                Intent intent = new Intent(UsersListActivity.this, UserDetailActivity.class);
                intent.putExtra(UserDetailActivity.EXTRA_USER_ID, user.getLocalId());
                startActivity(intent);
            }
        });
        ((UserRowAdapter) adapter).setSelectedUserId(tablet ? selectedUserId : -1);

        recyclerView.setAdapter(adapter);
        if (tablet) {
            UserEntity selected = findUser(selectedUserId);
            if (selected == null) showDetailEmptyState();
            else showUserDetail(selected);
        }
    }

    private UserEntity findUser(long id) {
        for (UserEntity user : filteredUsers) {
            if (user.getLocalId() == id) return user;
        }
        return null;
    }

    private void selectUser(UserEntity user) {
        keepDetailEmptyAfterDelete = false;
        selectedUserId = user.getLocalId();
        ((UserRowAdapter) adapter).setSelectedUserId(selectedUserId);
        showUserDetail(user);
    }

    private void showUserDetail(UserEntity user) {
        if (detailContentContainer == null || detailEmptyState == null) return;
        detailEmptyState.setVisibility(View.GONE);
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if (current instanceof UserDetailFragment
                && ((UserDetailFragment) current).getUserId() == user.getLocalId()) return;
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.detailContentContainer, UserDetailFragment.newInstance(user.getLocalId()), "user-detail")
                .commit();
    }

    private void showDetailEmptyState() {
        if (detailContentContainer == null || detailEmptyState == null) return;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.detailContentContainer);
        if (current != null) getSupportFragmentManager().beginTransaction().remove(current).commit();
        detailEmptyState.setText("Choose a user to view their details.");
        detailEmptyState.setVisibility(View.VISIBLE);
    }

    private static class UserRowAdapter extends RecyclerView.Adapter<UserRowAdapter.UserRowHolder> {
        private final List<UserEntity> users;
        private final UserAdapter.OnUserClickListener listener;
        private long selectedUserId = -1;

        UserRowAdapter(List<UserEntity> users, UserAdapter.OnUserClickListener listener) {
            this.users = users;
            this.listener = listener;
        }

        void setSelectedUserId(long userId) {
            selectedUserId = userId;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public UserRowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new UserRowHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_user, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull UserRowHolder holder, int position) {
            UserEntity user = users.get(position);
            holder.initials.setText(user.getInitials());
            int[] fills = {0xFFE3F0E7, 0xFFF3EAD8, 0xFFEFEAE0};
            int[] inks = {0xFF0A5530, 0xFF7A5F22, 0xFF6F6A61};
            int tintIndex = position % fills.length;
            GradientDrawable avatar = new GradientDrawable();
            avatar.setShape(GradientDrawable.OVAL);
            avatar.setColor(fills[tintIndex]);
            holder.initials.setBackground(avatar);
            holder.initials.setTextColor(inks[tintIndex]);

            holder.name.setText(user.getName());
            boolean tablet = holder.itemView.getResources().getConfiguration().screenWidthDp >= 600;
            String subtitle = user.getDisplayRole();
            String title = user.getTitle();
            if (tablet && title != null && !title.trim().isEmpty()
                    && !title.trim().equalsIgnoreCase(subtitle)) {
                subtitle += (user.getRole() == UserEntity.UserRole.OWNER ? " / " : " · ") + title.trim();
            }
            holder.role.setText(subtitle);
            holder.roleIcon.setImageResource(roleIcon(user.getRole()));
            holder.roleIcon.setColorFilter(0xFF8A857B);
            holder.status.setImageResource(user.isActive() ? R.drawable.ic_check_circle : R.drawable.ic_cancel);
            holder.status.setColorFilter(user.isActive() ? 0xFF0E6B3C : 0xFFB9B2A2);
            holder.status.setContentDescription(user.isActive() ? "Active" : "Inactive");
            holder.card.setOnClickListener(v -> listener.onUserClick(user));
            boolean selected = tablet && user.getLocalId() == selectedUserId;
            holder.card.setCardBackgroundColor(tablet
                    ? selected ? 0xFFE3F0E7 : android.graphics.Color.TRANSPARENT
                    : android.graphics.Color.WHITE);
            if (holder.activeLabel != null) {
                holder.activeLabel.setText(user.isActive() ? "Active" : "Inactive");
                holder.activeLabel.setVisibility(View.VISIBLE);
                holder.status.setVisibility(View.GONE);
                holder.initials.setVisibility(View.GONE);
                holder.roleIcon.setVisibility(View.GONE);
            }
            if (holder.divider != null) {
                holder.divider.setVisibility(!selected && position < users.size() - 1 ? View.VISIBLE : View.GONE);
            }
        }

        private static int roleIcon(UserEntity.UserRole role) {
            if (role == null) return R.drawable.ic_person;
            switch (role) {
                case OWNER: return R.drawable.ic_star;
                case CEO: return R.drawable.ic_farm;
                case COMPLIANCE_OFFICER: return R.drawable.ic_nav_shield_check;
                case MANAGER: return R.drawable.ic_assignment;
                case SUPERVISOR: return R.drawable.ic_people;
                case QC_OFFICER: return R.drawable.ic_quality;
                case FIELD_OFFICER: return R.drawable.ic_nav_sprout;
                case INVESTOR: return R.drawable.ic_trending_up;
                case WORKER:
                default: return R.drawable.ic_person;
            }
        }

        @Override
        public int getItemCount() { return users.size(); }

        static class UserRowHolder extends RecyclerView.ViewHolder {
            final CardView card;
            final TextView initials;
            final TextView name;
            final TextView role;
            final ImageView roleIcon;
            final ImageView status;
            final TextView activeLabel;
            final View divider;

            UserRowHolder(@NonNull View itemView) {
                super(itemView);
                card = (CardView) itemView;
                initials = itemView.findViewById(R.id.userInitials);
                name = itemView.findViewById(R.id.userName);
                role = itemView.findViewById(R.id.userRole);
                roleIcon = itemView.findViewById(R.id.roleIcon);
                status = itemView.findViewById(R.id.userStatus);
                activeLabel = itemView.findViewById(R.id.userActiveLabel);
                divider = itemView.findViewById(R.id.userRowDivider);
            }
        }
    }

    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(View.GONE);
    }

    private void showEmpty(boolean show) {
        emptyView.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
        progressBar.setVisibility(View.GONE);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }

    @Override public void onUserChanged(long userId) {
        selectedUserId = userId;
        loadData();
    }

    @Override public void onUserDeleted(long userId) {
        selectedUserId = -1;
        keepDetailEmptyAfterDelete = true;
        loadData();
    }
}
