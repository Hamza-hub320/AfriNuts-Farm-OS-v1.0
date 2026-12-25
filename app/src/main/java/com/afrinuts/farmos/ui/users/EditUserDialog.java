package com.afrinuts.farmos.ui.users;

import android.app.Dialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.FirebaseManager;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.AuthUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EditUserDialog extends FarmDialogFragment {

    private static final String TAG = "EditUserDialog";
    private static final String ARG_USER_ID = "user_id";

    private AppDatabase database;
    private FirebaseManager firebaseManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    // UI Elements
    private TextInputEditText etName;
    private TextInputEditText etPhone;
    private TextInputEditText etEmail;
    private MaterialAutoCompleteTextView etRole;
    private TextInputEditText etBusinessRoles;
    private com.google.android.material.textfield.TextInputLayout layoutSupervisorArea;
    private MaterialAutoCompleteTextView etSupervisorArea;

    // Profile Fields
    private TextInputEditText etBio;
    private TextInputEditText etCompany;
    private TextInputEditText etTitle;

    // Password fields
    private TextInputEditText etNewPassword;
    private TextInputEditText etConfirmPassword;

    private long userId;
    private UserEntity existingUser;
    private UserEntity.UserRole selectedRole;
    private int selectedPlantLine = 1;
    private java.util.Set<Integer> selectedPlantStages = new java.util.TreeSet<>();
    private android.widget.Button assignmentButton;

    // Custom buttons
    private Button btnCancel;
    private Button btnSave;

    public interface OnUserUpdatedListener {
        void onUserUpdated();
    }

    private OnUserUpdatedListener listener;

    public static EditUserDialog newInstance(long userId) {
        EditUserDialog dialog = new EditUserDialog();
        Bundle args = new Bundle();
        args.putLong(ARG_USER_ID, userId);
        dialog.setArguments(args);
        return dialog;
    }

    public void setOnUserUpdatedListener(OnUserUpdatedListener listener) {
        this.listener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getChildFragmentManager().setFragmentResultListener(PlantAssignmentDialog.RESULT, this, (key, result) -> {
            selectedPlantLine = result.getInt("line", 1);
            java.util.ArrayList<Integer> stages = result.getIntegerArrayList("stages");
            selectedPlantStages = stages == null ? new java.util.TreeSet<>() : new java.util.TreeSet<>(stages);
            updateAssignmentButton();
        });
        database = AppDatabase.getInstance(requireContext());
        firebaseManager = FirebaseManager.getInstance();

        if (getArguments() != null) {
            userId = getArguments().getLong(ARG_USER_ID);
        }

        // Load user data
        executor.execute(() -> {
            existingUser = database.userDao().getUserById(userId);
            if (existingUser != null) {
                selectedRole = existingUser.getRole();
                requireActivity().runOnUiThread(() -> {
                    populateFields();
                });
            }
        });
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_edit_user, null);

        initViews(view);
        setupRoleDropdown();

        // Find custom buttons from layout
        btnCancel = view.findViewById(R.id.btnCancel);
        btnSave = view.findViewById(R.id.btnSave);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("")
                .setView(view)
                .setCancelable(false);

        AlertDialog dialog = builder.create();

        dialog.setOnShowListener(dialogInterface -> {
            btnSave.setOnClickListener(v -> saveUser());
            btnCancel.setOnClickListener(v -> dismiss());
        });

        return dialog;
    }

    private void initViews(View view) {
        etName = view.findViewById(R.id.etName);
        etPhone = view.findViewById(R.id.etPhone);
        etEmail = view.findViewById(R.id.etEmail);
        etRole = view.findViewById(R.id.etRole);
        etBusinessRoles = view.findViewById(R.id.etBusinessRoles);
        layoutSupervisorArea = view.findViewById(R.id.layoutSupervisorArea);
        etSupervisorArea = view.findViewById(R.id.etSupervisorArea);
        etSupervisorArea.setAdapter(new android.widget.ArrayAdapter<>(requireContext(), android.R.layout.simple_list_item_1,
                new String[]{"Not set", "Field", "NDC"}));
        etSupervisorArea.setOnItemClickListener((parent, itemView, position, id) -> syncSupervisorAreaBusinessRole());
        assignmentButton = view.findViewById(R.id.btnPlantAssignment);
        assignmentButton.setOnClickListener(v -> choosePlantStage());

        // Profile Fields
        etBio = view.findViewById(R.id.etBio);
        etCompany = view.findViewById(R.id.etCompany);
        etTitle = view.findViewById(R.id.etTitle);

        etNewPassword = view.findViewById(R.id.etNewPassword);
        etConfirmPassword = view.findViewById(R.id.etConfirmPassword);
    }

    private void setupRoleDropdown() {
        List<RoleItem> roleItems = new ArrayList<>();
        roleItems.add(new RoleItem(
                UserEntity.UserRole.OWNER,
                "Owner",
                R.drawable.ic_star
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.CEO,
                "CEO",
                R.drawable.ic_person_add
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.COMPLIANCE_OFFICER,
                "Compliance Officer",
                R.drawable.ic_shield
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.MANAGER,
                "Manager",
                R.drawable.ic_assignment
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.SUPERVISOR,
                "Supervisor",
                R.drawable.ic_assignment
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.QC_OFFICER,
                "QC Officer",
                R.drawable.ic_assignment
        ));
        roleItems.add(new RoleItem(UserEntity.UserRole.OPERATOR, "Operator", R.drawable.ic_factory));
        roleItems.add(new RoleItem(UserEntity.UserRole.FORKLIFT_OPERATOR, "Forklift Operator", R.drawable.ic_factory));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.FIELD_OFFICER,
                "Field Officer",
                R.drawable.ic_farmer
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.WORKER,
                "Worker",
                R.drawable.ic_person
        ));
        roleItems.add(new RoleItem(
                UserEntity.UserRole.INVESTOR,
                "Investor",
                R.drawable.ic_trending_up
        ));

        RoleAdapter adapter = new RoleAdapter(requireContext(), roleItems);
        etRole.setAdapter(adapter);
        android.graphics.drawable.GradientDrawable popup = new android.graphics.drawable.GradientDrawable();
        float density = getResources().getDisplayMetrics().density;
        popup.setColor(0xffffffff);
        popup.setCornerRadius(16 * density);
        popup.setStroke(Math.max(1, Math.round(density)), 0xffe9e1cf);
        etRole.setDropDownBackgroundDrawable(popup);
        etRole.setDropDownVerticalOffset(Math.round(4 * density));

        // Set current role
        if (existingUser != null) {
            String currentRoleDisplay = existingUser.getRole().getDisplayName();
            for (RoleItem item : roleItems) {
                if (item.getDisplayName().equals(currentRoleDisplay)) {
                    etRole.setText(item.getDisplayName(), false);
                    selectedRole = item.getRole();
                    break;
                }
            }
        }

        etRole.setOnItemClickListener((parent, view, position, id) -> {
            RoleItem selectedItem = (RoleItem) parent.getItemAtPosition(position);
            selectedRole = selectedItem.getRole();
            etRole.setText(selectedItem.getDisplayName(), false);
            updateSupervisorAreaVisibility();
            updateAssignmentButton();
        });
    }

    private void choosePlantStage() {
        PlantAssignmentDialog.show(getChildFragmentManager(), selectedPlantLine, selectedPlantStages);
    }
    private void updateSupervisorAreaVisibility() {
        if (layoutSupervisorArea == null) return;
        boolean supervisor = selectedRole == UserEntity.UserRole.SUPERVISOR;
        layoutSupervisorArea.setVisibility(supervisor ? View.VISIBLE : View.GONE);
        if (supervisor && etSupervisorArea.getText().length() == 0) {
            List<String> roles = parseBusinessRoles(String.valueOf(etBusinessRoles.getText()));
            etSupervisorArea.setText(roles.contains("FIELD_SUPERVISOR") ? "Field"
                    : roles.contains("NDC_SUPERVISOR") ? "NDC" : "Not set", false);
        }
        syncSupervisorAreaBusinessRole();
    }

    private void syncSupervisorAreaBusinessRole() {
        if (etBusinessRoles == null || etSupervisorArea == null) return;
        List<String> roles = parseBusinessRoles(String.valueOf(etBusinessRoles.getText()));
        roles.remove("FIELD_SUPERVISOR");
        roles.remove("NDC_SUPERVISOR");
        if (selectedRole == UserEntity.UserRole.SUPERVISOR) {
            String area = String.valueOf(etSupervisorArea.getText()).trim();
            if ("Field".equals(area)) roles.add("FIELD_SUPERVISOR");
            if ("NDC".equals(area)) roles.add("NDC_SUPERVISOR");
        }
        String normalized = TextUtils.join(",", roles);
        if (!normalized.equals(String.valueOf(etBusinessRoles.getText()))) etBusinessRoles.setText(normalized);
    }

    private List<String> parseBusinessRoles(String value) {
        List<String> roles = new ArrayList<>();
        if (value == null) return roles;
        for (String part : value.split(",")) {
            String role = part.trim().toUpperCase(java.util.Locale.ROOT).replaceAll("[ -]+", "_");
            if (!role.isEmpty() && !roles.contains(role)) roles.add(role);
        }
        return roles;
    }
    private void updateAssignmentButton() {
        if (assignmentButton == null) return;
        assignmentButton.setVisibility(selectedRole == UserEntity.UserRole.OPERATOR ? View.VISIBLE : View.GONE);
        com.afrinuts.farmos.data.local.entity.UserEntity display = new com.afrinuts.farmos.data.local.entity.UserEntity("", UserEntity.UserRole.OPERATOR, "", "", "");
        com.afrinuts.farmos.utils.PlantAssignment.set(display, selectedPlantLine, selectedPlantStages);
        assignmentButton.setText(com.afrinuts.farmos.utils.PlantAssignment.label(display));
    }

    private void populateFields() {
        if (existingUser == null) return;

        etName.setText(existingUser.getName());
        etPhone.setText(existingUser.getPhone());
        etEmail.setText(existingUser.getEmail());
        selectedRole = existingUser.getRole();
        selectedPlantLine = com.afrinuts.farmos.utils.PlantAssignment.line(existingUser);
        selectedPlantStages = com.afrinuts.farmos.utils.PlantAssignment.stages(existingUser);
        updateAssignmentButton();
        etRole.setText(selectedRole != null ? selectedRole.getDisplayName() : "", false);

        // Populate profile fields
        etBio.setText(existingUser.getBio());
        etCompany.setText(existingUser.getCompany());
        etTitle.setText(existingUser.getTitle());
        etBusinessRoles.setText(existingUser.getBusinessRoles());
        updateSupervisorAreaVisibility();

        boolean isCurrentUser = isEditingCurrentAccount();
        etNewPassword.setEnabled(isCurrentUser);
        etConfirmPassword.setEnabled(isCurrentUser);
    }

    private boolean isEditingCurrentAccount() {
        com.google.firebase.auth.FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && existingUser != null
                && current.getUid() != null
                && current.getUid().equals(existingUser.getUid());
    }

    private void saveUser() {
        if (existingUser == null) {
            Toast.makeText(getContext(), "User data not loaded", Toast.LENGTH_SHORT).show();
            return;
        }

        // Validate name
        String name = etName.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            etName.setError("Name is required");
            return;
        }

        // Validate phone
        String phone = etPhone.getText().toString().trim();
        if (!AuthUtils.isValidPhone(phone)) {
            etPhone.setError("Invalid phone number");
            return;
        }

        // Validate email
        String email = etEmail.getText().toString().trim();
        if (!AuthUtils.isValidEmail(email)) {
            etEmail.setError("Invalid email address");
            return;
        }

        // Get profile fields
        String bio = etBio.getText().toString().trim();
        String company = etCompany.getText().toString().trim();
        String title = etTitle.getText().toString().trim();
        syncSupervisorAreaBusinessRole();
        List<String> businessRoles = parseBusinessRoles(String.valueOf(etBusinessRoles.getText()));
        java.util.Set<String> allowedBusinessRoles = new java.util.HashSet<>(java.util.Arrays.asList(
                "CFO", "COO", "NDC_MANAGER", "FARM_DIRECTOR", "COMMERCIAL_DIRECTOR", "CTO",
                "COMPLIANCE_OFFICER", "OWNER", "CEO", "FIELD_SUPERVISOR", "NDC_SUPERVISOR"));
        for (String businessRole : businessRoles) {
            if (!allowedBusinessRoles.contains(businessRole)) {
                etBusinessRoles.setError("Unknown business role: " + businessRole);
                return;
            }
            if (("FIELD_SUPERVISOR".equals(businessRole) || "NDC_SUPERVISOR".equals(businessRole))
                    && selectedRole != UserEntity.UserRole.SUPERVISOR) {
                etBusinessRoles.setError("Supervisor area roles require the Supervisor login role");
                return;
            }
        }
        if (businessRoles.contains("FIELD_SUPERVISOR") && businessRoles.contains("NDC_SUPERVISOR")) {
            etBusinessRoles.setError("Choose one supervisor area");
            return;
        }

        // Handle password change
        String newPassword = etNewPassword.getText().toString().trim();
        String confirmPassword = etConfirmPassword.getText().toString().trim();

        if ((!TextUtils.isEmpty(newPassword) || !TextUtils.isEmpty(confirmPassword))
                && !isEditingCurrentAccount()) {
            etNewPassword.setError("Only your own account password can be changed here");
            return;
        }

        if (!TextUtils.isEmpty(newPassword) || !TextUtils.isEmpty(confirmPassword)) {
            if (newPassword.length() < 6) {
                etNewPassword.setError("Password must be at least 6 characters");
                return;
            }
            if (!newPassword.equals(confirmPassword)) {
                etConfirmPassword.setError("Passwords do not match");
                return;
            }
        }

        btnSave.setEnabled(false);
        btnSave.setText("Saving...");

        // Update user object
        existingUser.setName(name);
        existingUser.setPhone(phone);
        existingUser.setEmail(email);
        existingUser.setRole(selectedRole);
        existingUser.setBusinessRoles(TextUtils.join(",", businessRoles));
        if (selectedRole == UserEntity.UserRole.OPERATOR) com.afrinuts.farmos.utils.PlantAssignment.set(existingUser, selectedPlantLine, selectedPlantStages);
        else com.afrinuts.farmos.utils.PlantAssignment.clear(existingUser);

        // Set profile fields
        existingUser.setBio(bio.isEmpty() ? null : bio);
        existingUser.setCompany(company.isEmpty() ? null : company);
        existingUser.setTitle(title.isEmpty() ? null : title);

        existingUser.setUpdatedAt(System.currentTimeMillis());
        existingUser.setLastUpdatedAt(System.currentTimeMillis());

        if (!TextUtils.isEmpty(newPassword)) {
            com.google.firebase.auth.FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
            if (current == null) {
                btnSave.setEnabled(true);
                btnSave.setText("Save changes");
                Toast.makeText(getContext(), "Sign in again to change your password", Toast.LENGTH_LONG).show();
                return;
            }
            current.updatePassword(newPassword)
                    .addOnSuccessListener(unused -> {
                        existingUser.setPasswordHash(AuthUtils.hash(newPassword));
                        existingUser.setPasswordChangedAt(System.currentTimeMillis());
                        persistUserUpdate();
                    })
                    .addOnFailureListener(error -> {
                        btnSave.setEnabled(true);
                        btnSave.setText("Save changes");
                        Toast.makeText(getContext(), "Failed to update password: " + error.getMessage(), Toast.LENGTH_LONG).show();
                    });
        } else {
            persistUserUpdate();
        }
    }

    private void persistUserUpdate() {
        executor.execute(() -> {
            try {
                // Update local database
                existingUser.setUpdatedAt(System.currentTimeMillis());
                database.userDao().update(existingUser);
                Log.d(TAG, "✅ User updated in local database");

                // Report success only after Firestore confirms the merged profile write.
                updateUserInFirestore(existingUser)
                        .addOnSuccessListener(unused -> requireActivity().runOnUiThread(() -> {
                            btnSave.setEnabled(true);
                            btnSave.setText("Save changes");

                            Toast.makeText(getContext(), "User updated successfully!", Toast.LENGTH_SHORT).show();
                            if (listener != null) {
                                listener.onUserUpdated();
                            }
                            dismiss();
                        }))
                        .addOnFailureListener(error -> requireActivity().runOnUiThread(() -> {
                            btnSave.setEnabled(true);
                            btnSave.setText("Save changes");
                            Toast.makeText(getContext(), "User updated on this device but NOT saved — "
                                    + error.getMessage(), Toast.LENGTH_LONG).show();
                        }));
            } catch (Exception e) {
                Log.e(TAG, "❌ Error saving user", e);
                requireActivity().runOnUiThread(() -> {
                    btnSave.setEnabled(true);
                    btnSave.setText("Save changes");
                    Toast.makeText(getContext(), "Error saving user: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private Task<Void> updateUserInFirestore(UserEntity user) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        Map<String, Object> userMap = new HashMap<>();

        // Core fields
        userMap.put("name", user.getName());
        userMap.put("role", user.getRole().name());
        userMap.put("businessRoles", user.getBusinessRolesList());
        if (user.getRole() == UserEntity.UserRole.OPERATOR) userMap.putAll(com.afrinuts.farmos.utils.PlantAssignment.fields(user));
        else { userMap.put("plantStage", null); userMap.put("plantLine", null); userMap.put("plantStages", null); }
        userMap.put("phone", user.getPhone());
        userMap.put("email", user.getEmail());

        // Profile fields
        if (user.getBio() != null) userMap.put("bio", user.getBio());
        if (user.getCompany() != null) userMap.put("company", user.getCompany());
        if (user.getTitle() != null) userMap.put("title", user.getTitle());

        // Account status fields
        userMap.put("lastUpdatedAt", user.getLastUpdatedAt());
        userMap.put("updatedAt", System.currentTimeMillis());

        // If password changed, update the hash and timestamp
        if (user.getPasswordHash() != null) {
            userMap.put("passwordChangedAt", user.getPasswordChangedAt());
        }

        Log.d(TAG, "📤 Updating Firestore with fields: " + userMap.keySet());

        // Use set() with merge to add new fields without overwriting existing ones
        return db.collection("users")
                .document(user.getUid())
                .set(userMap, SetOptions.merge());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}
