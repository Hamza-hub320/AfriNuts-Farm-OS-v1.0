package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.entity.UserEntity.UserRole;

/** Single source of truth for application access and edit capabilities. */
public final class AccessMap {
    private AccessMap() {}

    public static boolean canOpenScreen(String screen, UserRole role) {
        return canOpenScreen(screen, role, "");
    }

    public static boolean canOpenScreen(String screen, UserRole role, String businessRoles) {
        if (role == null || screen == null) return false;
        switch (screen) {
            case "SettingsActivity":
            case "WeatherActivity":
                return true;
            case "ReportsActivity":
                return canOpenReportsHub(role, businessRoles);
            case "IntegrityCenterActivity":
                return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                        || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.FIELD_OFFICER;
            case "IntegrityFindingDetailActivity":
                return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                        || role == UserRole.COMPLIANCE_OFFICER;
            case "FinanceHubActivity":
                return canOpenFinance(role, businessRoles);
            case "ComplianceHubActivity":
                return canOpenCerts(role);
            case "PlantHubActivity":
                return role == UserRole.OWNER || role == UserRole.CEO
                        || isNdcSupervisor(role, businessRoles) || role == UserRole.QC_OFFICER || role == UserRole.OPERATOR
                        || role == UserRole.FORKLIFT_OPERATOR || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            case "LotDetailActivity":
                return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.COMPLIANCE_OFFICER
                        || isNdcSupervisor(role, businessRoles) || role == UserRole.QC_OFFICER || role == UserRole.OPERATOR
                        || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            case "InventoryDetailActivity":
                return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.COMPLIANCE_OFFICER
                        || isNdcSupervisor(role, businessRoles) || role == UserRole.QC_OFFICER || role == UserRole.OPERATOR
                        || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            case "UsersListActivity":
            case "UserDetailActivity":
                return role == UserRole.OWNER;
            case "SupplierDetailActivity":
                return role == UserRole.OWNER || role == UserRole.MANAGER
                        || role == UserRole.FIELD_OFFICER || role == UserRole.CEO || isFieldSupervisor(role, businessRoles);
            case "FarmHubActivity":
                return role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.WORKER
                        || role == UserRole.FIELD_OFFICER || role == UserRole.CEO
                        || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.SUPERVISOR;
            case "AnalyticsHubActivity":
                return canViewAnalytics(role);
            case "RevenueDetailActivity":
            case "RevenuesListActivity":
            case "ExpenseDetailActivity":
            case "ExpensesListActivity":
                return canViewFinancialReports(role, businessRoles);
            case "DocumentDetailActivity":
            case "AuditDetailActivity":
            case "InspectionDetailActivity":
            case "VerificationDetailActivity":
            case "CertificationDetailActivity":
                return canOpenCerts(role);
            case "TraceabilityDetailActivity":
            case "MasterTraceabilityDetailActivity":
                return canViewTraceability(role, businessRoles);
            case "QualityBatchDetailActivity":
                return management(role) || role == UserRole.QC_OFFICER;
            case "TasksListActivity":
            case "TaskDetailActivity":
            case "WorkerDashboardActivity":
                return management(role) || role == UserRole.SUPERVISOR || role == UserRole.COMPLIANCE_OFFICER;
            case "BlocksActivity":
            case "BlockDetailActivity":
            case "PhotoDetailActivity":
            case "PhotoGalleryActivity":
                return management(role) || role == UserRole.COMPLIANCE_OFFICER
                        || isFieldSupervisor(role, businessRoles) || role == UserRole.FIELD_OFFICER;
            default:
                return false;
        }
    }

    public static boolean management(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER;
    }
    public static boolean canPrintWarehouseLabels(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO || isNdcSupervisor(role, businessRoles)
                || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
    }
    public static boolean canManageWarehouseLocation(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO
                || (role == UserRole.MANAGER && hasCfoOrCoo(businessRoles));
    }
    public static boolean canManageUsers(UserRole role) { return role == UserRole.OWNER; }
    public static boolean canManageAccounts(UserRole role) { return role == UserRole.OWNER; }
    public static boolean canEditData(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.CEO;
    }
    public static boolean canOpenCerts(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.COMPLIANCE_OFFICER
                || role == UserRole.MANAGER || role == UserRole.QC_OFFICER;
    }
    public static boolean canEditCerts(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.COMPLIANCE_OFFICER;
    }
    public static boolean canDeleteCerts(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO;
    }
    public static String certsEditDeniedMessage() {
        return "Certification records are edited by the Compliance Officer.";
    }
    public static boolean canRecordAttendance(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                || role == UserRole.SUPERVISOR;
    }
    public static boolean canRecordAttendance(UserRole role, String businessRoles) {
        return canRecordAttendance(role) && (role != UserRole.SUPERVISOR || supervisorArea(role, businessRoles) != null);
    }
    public static boolean canDoQualityControl(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                || role == UserRole.QC_OFFICER;
    }
    public static boolean canRecordKernelQc(UserRole role, String businessRoles) {
        return role == UserRole.QC_OFFICER || role == UserRole.OWNER || role == UserRole.CEO
                || (role == UserRole.MANAGER && hasCfoOrCoo(businessRoles));
    }
    public static boolean canOnboardSuppliers(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.MANAGER
                || role == UserRole.FIELD_OFFICER || role == UserRole.CEO;
    }
    public static boolean canChangeCertificationStatus(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.COMPLIANCE_OFFICER;
    }
    public static boolean canResolveIntegrityFinding(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.CEO
                || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.SUPERVISOR;
    }

    /** Supervisor area is intentionally independent of employee.workArea; conflicting or missing roles fail closed. */
    public static boolean isFieldSupervisor(UserRole role, String businessRoles) {
        return role == UserRole.SUPERVISOR && hasBusinessRole(businessRoles, "FIELD_SUPERVISOR")
                && !hasBusinessRole(businessRoles, "NDC_SUPERVISOR");
    }

    public static boolean isNdcSupervisor(UserRole role, String businessRoles) {
        return role == UserRole.SUPERVISOR && hasBusinessRole(businessRoles, "NDC_SUPERVISOR")
                && !hasBusinessRole(businessRoles, "FIELD_SUPERVISOR");
    }

    /** Returns FIELD, NDC, or null when unset/conflicted/not a Supervisor. */
    public static String supervisorArea(UserRole role, String businessRoles) {
        if (isFieldSupervisor(role, businessRoles)) return "FIELD";
        if (isNdcSupervisor(role, businessRoles)) return "NDC";
        return null;
    }

    public static boolean hasSupervisorAreaConflict(UserRole role, String businessRoles) {
        return role == UserRole.SUPERVISOR && hasBusinessRole(businessRoles, "FIELD_SUPERVISOR")
                && hasBusinessRole(businessRoles, "NDC_SUPERVISOR");
    }

    public static String supervisorAreaDeniedMessage() {
        return "Your supervisor area is not set yet. Ask the Owner to set Field or NDC in user admin.";
    }

    public static boolean canChooseTaskArea(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO;
    }

    public static String taskCreationArea(UserRole role, String businessRoles) {
        if (role == UserRole.SUPERVISOR) return supervisorArea(role, businessRoles);
        if (role == UserRole.MANAGER && hasBusinessRole(businessRoles, "NDC_MANAGER")) return "NDC";
        return "FIELD";
    }

    public static String taskAreaDeniedMessage() {
        return "This task belongs to the other supervisor area.";
    }

    public static String fieldFarmOnlyMessage() {
        return "Plant is the NDC Supervisor's area. Field Supervisors work from Farm — Blocks, Suppliers, Tasks, Crew and Staff.";
    }

    public static String fieldDataDeniedMessage() {
        return "Blocks and Suppliers are the Field Supervisor's area.";
    }

    public static boolean canRecordSupplierFieldEvent(UserRole role, String businessRoles) {
        return role == UserRole.FIELD_OFFICER || isFieldSupervisor(role, businessRoles);
    }

    public static boolean canCreateOrEditSupervisorTask(UserRole role, String businessRoles, String taskArea) {
        if (management(role)) return true;
        String area = supervisorArea(role, businessRoles);
        return area != null && area.equals(normalizeArea(taskArea));
    }

    public static boolean canDeleteTask(UserRole role, String businessRoles, String taskArea,
                                        String createdByUid, String actorUid) {
        if (role == UserRole.COMPLIANCE_OFFICER || role == UserRole.OWNER || role == UserRole.CEO) return true;
        if (role == UserRole.SUPERVISOR) {
            String area = supervisorArea(role, businessRoles);
            return area != null && area.equals(normalizeArea(taskArea)) && actorUid != null
                    && actorUid.equals(createdByUid);
        }
        return false;
    }

    public static boolean canUseTaskFab(UserRole role, String businessRoles) {
        return management(role) || role == UserRole.WORKER || supervisorArea(role, businessRoles) != null;
    }

    private static String normalizeArea(String area) {
        if (area == null) return "";
        String value = area.trim().toUpperCase(java.util.Locale.ROOT);
        return "FIELD".equals(value) || "NDC".equals(value) ? value : "";
    }
    /** Owner/CEO and Manager+CFO are the only capacities that may read money reports. */
    public static boolean canViewFinancialReports(UserRole role, String businessRoles) {
        return canRecordReceipt(role, businessRoles);
    }

    /** Revenue and expense record changes remain Owner/CEO only in legacy screens. */
    public static boolean canManageFinancialRecords(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO;
    }

    public static String financialReportsDeniedMessage() {
        return "Financial reports are available to the CEO and CFO.";
    }

    public static boolean canOpenReportsHub(UserRole role, String businessRoles) {
        if (role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.QC_OFFICER
                || role == UserRole.COMPLIANCE_OFFICER) return true;
        if (role != UserRole.MANAGER) return false;
        return true; // A plain Manager gets the Quality + Trace read-only hub row.

    }

    public static boolean canCreateIntakeQc(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.QC_OFFICER;
    }

    public static boolean canViewTraceability(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.QC_OFFICER
                || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.SUPERVISOR
                || (role == UserRole.MANAGER && canOpenReportsHub(role, businessRoles));
    }

    public static boolean canEditTraceability(UserRole role) {
        return role == UserRole.OWNER || role == UserRole.CEO;
    }

    /** D12 seller shipment door shared by Set Export, destination edits, and shipment uploads. */
    public static boolean canSetExport(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO
                || (role == UserRole.MANAGER && hasBusinessRole(businessRoles, "COMMERCIAL_DIRECTOR"));
    }

    public static boolean canCreateMasterTraceability(UserRole role) { return canEditTraceability(role); }
    public static boolean canDeleteTraceability(UserRole role) { return role == UserRole.OWNER; }

    public static boolean isFarmSeeOnly(UserRole role, String businessRoles) {
        if (role == UserRole.COMPLIANCE_OFFICER) return true;
        if (role != UserRole.MANAGER) return false;
        return !hasBusinessRole(businessRoles, "FARM_DIRECTOR");
    }

    public static boolean canEditFarmRecords(UserRole role, String businessRoles) {
        if (role == UserRole.SUPERVISOR) return false;
        return !isFarmSeeOnly(role, businessRoles);
    }

    public static boolean canViewAnalytics(UserRole role) {
        return canOpenReportsHub(role, "");
    }

    public static boolean canOpenHub(int hub, UserRole role) {
        return canOpenHub(hub, role, "");
    }

    public static boolean canOpenHub(int hub, UserRole role, String businessRoles) {
        switch (hub) {
            case 0: return role != null;
            case 1: return role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.WORKER
                    || role == UserRole.FIELD_OFFICER || role == UserRole.CEO
                    || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.SUPERVISOR;
            case 2: return canOpenFinance(role, businessRoles);
            case 3: return canOpenReportsHub(role, businessRoles);
            case 4: return canOpenCerts(role);
            case 5: return role == UserRole.OWNER || role == UserRole.CEO
                    || isNdcSupervisor(role, businessRoles) || role == UserRole.QC_OFFICER || role == UserRole.OPERATOR
                    || role == UserRole.FORKLIFT_OPERATOR || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            default: return false;
        }
    }

    public static String hubDeniedMessage(int hub) {
        switch (hub) {
            case 3: return "Reports are not available for your role";
            case 1: return "Farm operations are only accessible to Owners, Managers, CEO, Workers, and Field Officers";
            case 2: return "Finance is available to CEO, Owner, CFO and Commercial Directors for their own sales";
            case 4: return "Certs is only accessible to Owners, CEO, Compliance Officers, Managers and QC Officers.";
            case 5: return "Plant is only accessible to Owners, CEO, Supervisors, QC Officers, Operators and Forklift Operators";
            default: return "You don't have permission to access this section";
        }
    }

    public static String[] farmTabs(UserRole role) {
        if (role == UserRole.SUPERVISOR) {
            return new String[]{"TASKS", "WORKERS", "WORKFORCE"};
        }
        if (role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.CEO
                || role == UserRole.COMPLIANCE_OFFICER) {
            return new String[]{"BLOCKS", "SUPPLIERS", "TASKS", "WORKERS", "WORKFORCE"};
        }
        if (role == UserRole.WORKER) return new String[]{"TASKS"};
        if (role == UserRole.FIELD_OFFICER) return new String[]{"SUPPLIERS"};
        return new String[0];
    }

    public static String[] farmTabs(UserRole role, String businessRoles) {
        if (role != UserRole.SUPERVISOR) return farmTabs(role);
        if (isFieldSupervisor(role, businessRoles)) return new String[]{"BLOCKS", "SUPPLIERS", "TASKS", "WORKERS", "WORKFORCE"};
        return new String[]{"TASKS", "WORKERS", "WORKFORCE"};
    }

    public static String[] hubTabs(int hub, UserRole role) {
        return hubTabs(hub, role, "");
    }

    public static String[] hubTabs(int hub, UserRole role, String businessRoles) {
        if (!canOpenHub(hub, role, businessRoles)) return new String[0];
        switch (hub) {
            case 1: return farmTabs(role, businessRoles);
            case 2: {
                String capacity=financeCapacity(role,businessRoles);
                if(capacity.equals("CEO")||capacity.equals("CFO"))return new String[]{"OVERVIEW","SALE_PAYMENTS","EXPENSES","ACCOUNTING","FINANCE_AUDIT"};
                if(capacity.equals("COMMERCIAL_DIRECTOR"))return new String[]{"SALE_PAYMENTS","EXPENSES"};
                return capacity.isEmpty()?new String[0]:new String[]{"EXPENSES"};
            }
            case 3:
                if (role == UserRole.OWNER || role == UserRole.CEO || canViewFinancialReports(role, businessRoles))
                    return new String[]{"QUALITY", "TRACEABILITY", "BULK", "REPORTS"};
                if (role == UserRole.MANAGER && hasBusinessRole(businessRoles, "COMMERCIAL_DIRECTOR"))
                    return new String[]{"TRACEABILITY", "BULK"};
                if (role == UserRole.MANAGER && (hasBusinessRole(businessRoles, "FARM_DIRECTOR")
                        || hasBusinessRole(businessRoles, "NDC_MANAGER")))
                    return new String[]{"QUALITY", "TRACEABILITY", "BULK"};
                if (role == UserRole.QC_OFFICER || role == UserRole.COMPLIANCE_OFFICER || role == UserRole.MANAGER)
                    return new String[]{"QUALITY", "TRACEABILITY"};
                return new String[0];
            case 4: return new String[]{"PROGRAMMES", "CHECKS", "DOCUMENTS", "DUE_EXPIRING"};
            case 5:
                if (role == UserRole.FORKLIFT_OPERATOR) return new String[]{"WAREHOUSE"};
                if (role == UserRole.QC_OFFICER) return new String[]{"INVENTORY", "WAREHOUSE"};
                if (role == UserRole.COMPLIANCE_OFFICER) return new String[]{"WAREHOUSE"};
                if (role == UserRole.OWNER || role == UserRole.CEO || role == UserRole.MANAGER
                        || isNdcSupervisor(role, businessRoles) || role == UserRole.OPERATOR)
                    return new String[]{"LINE", "INVENTORY", "MACHINES", "WAREHOUSE"};
                return new String[]{"LINE", "INVENTORY", "MACHINES"};
            default: return new String[0];
        }
    }

    public static boolean canSendToProcessing(UserRole role, String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO || isNdcSupervisor(role, businessRoles)
                || (role == UserRole.MANAGER && canOpenHub(5, role, businessRoles));
    }

    public static boolean canManageMachines(UserRole role,String businessRoles) {
        return role == UserRole.OWNER || role == UserRole.CEO
                || (role == UserRole.MANAGER && hasCfoOrCoo(businessRoles));
    }

    public static boolean canRecordDowntime(UserRole role,String businessRoles) {
        return canManageMachines(role,businessRoles) || isNdcSupervisor(role, businessRoles) || role == UserRole.OPERATOR
                || (role == UserRole.MANAGER && hasNdcManager(businessRoles));
    }

    public static boolean canViewMachines(UserRole role,String businessRoles) {
        return canRecordDowntime(role,businessRoles) || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
    }

    public static boolean canUseFab(String action, UserRole role) {
        return canUseFab(action, role, "");
    }

    public static boolean canUseFab(String action, UserRole role, String businessRoles) {
        if (role == null || action == null) return false;
        switch (action) {
            case "RECORD_RECEIPT":
                return canRecordReceipt(role, businessRoles);
            case "WAIVE_DISPATCH":
                return role == UserRole.OWNER || role == UserRole.CEO;
            case "ADD_BLOCK":
                return canEditFarmRecords(role, businessRoles)
                        && (role == UserRole.OWNER || role == UserRole.MANAGER || role == UserRole.CEO);
            case "ADD_TASK":
                return canUseTaskFab(role, businessRoles);
            case "ADD_SUPPLIER":
                return canEditFarmRecords(role, businessRoles) && canOnboardSuppliers(role);
            case "ADD_CERTIFICATION":
            case "ADD_AUDIT":
            case "ADD_INSPECTION":
            case "ADD_VERIFICATION":
            case "ADD_DOCUMENT":
                return canEditCerts(role);
            case "ADD_REVENUE":
            case "ADD_EXPENSE":
                return canOpenFinance(role,businessRoles);
            case "RECORD_STAGE":
                return role == UserRole.OPERATOR || role == UserRole.OWNER || role == UserRole.CEO
                        || (role == UserRole.MANAGER && hasCfoOrCoo(businessRoles));
            case "WAREHOUSE_CONFIRM":
                return role == UserRole.FORKLIFT_OPERATOR || role == UserRole.OPERATOR || isNdcSupervisor(role, businessRoles)
                        || role == UserRole.CEO || role == UserRole.OWNER
                        || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            case "WAREHOUSE_SETUP":
                return role == UserRole.CEO || role == UserRole.OWNER || (role == UserRole.MANAGER && canAccessPlantAsManager(businessRoles));
            case "ANALYTICS_EDIT":
                return canEditTraceability(role);
            case "INTAKE_QC":
                return canCreateIntakeQc(role);
            case "BULK_CREATE":
                return canCreateMasterTraceability(role);
            case "RECORD_SUPPLIER_DELIVERY":
            case "RECORD_SUPPLIER_COMMITMENT":
            case "RECORD_SUPPLIER_INSPECTION":
                return canRecordSupplierFieldEvent(role, businessRoles);
            default:
                return false;
        }
    }

    public static boolean canAccessPlantAsManager(String roles) {
        return hasCfoOrCoo(roles) || hasNdcManager(roles);
    }

    private static boolean hasNdcManager(String roles) {
        if (roles == null) return false;
        for (String role : roles.split(",")) {
            if ("NDC_MANAGER".equalsIgnoreCase(role.trim())) return true;
        }
        return false;
    }

    public static String financeCapacity(UserRole role, String roles) {
        if (role == UserRole.OWNER || role == UserRole.CEO) return "CEO";
        if(role==UserRole.COMPLIANCE_OFFICER)return "COMPLIANCE_HR";
        if (role != UserRole.MANAGER) return "";
        if (hasBusinessRole(roles, "CFO")) return "CFO";
        if(hasBusinessRole(roles,"COMMERCIAL_DIRECTOR"))return "COMMERCIAL_DIRECTOR";
        if(hasBusinessRole(roles,"COMPLIANCE_HR")||hasBusinessRole(roles,"COMPLIANCE_OFFICER")||hasBusinessRole(roles,"HR"))return "COMPLIANCE_HR";
        if(hasBusinessRole(roles,"FARM_DIRECTOR"))return "FARM_DIRECTOR";
        if(hasBusinessRole(roles,"NDC_MANAGER"))return "NDC_MANAGER";
        return "";
    }

    public static boolean canOpenFinance(UserRole role, String roles) {
        return !financeCapacity(role, roles).isEmpty();
    }

    public static boolean canRecordReceipt(UserRole role, String roles) {
        String capacity = financeCapacity(role, roles);
        return capacity.equals("CEO") || capacity.equals("CFO");
    }

    private static boolean hasBusinessRole(String roles, String wanted) {
        if (roles == null) return false;
        String normalized = roles.trim();
        if (normalized.startsWith("[") && normalized.endsWith("]")) normalized = normalized.substring(1, normalized.length() - 1);
        for (String role : normalized.split(",")) {
            String value = role.trim().replace("\"", "").replace("'", "").replace('-', '_').replace(' ', '_');
            if (wanted.equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private static boolean hasCfoOrCoo(String roles) {
        if (roles == null) return false;
        for (String role : roles.split(",")) {
            if ("CFO".equalsIgnoreCase(role.trim()) || "COO".equalsIgnoreCase(role.trim())) return true;
        }
        return false;
    }

    public static boolean canEditOrganicInputs(UserRole role) {
        return canEditCerts(role);
    }
}
