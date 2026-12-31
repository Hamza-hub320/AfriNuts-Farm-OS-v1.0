package com.afrinuts.farmos.ui.finance;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.UserEntity;
import org.junit.Test;
import java.util.Arrays;

public class RecurringRecorderRolesTest {
    private ExpenseCategoryEntity category(String key, String name, String... scopes) {
        ExpenseCategoryEntity value = new ExpenseCategoryEntity();
        value.key = key;
        value.name = name;
        value.recorderScopesJson = new com.google.gson.Gson().toJson(Arrays.asList(scopes));
        return value;
    }

    @Test public void salariesOffersChiefsThenComplianceOnly() {
        assertEquals(Arrays.asList("CEO", "CFO", "COMPLIANCE_HR"),
                RecurringRecorderRoles.forCategory(category("SALARIES", "Salaries", "COMPLIANCE_HR")));
    }

    @Test public void transportInPreservesRequiredRoleOrder() {
        assertEquals(Arrays.asList("CEO", "CFO", "FARM_DIRECTOR", "NDC_MANAGER"),
                RecurringRecorderRoles.forCategory(category("TRANSPORT_IN", "Transport in", "NDC_MANAGER", "FARM_DIRECTOR")));
    }

    @Test public void buyerTransportAndRentAreScopedAndChiefOnly() {
        assertEquals(Arrays.asList("CEO", "CFO", "COMMERCIAL_DIRECTOR"),
                RecurringRecorderRoles.forCategory(category("TRANSPORT_TO_BUYER", "Transport to buyer", "COMMERCIAL_DIRECTOR")));
        ExpenseCategoryEntity rent = category("RENT", "Rent");
        assertEquals(Arrays.asList("CEO", "CFO"), RecurringRecorderRoles.forCategory(rent));
        assertEquals("Chief roles only — no scoped role has Rent in scope. A chief can widen the scope on Categories & thresholds.",
                RecurringRecorderRoles.helper(rent));
        assertFalse(RecurringRecorderRoles.allowed(rent, "FARM_DIRECTOR"));
        assertTrue(RecurringRecorderRoles.allowed(rent, "CEO"));
    }

    @Test public void holderResolutionExcludesOwnerFromCeoAndAllowsVacantOrMultipleRoles() {
        UserEntity owner = new UserEntity("Owner", UserEntity.UserRole.OWNER, "", "", "");
        assertFalse(RecurringRecorderRoles.hasActiveHolder("CEO", java.util.Collections.singletonList(owner)));
        UserEntity first = new UserEntity("First", UserEntity.UserRole.MANAGER, "", "", "");
        first.setBusinessRoles("FARM_DIRECTOR");
        UserEntity second = new UserEntity("Second", UserEntity.UserRole.MANAGER, "", "", "");
        second.setBusinessRoles("FARM_DIRECTOR");
        assertTrue(RecurringRecorderRoles.hasActiveHolder("FARM_DIRECTOR", Arrays.asList(first, second)));
        second.setActive(false);
        assertTrue(RecurringRecorderRoles.hasActiveHolder("FARM_DIRECTOR", Arrays.asList(first, second)));
        first.setActive(false);
        assertFalse(RecurringRecorderRoles.hasActiveHolder("FARM_DIRECTOR", Arrays.asList(first, second)));
    }
}
