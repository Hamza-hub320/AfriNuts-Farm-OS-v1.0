package com.afrinuts.farmos.ui.finance;

import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Role-only recurring recorder choices, derived from each category's stored scope. */
public final class RecurringRecorderRoles {
    private static final List<String> SCOPED_ORDER = Collections.unmodifiableList(Arrays.asList(
            "COMMERCIAL_DIRECTOR", "COMPLIANCE_HR", "FARM_DIRECTOR", "NDC_MANAGER"));
    private static final Type SCOPE_TYPE = new TypeToken<List<String>>() {}.getType();

    private RecurringRecorderRoles() {}

    public static List<String> forCategory(ExpenseCategoryEntity category) {
        List<String> roles = new ArrayList<>(Arrays.asList("CEO", "CFO"));
        if (category == null) return roles;
        List<String> scopes;
        try {
            scopes = new Gson().fromJson(category.recorderScopesJson, SCOPE_TYPE);
        } catch (RuntimeException error) {
            scopes = Collections.emptyList();
        }
        if (scopes == null) scopes = Collections.emptyList();
        for (String capacity : SCOPED_ORDER) if (scopes.contains(capacity)) roles.add(capacity);
        return roles;
    }

    public static boolean isChief(String capacity) {
        return "CEO".equals(capacity) || "CFO".equals(capacity);
    }

    public static String label(String capacity) {
        if (capacity == null) return "";
        switch (capacity) {
            case "CEO": return "CEO";
            case "CFO": return "CFO";
            case "COMMERCIAL_DIRECTOR": return "Commercial Director";
            case "COMPLIANCE_HR": return "Compliance / HR";
            case "FARM_DIRECTOR": return "Farm Director";
            case "NDC_MANAGER": return "NDC Manager";
            default: return capacity.replace('_', ' ');
        }
    }

    public static String helper(ExpenseCategoryEntity category) {
        List<String> roles = forCategory(category);
        String name = category == null ? "this category" : category.name;
        if (roles.size() == 2) return "Chief roles only — no scoped role has " + name + " in scope. A chief can widen the scope on Categories & thresholds.";
        return "Chief roles, plus scoped roles whose category scope includes " + name + ". Whoever holds the role when a draft falls due records it.";
    }

    public static boolean allowed(ExpenseCategoryEntity category, String capacity) {
        return isChief(capacity) || forCategory(category).contains(capacity);
    }

    public static boolean hasActiveHolder(String capacity, Iterable<UserEntity> users) {
        if (users == null) return false;
        for (UserEntity user : users) {
            if (user == null || !user.isActive()) continue;
            if ("CEO".equals(capacity) && user.getRole() == UserEntity.UserRole.OWNER) continue;
            if (capacity.equals(com.afrinuts.farmos.utils.AccessMap.financeCapacity(user.getRole(), user.getBusinessRoles()))) return true;
        }
        return false;
    }
}
