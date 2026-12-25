package com.afrinuts.farmos.ui.users;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.EmployeeEntity;
import com.afrinuts.farmos.data.local.entity.FarmEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.afrinuts.farmos.data.remote.FirebaseManager;
import com.afrinuts.farmos.ui.farm.FarmDialogFragment;
import com.afrinuts.farmos.utils.AuthUtils;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.android.gms.tasks.Task;

import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AddUserDialog extends FarmDialogFragment {

    private static final String TAG = "AddUserDialog";
    private AppDatabase database;
    private FirebaseManager firebaseManager;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    // UI Elements
    private TextInputEditText etName;
    private TextInputEditText etPhone;
    private TextInputEditText etEmail;
    private MaterialAutoCompleteTextView etRole;
    private LinearLayout layoutInvestorTier;
    private LinearLayout layoutEmail;
    private MaterialAutoCompleteTextView etInvestorTier;
    private MaterialButtonToggleGroup toggleAuthMethod;
    private LinearLayout layoutPassword;
    private TextInputEditText etPassword;
    private LinearLayout layoutPin;
    private TextInputEditText etPin;
    private TextInputEditText etConfirmPin;
    private TextInputEditText etBusinessRoles;
    private TextView tvBusinessRolesWarning;
    private com.google.android.material.textfield.TextInputLayout layoutSupervisorArea;
    private MaterialAutoCompleteTextView etSupervisorArea;
    private TextInputLayout layoutEmployee;
    private MaterialAutoCompleteTextView etEmployee;
    private final List<EmployeeEntity> employeeOptions = new ArrayList<>();
    private String selectedEmployeeId = "";
    private static final String NO_EMPLOYEE_RECORD = "No employee record";

    private static final Set<String> KNOWN_BUSINESS_ROLES = new HashSet<>(java.util.Arrays.asList(
            "CFO", "COO", "NDC_MANAGER", "FARM_DIRECTOR", "COMMERCIAL_DIRECTOR", "CTO",
            "COMPLIANCE_OFFICER", "OWNER", "CEO", "FIELD_SUPERVISOR", "NDC_SUPERVISOR"
    ));

    // ✅ New Profile Fields
    private TextInputEditText etBio;
    private TextInputEditText etCompany;
    private TextInputEditText etTitle;

    private long farmId;

    private UserEntity.UserRole selectedRole = UserEntity.UserRole.WORKER;
    private String selectedInvestorTier = "NDA_SIGNED";
    private int selectedPlantLine = 1;
    private java.util.Set<Integer> selectedPlantStages = new java.util.TreeSet<>();
    private android.widget.Button assignmentButton;
    private UserEntity.AuthMethod selectedAuthMethod = UserEntity.AuthMethod.PIN;

    // Custom buttons
    private Button btnCancel;
    private Button btnSave;

    public interface OnUserAddedListener {
        void onUserAdded();
    }

    private OnUserAddedListener listener;

    public static AddUserDialog newInstance() {
        return new AddUserDialog();
    }

    public static AddUserDialog newInstance(long farmId) {
        AddUserDialog dialog = new AddUserDialog();
        Bundle args = new Bundle();
        args.putLong("farm_id", farmId);
        dialog.setArguments(args);
        return dialog;
    }

    public void setOnUserAddedListener(OnUserAddedListener listener) {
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
            farmId = getArguments().getLong("farm_id", 1);
        } else {
            farmId = 1;
        }
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(getContext()).inflate(R.layout.dialog_add_user, null);

        initViews(view);
        setupRoleDropdown();
        setupInvestorTierDropdown();
        setupEmployeePicker();
        setupAuthMethodToggle();

        // Find custom buttons from layout
        btnCancel = view.findViewById(R.id.btnCancel);
        btnSave = view.findViewById(R.id.btnSave);

        // Create dialog without default buttons
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("")
                .setView(view)
                .setCancelable(false);

        AlertDialog dialog = builder.create();

        // Set custom button click listeners after dialog is created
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
        assignmentButton = view.findViewById(R.id.btnPlantAssignment);
        assignmentButton.setOnClickListener(v -> choosePlantStage());
        layoutInvestorTier = view.findViewById(R.id.layoutInvestorTier);
        layoutEmail = view.findViewById(R.id.layoutEmail);
        etInvestorTier = view.findViewById(R.id.etInvestorTier);
        toggleAuthMethod = view.findViewById(R.id.toggleAuthMethod);
        layoutPassword = view.findViewById(R.id.layoutPassword);
        etPassword = view.findViewById(R.id.etPassword);
        layoutPin = view.findViewById(R.id.layoutPin);
        etPin = view.findViewById(R.id.etPin);
        etConfirmPin = view.findViewById(R.id.etConfirmPin);
        etBusinessRoles = view.findViewById(R.id.etBusinessRoles);
        tvBusinessRolesWarning = view.findViewById(R.id.tvBusinessRolesWarning);
        layoutSupervisorArea = view.findViewById(R.id.layoutSupervisorArea);
        etSupervisorArea = view.findViewById(R.id.etSupervisorArea);
        etSupervisorArea.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_list_item_1,
                new String[]{"Not set", "Field", "NDC"}));
        etSupervisorArea.setText("Not set", false);
        etSupervisorArea.setOnItemClickListener((parent, itemView, position, id) -> syncSupervisorAreaBusinessRole());
        etBusinessRoles.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        layoutEmployee = view.findViewById(R.id.layoutEmployee);
        etEmployee = view.findViewById(R.id.etEmployee);
        etBusinessRoles.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                List<String> unknownRoles = new ArrayList<>();
                for (String businessRole : parseBusinessRoles(s == null ? "" : s.toString())) {
                    if (!KNOWN_BUSINESS_ROLES.contains(businessRole)) unknownRoles.add(businessRole);
                }
                if (unknownRoles.isEmpty()) {
                    tvBusinessRolesWarning.setVisibility(View.GONE);
                } else {
                    tvBusinessRolesWarning.setText("Unknown role(s): " + TextUtils.join(", ", unknownRoles)
                            + " — these roles cannot be saved.");
                    tvBusinessRolesWarning.setVisibility(View.VISIBLE);
                }
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        // ✅ New Profile Fields
        etBio = view.findViewById(R.id.etBio);
        etCompany = view.findViewById(R.id.etCompany);
        etTitle = view.findViewById(R.id.etTitle);

        // Default to PIN for workers
        toggleAuthMethod.check(R.id.btnPin);
        toggleAuthMethod.post(this::roundAuthMethodToggle);
        layoutPin.setVisibility(View.VISIBLE);
        layoutPassword.setVisibility(View.GONE);
    }

    private void roundAuthMethodToggle() {
        toggleAuthMethod.setBackgroundResource(R.drawable.bg_expense_scope_toggle);
        toggleAuthMethod.setClipToOutline(true);
        float radius = 16f * getResources().getDisplayMetrics().density;
        for (int i = 0; i < toggleAuthMethod.getChildCount(); i++) {
            View child = toggleAuthMethod.getChildAt(i);
            if (child instanceof com.google.android.material.button.MaterialButton) {
                com.google.android.material.button.MaterialButton button =
                        (com.google.android.material.button.MaterialButton) child;
                button.setShapeAppearanceModel(button.getShapeAppearanceModel().toBuilder()
                        .setAllCornerSizes(radius).build());
                button.setInsetTop(0);
                button.setInsetBottom(0);
                button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
                button.setStrokeColor(android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
            }
        }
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

        for (RoleItem item : roleItems) {
            if (item.getRole() == UserEntity.UserRole.WORKER) {
                etRole.setText(item.getDisplayName(), false);
                break;
            }
        }

        etRole.setOnItemClickListener((parent, view, position, id) -> {
            RoleItem selectedItem = (RoleItem) parent.getItemAtPosition(position);
            selectedRole = selectedItem.getRole();
            etRole.setText(selectedItem.getDisplayName(), false);
            updateSupervisorAreaVisibility();
            updateAssignmentButton();

            if (selectedRole == UserEntity.UserRole.WORKER) {
                toggleAuthMethod.findViewById(R.id.btnPin).setVisibility(View.VISIBLE);
                toggleAuthMethod.check(R.id.btnPin);
                layoutPin.setVisibility(View.VISIBLE);
                layoutPassword.setVisibility(View.GONE);
                layoutEmail.setVisibility(View.GONE);
                layoutEmployee.setVisibility(View.GONE);
                selectedAuthMethod = UserEntity.AuthMethod.PIN;
            } else {
                toggleAuthMethod.findViewById(R.id.btnPin).setVisibility(
                        requiresFirebaseWarehouseAccount(selectedRole) ? View.GONE : View.VISIBLE);
                toggleAuthMethod.check(R.id.btnPassword);
                layoutPassword.setVisibility(View.VISIBLE);
                layoutPin.setVisibility(View.GONE);
                layoutEmail.setVisibility(View.VISIBLE);
                layoutEmployee.setVisibility(View.VISIBLE);
                selectedAuthMethod = UserEntity.AuthMethod.PASSWORD;
            }

            layoutInvestorTier.setVisibility(
                    selectedRole == UserEntity.UserRole.INVESTOR ? View.VISIBLE : View.GONE
            );
        });
    }

    private void choosePlantStage() {
        PlantAssignmentDialog.show(getChildFragmentManager(), selectedPlantLine, selectedPlantStages);
    }
    private void updateAssignmentButton() {
        if (assignmentButton == null) return;
        assignmentButton.setVisibility(selectedRole == UserEntity.UserRole.OPERATOR ? View.VISIBLE : View.GONE);
        com.afrinuts.farmos.data.local.entity.UserEntity display = new com.afrinuts.farmos.data.local.entity.UserEntity("", UserEntity.UserRole.OPERATOR, "", "", "");
        com.afrinuts.farmos.utils.PlantAssignment.set(display, selectedPlantLine, selectedPlantStages);
        assignmentButton.setText(com.afrinuts.farmos.utils.PlantAssignment.label(display));
    }

    private void updateSupervisorAreaVisibility() {
        if (layoutSupervisorArea == null) return;
        boolean supervisor = selectedRole == UserEntity.UserRole.SUPERVISOR;
        layoutSupervisorArea.setVisibility(supervisor ? View.VISIBLE : View.GONE);
        if (supervisor && etSupervisorArea.getText() == null) etSupervisorArea.setText("Not set", false);
        syncSupervisorAreaBusinessRole();
    }

    private void syncSupervisorAreaBusinessRole() {
        if (etBusinessRoles == null || etSupervisorArea == null) return;
        List<String> roles = parseBusinessRoles(etBusinessRoles.getText() == null ? "" : etBusinessRoles.getText().toString());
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

    private void setupInvestorTierDropdown() {
        String[] tierCodes = {"PROSPECT", "NDA_SIGNED", "INVESTED"};
        String[] tierLabels = {"Prospect", "NDA Signed", "Invested"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                tierLabels
        );
        etInvestorTier.setAdapter(adapter);
        etInvestorTier.setText(tierLabels[1], false);
        selectedInvestorTier = tierCodes[1];
        etInvestorTier.setOnItemClickListener((parent, view, position, id) -> {
            selectedInvestorTier = tierCodes[position];
        });
    }

    private void setupEmployeePicker() {
        selectedEmployeeId = "";
        etEmployee.setText(NO_EMPLOYEE_RECORD, false);
        etEmployee.setOnItemClickListener((parent, view, position, id) -> {
            selectedEmployeeId = position == 0 || position - 1 >= employeeOptions.size()
                    ? "" : employeeOptions.get(position - 1).getEmployeeId();
        });

        executor.execute(() -> {
            List<EmployeeEntity> activeEmployees = new ArrayList<>();
            try {
                long activeFarmId = farmId;
                FarmEntity farm = database.farmDao().getFirstFarm();
                if (farm != null) activeFarmId = farm.getId();
                List<EmployeeEntity> loaded = database.employeeDao().getActive(activeFarmId);
                if (loaded != null) activeEmployees.addAll(loaded);
            } catch (Exception error) {
                Log.w(TAG, "Could not load employee records for the picker", error);
            }
            List<EmployeeEntity> loadedEmployees = activeEmployees;
            android.app.Activity activity = getActivity();
            if (activity == null || activity.isFinishing()) return;
            activity.runOnUiThread(() -> {
                if (!isAdded()) return;
                employeeOptions.clear();
                employeeOptions.addAll(loadedEmployees);
                List<EmployeeOption> options = new ArrayList<>();
                options.add(new EmployeeOption(NO_EMPLOYEE_RECORD, ""));
                for (EmployeeEntity employee : employeeOptions) {
                    String role = employee.getRole() == null || employee.getRole().trim().isEmpty()
                            ? "No role" : employee.getRole().trim();
                    String workArea = employee.getWorkArea() == null ? "" : employee.getWorkArea().trim();
                    options.add(new EmployeeOption(
                            employee.getName() + " — " + role,
                            employee.getEmployeeId() + " — " + workArea));
                }
                etEmployee.setAdapter(new EmployeeDropdownAdapter(requireContext(), options));
                etEmployee.setText(NO_EMPLOYEE_RECORD, false);
                selectedEmployeeId = "";
            });
        });
    }

    private static boolean requiresFirebaseWarehouseAccount(UserEntity.UserRole role) {
        return role == UserEntity.UserRole.FORKLIFT_OPERATOR || role == UserEntity.UserRole.SUPERVISOR;
    }

    private void setupAuthMethodToggle() {
        toggleAuthMethod.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                if (checkedId == R.id.btnPin) {
                    selectedAuthMethod = UserEntity.AuthMethod.PIN;
                    layoutPin.setVisibility(View.VISIBLE);
                    layoutPassword.setVisibility(View.GONE);
                    layoutEmail.setVisibility(View.GONE);
                    layoutEmployee.setVisibility(View.GONE);
                } else {
                    selectedAuthMethod = UserEntity.AuthMethod.PASSWORD;
                    layoutPassword.setVisibility(View.VISIBLE);
                    layoutPin.setVisibility(View.GONE);
                    layoutEmail.setVisibility(View.VISIBLE);
                    layoutEmployee.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void saveUser() {
        // ✅ REQUIRED FIELDS (Entered by Admin)
        String name = etName.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            etName.setError("Name is required");
            return;
        }

        // Phone is required
        String phone = etPhone.getText().toString().trim();
        if (!AuthUtils.isValidPhone(phone)) {
            etPhone.setError("Invalid phone number");
            return;
        }

        // ✅ OPTIONAL FIELDS (Entered by Admin)
        String bio = etBio.getText().toString().trim();
        String company = etCompany.getText().toString().trim();
        String title = etTitle.getText().toString().trim();

        if (selectedAuthMethod == UserEntity.AuthMethod.PIN && requiresFirebaseWarehouseAccount(selectedRole)) {
            Toast.makeText(getContext(), "Warehouse notifications require an email and password account.", Toast.LENGTH_LONG).show();
            return;
        }
        updateSupervisorAreaVisibility();
        syncSupervisorAreaBusinessRole();
        List<String> selectedRoles = parseBusinessRoles(etBusinessRoles.getText() == null ? "" : etBusinessRoles.getText().toString());
        for (String businessRole : selectedRoles) {
            if (!KNOWN_BUSINESS_ROLES.contains(businessRole)) {
                etBusinessRoles.setError("Unknown business role: " + businessRole);
                return;
            }
            if (("FIELD_SUPERVISOR".equals(businessRole) || "NDC_SUPERVISOR".equals(businessRole))
                    && selectedRole != UserEntity.UserRole.SUPERVISOR) {
                etBusinessRoles.setError("Supervisor area roles require the Supervisor login role");
                return;
            }
        }
        if (selectedRoles.contains("FIELD_SUPERVISOR") && selectedRoles.contains("NDC_SUPERVISOR")) {
            etBusinessRoles.setError("Choose one supervisor area");
            return;
        }
        if (selectedAuthMethod == UserEntity.AuthMethod.PIN) {
            // Validate PIN
            String pin = etPin.getText().toString().trim();
            String confirmPin = etConfirmPin.getText().toString().trim();

            if (!AuthUtils.isValidPin(pin)) {
                etPin.setError("PIN must be 4-6 digits");
                return;
            }

            if (!pin.equals(confirmPin)) {
                etConfirmPin.setError("PINs do not match");
                return;
            }

            // Create PIN user (local only)
            createLocalPinUser(name, phone, pin, bio, company, title);

        } else {
            // Validate email
            String email = etEmail.getText().toString().trim();
            if (!AuthUtils.isValidEmail(email)) {
                etEmail.setError("Invalid email address");
                return;
            }

            // Validate password
            String password = etPassword.getText().toString().trim();
            if (password.length() < 6) {
                etPassword.setError("Password must be at least 6 characters");
                return;
            }

            // Create in Firebase FIRST
            createFirebaseUser(name, phone, email, password, bio, company, title,
                    selectedRoles,
                    selectedEmployeeId == null ? "" : selectedEmployeeId);
        }
    }

    private void createLocalPinUser(String name, String phone, String pin,
                                    String bio, String company, String title) {
        Toast.makeText(getContext(), "Creating PIN user...", Toast.LENGTH_SHORT).show();

        btnSave.setEnabled(false);
        btnSave.setText("Creating...");

        executor.execute(() -> {
            String pinHash = AuthUtils.hash(pin);

            // ✅ Create user with all fields
            UserEntity user = new UserEntity(
                    0, // localId will be auto-generated
                    null, // uid (no Firebase)
                    name,
                    selectedRole,
                    phone,
                    null, // email (no email for PIN users)
                    null, // passwordHash (not used for PIN)
                    pinHash,
                    UserEntity.AuthMethod.PIN,
                    0, // lastLoginAt
                    null, // lastLoginIp
                    null, // lastLoginDevice
                    false, // emailVerified
                    System.currentTimeMillis(), // passwordChangedAt
                    0, // failedLoginAttempts
                    0, // lockedUntil
                    false, // twoFactorEnabled
                    null, // twoFactorSecret
                    System.currentTimeMillis(), // lastUpdatedAt
                    0, // deactivatedAt
                    null, // deactivatedBy
                    null, // deactivationReason (new users are active)
                    bio.isEmpty() ? null : bio,
                    company.isEmpty() ? null : company,
                    title.isEmpty() ? null : title,
                    "UTC", // timezone (default)
                    System.currentTimeMillis(), // createdAt
                    System.currentTimeMillis(), // updatedAt
                    true, // isActive
                    farmId
            );

            long id = database.userDao().insert(user);

            requireActivity().runOnUiThread(() -> {
                btnSave.setEnabled(true);
                btnSave.setText("Create user");

                if (id > 0) {
                    Toast.makeText(getContext(),
                            "PIN user added successfully!", Toast.LENGTH_SHORT).show();
                    if (listener != null) {
                        listener.onUserAdded();
                    }
                    dismiss();
                } else {
                    Toast.makeText(getContext(),
                            "Error adding PIN user", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void createFirebaseUser(String name, String phone, String email, String password,
                                    String bio, String company, String title,
                                    List<String> selectedBusinessRoles, String selectedEmployeeId) {
        Toast.makeText(getContext(), "Creating user in Firebase...", Toast.LENGTH_SHORT).show();

        btnSave.setEnabled(false);
        btnSave.setText("Creating...");

        firebaseManager.signUpWithSecondaryApp(email, password, new FirebaseManager.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser firebaseUser) {
                Log.d(TAG, "Firebase user created: " + firebaseUser.getUid());

                // Now create in local database
                createLocalUser(name, phone, email, password, firebaseUser.getUid(),
                        bio, company, title, selectedBusinessRoles, selectedEmployeeId);
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "Firebase creation failed: " + error);
                requireActivity().runOnUiThread(() -> {
                    btnSave.setEnabled(true);
                    btnSave.setText("Create user");

                    String errorMessage;
                    if (error.contains("email-already-in-use")) {
                        errorMessage = "This email is already registered";
                    } else if (error.contains("invalid-email")) {
                        errorMessage = "Invalid email format";
                    } else if (error.contains("weak-password")) {
                        errorMessage = "Password is too weak";
                    } else {
                        errorMessage = "Firebase error: " + error;
                    }

                    Toast.makeText(getContext(),
                            errorMessage, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void createLocalUser(String name, String phone, String email, String password,
                                 String firebaseUid, String bio, String company, String title,
                                 List<String> selectedBusinessRoles, String selectedEmployeeId) {
        executor.execute(() -> {
            long now = System.currentTimeMillis();

            // ✅ Create user with all fields
            UserEntity user = new UserEntity(
                    0, // localId will be auto-generated
                    firebaseUid,
                    name,
                    selectedRole,
                    phone,
                    email,
                    AuthUtils.hash(password), // passwordHash
                    null, // pinHash
                    UserEntity.AuthMethod.PASSWORD,
                    0, // lastLoginAt
                    null, // lastLoginIp
                    null, // lastLoginDevice
                    false, // emailVerified
                    now, // passwordChangedAt
                    0, // failedLoginAttempts
                    0, // lockedUntil
                    false, // twoFactorEnabled
                    null, // twoFactorSecret
                    now, // lastUpdatedAt
                    0, // deactivatedAt
                    null, // deactivatedBy
                    null, // deactivationReason (new users are active)
                    bio.isEmpty() ? null : bio,
                    company.isEmpty() ? null : company,
                    title.isEmpty() ? null : title,
                    "UTC", // timezone (default)
                    now, // createdAt
                    now, // updatedAt
                    true, // isActive
                    farmId
            );

            user.setEmployeeId(selectedEmployeeId == null ? "" : selectedEmployeeId);
            user.setBusinessRoles(selectedBusinessRoles == null ? "" : TextUtils.join(",", selectedBusinessRoles));
            if (selectedRole == UserEntity.UserRole.OPERATOR) com.afrinuts.farmos.utils.PlantAssignment.set(user, selectedPlantLine, selectedPlantStages);
            else com.afrinuts.farmos.utils.PlantAssignment.clear(user);

            long id = database.userDao().insert(user);
            if (id <= 0) {
                requireActivity().runOnUiThread(() -> {
                    btnSave.setEnabled(true);
                    btnSave.setText("Create user");
                    Toast.makeText(getContext(),
                            "Error adding team member to local database", Toast.LENGTH_LONG).show();
                });
                return;
            }
            user.setLocalId(id);

            saveUserToFirestore(user, firebaseUid, selectedBusinessRoles, selectedEmployeeId)
                    .addOnSuccessListener(aVoid -> {
                        if (!isAdded()) return;
                        btnSave.setEnabled(true);
                        btnSave.setText("Create user");
                        if (id > 0) {
                            Toast.makeText(getContext(),
                                    "Team member added successfully!", Toast.LENGTH_SHORT).show();
                            if (listener != null) {
                                listener.onUserAdded();
                            }
                            dismiss();
                        }
                    })
                    .addOnFailureListener(error -> {
                        Log.e(TAG, "Error saving user to Firestore", error);
                        if (!isAdded()) return;
                        btnSave.setEnabled(true);
                        btnSave.setText("Create user");
                        String message = error.getMessage() == null ? "unknown Firestore error" : error.getMessage();
                        Toast.makeText(getContext(),
                                "User created in login but NOT saved — " + message,
                                Toast.LENGTH_LONG).show();
                    });
        });
    }

    private List<String> parseBusinessRoles(String value) {
        List<String> roles = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (value == null || value.trim().isEmpty()) return roles;
        for (String part : value.split(",")) {
            String role = part.trim().toUpperCase(Locale.ROOT).replaceAll("[ -]+", "_");
            if (!role.isEmpty() && seen.add(role)) roles.add(role);
        }
        return roles;
    }

    private Task<Void> saveUserToFirestore(UserEntity user, String firebaseUid,
                                           List<String> selectedBusinessRoles, String selectedEmployeeId) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        Map<String, Object> userMap = new HashMap<>();

        // ✅ Core fields (Admin Entered - Required)
        userMap.put("name", user.getName());
        userMap.put("role", user.getRole().name());
        if (user.getRole() == UserEntity.UserRole.OPERATOR) userMap.putAll(com.afrinuts.farmos.utils.PlantAssignment.fields(user));
        else { userMap.put("plantStage", null); userMap.put("plantLine", null); userMap.put("plantStages", null); }
        if (user.getRole() == UserEntity.UserRole.INVESTOR) {
            userMap.put("investorTier", selectedInvestorTier);
        }
        userMap.put("email", user.getEmail());
        userMap.put("phone", user.getPhone());

        // ✅ Core fields (Admin Entered - Optional)
        userMap.put("bio", user.getBio());
        userMap.put("company", user.getCompany());
        userMap.put("title", user.getTitle());

        // ✅ Auto-Generated fields
        userMap.put("id", user.getLocalId());
        userMap.put("uid", firebaseUid);
        userMap.put("farmId", String.valueOf(user.getFarmId()));
        userMap.put("authMethod", user.getAuthMethod().name());
        userMap.put("createdAt", user.getCreatedAt());
        userMap.put("lastUpdatedAt", user.getLastUpdatedAt());
        userMap.put("emailVerified", user.isEmailVerified());
        userMap.put("failedLoginAttempts", user.getFailedLoginAttempts());
        userMap.put("lockedUntil", user.getLockedUntil());
        userMap.put("twoFactorEnabled", user.isTwoFactorEnabled());
        userMap.put("twoFactorSecret", user.getTwoFactorSecret());
        userMap.put("lastLoginAt", user.getLastLoginAt());
        userMap.put("lastLoginIp", user.getLastLoginIp());
        userMap.put("lastLoginDevice", user.getLastLoginDevice());
        userMap.put("deactivatedAt", user.getDeactivatedAt());

        // ✅ Admin Action + Auto fields
        userMap.put("isActive", user.isActive());
        userMap.put("deactivatedBy", user.getDeactivatedBy());

        // Audit
        userMap.put("updatedAt", System.currentTimeMillis());

        userMap.put("businessRoles", selectedBusinessRoles == null ? new ArrayList<>() : new ArrayList<>(selectedBusinessRoles));
        if (selectedEmployeeId != null && !selectedEmployeeId.trim().isEmpty()) {
            userMap.put("employeeId", selectedEmployeeId);
        }

        return db.collection("users")
                .document(firebaseUid)
                .set(userMap);
    }

    private static class EmployeeOption {
        final String line1;
        final String line2;

        EmployeeOption(String line1, String line2) {
            this.line1 = line1;
            this.line2 = line2;
        }

        @Override
        public String toString() {
            return line1;
        }
    }

    private static class EmployeeDropdownAdapter extends ArrayAdapter<EmployeeOption> {
        private final LayoutInflater inflater;

        EmployeeDropdownAdapter(@NonNull Context context, @NonNull List<EmployeeOption> options) {
            super(context, 0, options);
            this.inflater = LayoutInflater.from(context);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return createView(position, convertView, parent);
        }

        @Override
        public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            return createView(position, convertView, parent);
        }

        private View createView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.item_employee_dropdown, parent, false);
            }
            EmployeeOption option = getItem(position);
            TextView line1 = convertView.findViewById(R.id.employeeLine1);
            TextView line2 = convertView.findViewById(R.id.employeeLine2);
            if (option != null) {
                line1.setText(option.line1);
                if (option.line2 == null || option.line2.isEmpty()) {
                    line2.setVisibility(View.GONE);
                } else {
                    line2.setVisibility(View.VISIBLE);
                    line2.setText(option.line2);
                }
            }
            return convertView;
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}
