package com.afrinuts.farmos.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.afrinuts.farmos.data.local.entity.UserEntity;

public class SessionManager {
    private static final String PREF_NAME = "auth";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_USER_ROLE = "user_role";
    private static final String KEY_IS_LOGGED_IN = "is_logged_in";
    private static final String KEY_USER_UID = "user_uid";

    private SharedPreferences pref;
    private SharedPreferences.Editor editor;
    private Context context;

    public SessionManager(Context context) {
        this.context = context;
        pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        editor = pref.edit();
    }

    public void createLoginSession(UserEntity user) {
        editor.putLong(KEY_USER_ID, user.getLocalId());
        editor.putString(KEY_USER_NAME, user.getName());
        editor.putString(KEY_USER_ROLE, user.getRole().name());
        editor.putString("business_roles", user.getBusinessRoles());
        editor.putString(KEY_USER_UID, user.getUid());
        editor.putBoolean(KEY_IS_LOGGED_IN, true);
        editor.apply();
        com.afrinuts.farmos.data.notifications.WarehousePushTokens.register(context);
        Log.d("SessionManager", "Session created for user: " + user.getName() + " (ID: " + user.getLocalId() + ")");
    }

    public boolean isLoggedIn() {
        boolean loggedIn = pref.getBoolean(KEY_IS_LOGGED_IN, false);

        // ✅ Validate that the user ID is valid (not 0 or -1)
        if (loggedIn) {
            long userId = pref.getLong(KEY_USER_ID, -1);
            if (userId <= 0) {
                Log.w("SessionManager", "isLoggedIn true but userId is " + userId + " - clearing session");
                logout();
                return false;
            }
        }

        Log.d("SessionManager", "isLoggedIn: " + loggedIn);
        return loggedIn;
    }

    public long getUserId() {
        long userId = pref.getLong(KEY_USER_ID, -1);
        // ✅ Return -1 for invalid IDs (0 is also invalid)
        return userId > 0 ? userId : -1;
    }

    public String getUserName() {
        return pref.getString(KEY_USER_NAME, null);
    }

    public String getBusinessRoles() {
        String cachedRoles = pref.getString("business_roles", "");
        if (cachedRoles != null && !cachedRoles.trim().isEmpty()) return cachedRoles;
        String uid=getUserUid();
        if (uid == null) return "";
        try {
            UserEntity user=java.util.concurrent.CompletableFuture.supplyAsync(() ->
                com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(context).userDao().getUserByUid(uid)
            ).get(3, java.util.concurrent.TimeUnit.SECONDS);
            String roles=user == null ? "" : user.getBusinessRoles();
            pref.edit().putString("business_roles", roles == null ? "" : roles).apply();
            return roles == null ? "" : roles;
        } catch (Exception e) { return ""; }
    }

    public String getUserUid() {
        return pref.getString(KEY_USER_UID, null);
    }

    public UserEntity.UserRole getUserRole() {
        String role = pref.getString(KEY_USER_ROLE, null);
        if (role == null) return null;
        return UserEntity.UserRole.valueOf(role);
    }

    public boolean isOwner() {
        return getUserRole() == UserEntity.UserRole.OWNER;
    }

    public boolean isManager() {
        return getUserRole() == UserEntity.UserRole.MANAGER;
    }

    public boolean isWorker() { return getUserRole() == UserEntity.UserRole.WORKER; }

    public boolean isInvestor() { return getUserRole() == UserEntity.UserRole.INVESTOR; }
    public boolean isCEO() { return getUserRole() == UserEntity.UserRole.CEO; }
    public boolean isComplianceOfficer() { return getUserRole() == UserEntity.UserRole.COMPLIANCE_OFFICER; }
    public boolean isFieldOfficer() { return getUserRole() == UserEntity.UserRole.FIELD_OFFICER; }
    public boolean isSupervisor() { return getUserRole() == UserEntity.UserRole.SUPERVISOR; }
    public boolean isFieldSupervisor() { return AccessMap.isFieldSupervisor(getUserRole(), getBusinessRoles()); }
    public boolean isNdcSupervisor() { return AccessMap.isNdcSupervisor(getUserRole(), getBusinessRoles()); }
    public String getSupervisorArea() { return AccessMap.supervisorArea(getUserRole(), getBusinessRoles()); }
    public boolean isQCOfficer() { return getUserRole() == UserEntity.UserRole.QC_OFFICER; }
    public boolean canManageUsers() { return AccessMap.canManageUsers(getUserRole()); }

    public boolean canEditData() { return AccessMap.canEditData(getUserRole()); }
    public boolean canOpenCerts() { return AccessMap.canOpenCerts(getUserRole()); }
    public boolean canEditCerts() { return AccessMap.canEditCerts(getUserRole()); }
    public boolean canDeleteCerts() { return AccessMap.canDeleteCerts(getUserRole()); }
    public boolean canChangeCertificationStatus() { return AccessMap.canChangeCertificationStatus(getUserRole()); }
    public boolean canOnboardSuppliers() { return AccessMap.canOnboardSuppliers(getUserRole()); }
    public boolean canManageAccounts() { return AccessMap.canManageAccounts(getUserRole()); }
    public boolean canViewAnalytics() { return AccessMap.canOpenReportsHub(getUserRole(), getBusinessRoles()); }

    public void logout() {
        com.afrinuts.farmos.data.notifications.WarehousePushTokens.unregister(context);
        com.afrinuts.farmos.data.sync.FirestoreSyncManager.stopIfRunning();
        Log.d("SessionManager", "Session cleared");
        editor.clear();
        editor.apply();
    }
}
