package com.afrinuts.farmos.ui.finance;

import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.InputType;
import android.text.TextPaint;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.ExpenseCategoryEntity;
import com.afrinuts.farmos.data.local.entity.ExpenseRecordEntity;
import com.afrinuts.farmos.data.remote.ExpenseFirestoreMapper;
import com.afrinuts.farmos.data.sync.FirestoreSyncManager;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Chief-only Screen 6: expense categories and the policy applied to future submissions. */
final class ExpenseCategoriesScreen {
    private static final int SAND = 0xfff4efe4;
    private static final int BORDER = 0xffeee4d3;
    private static final int GREEN = 0xff0d7542;
    private ExpenseCategoriesScreen() {}

    static void render(FinanceHubActivity h) {
        if (!h.chief()) {
            h.expenseCategoriesOpen = false;
            h.render();
            Toast.makeText(h, "Categories and thresholds are chief only.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout root = h.content;
        root.removeAllViews();
        TextView breadcrumb = h.label("‹  Expenses", 15, GREEN, true);
        breadcrumb.setPadding(0, h.dp(2), 0, h.dp(5));
        root.addView(breadcrumb);
        breadcrumb.setOnClickListener(v -> { h.expenseCategoriesOpen = false; h.render(); });
        LinearLayout heading = new LinearLayout(h);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = h.label("Categories & thresholds", 19, FinanceHubState.INK, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1);
        titleLp.topMargin = h.dp(18);
        heading.addView(title, titleLp);
        LinearLayout.LayoutParams chiefLp = new LinearLayout.LayoutParams(-2, -2);
        chiefLp.topMargin = h.dp(18);
        heading.addView(h.label("Chief only", 13, FinanceHubState.MUTED, true), chiefLp);
        root.addView(heading);

        LinearLayout intro = cardText(h, "!", "Chief only. Categories decide which account an expense posts to — recorders pick plain words and never see this screen.", 15, 0xff765500, 0xfffff6df);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(-1, -2);
        introLp.topMargin = h.dp(14);
        root.addView(intro, introLp);

        TextView catHeader = h.label("CATEGORIES · PLAIN WORD → ACCOUNT", 13, FinanceHubState.MUTED, true);
        LinearLayout.LayoutParams catHeaderLp = new LinearLayout.LayoutParams(-1, -2);
        catHeaderLp.topMargin = h.dp(18);
        root.addView(catHeader, catHeaderLp);
        LinearLayout categoryRows = new LinearLayout(h);
        categoryRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rowsLp = new LinearLayout.LayoutParams(-1, -2);
        rowsLp.topMargin = h.dp(8);
        root.addView(categoryRows, rowsLp);

        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(h);
            ExpensePolicy.seed(db, h.farm);
            List<ExpenseCategoryEntity> categories = db.expenseCategoryDao().forFarm(h.farm);
            List<ExpenseRecordEntity> expenses = db.expenseRecordDao().byFarm(h.farm);
            for (ExpenseCategoryEntity category : categories) {
                boolean used = category.hasPostedExpenses;
                for (ExpenseRecordEntity expense : expenses) {
                    if (category.key.equals(expense.categoryKey) && !"DRAFT".equals(expense.state)) { used = true; break; }
                }
                category.hasPostedExpenses = used;
            }
            h.runOnUiThread(() -> {
                if (h.isFinishing() || !h.expenseCategoriesOpen) return;
                categoryRows.removeAllViews();
                for (ExpenseCategoryEntity category : categories) addCategoryRow(h, categoryRows, category);
                if (categories.isEmpty()) categoryRows.addView(h.label("No categories are configured yet.", 14, FinanceHubState.MUTED, false));
            });
        }, "expense-category-screen-load").start();

        TextView help = h.label("Tap a category to edit its mapping or deactivate it. Posted expenses keep their saved account and remain readable.", 13, FinanceHubState.MUTED, false);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(-1, -2);
        helpLp.topMargin = h.dp(10);
        root.addView(help, helpLp);

        LinearLayout thresholds = new LinearLayout(h);
        thresholds.setOrientation(LinearLayout.VERTICAL);
        thresholds.setPadding(h.dp(16), h.dp(15), h.dp(16), h.dp(15));
        thresholds.setBackground(surface(h, Color.WHITE, BORDER, 24));
        LinearLayout.LayoutParams thresholdLp = new LinearLayout.LayoutParams(-1, -2);
        thresholdLp.topMargin = h.dp(18);
        root.addView(thresholds, thresholdLp);
        LinearLayout th = new LinearLayout(h);
        th.setGravity(Gravity.CENTER_VERTICAL);
        thresholds.addView(th);
        th.addView(h.label("Thresholds", 18, FinanceHubState.INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        th.addView(h.label("Audit-trailed", 13, FinanceHubState.MUTED, true));
        addThreshold(h, thresholds, "Receipt mandatory above", "receipt", 25_000, "FCFA");
        addThreshold(h, thresholds, "Supplier record above", "supplier", 100_000, "FCFA");
        addThreshold(h, thresholds, "Auto-approve (with receipt)", "auto", 50_000, "≤");
        addThreshold(h, thresholds, "Single chief approval", "single", 500_000, "≤");
        addThreshold(h, thresholds, "Dual chief approval", "dual", 500_000, "above");
        addThreshold(h, thresholds, "Capitalisation — asset, not expense", "capital", 500_000, "FCFA");
        thresholdRow(h, thresholds, "Petty cash", "None until NDC operating", false, null);

        TextView note = h.label("Every change is logged with who, when, old value and new value. It applies to new submissions only; waiting expenses keep their submitted route. Travel uses destination per-diem for food and lodging and receipts for transport.", 13, FinanceHubState.MUTED, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(-1, -2);
        noteLp.topMargin = h.dp(12);
        root.addView(note, noteLp);
        root.addView(new View(h), new LinearLayout.LayoutParams(1, h.dp(100)));
        refreshPolicyFromServer(h);
    }

    private static void addCategoryRow(FinanceHubActivity h, LinearLayout root, ExpenseCategoryEntity category) {
        LinearLayout row = new LinearLayout(h);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(h.dp(14), h.dp(16), h.dp(12), h.dp(16));
        row.setBackground(surface(h, Color.WHITE, BORDER, 22));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = h.dp(10);
        root.addView(row, rowLp);
        android.widget.ImageView icon = new android.widget.ImageView(h);
        icon.setImageResource(iconFor(category.key));
        boolean sandy = sandyIcon(category.key);
        icon.setColorFilter(category.active ? (sandy ? 0xff81642d : GREEN) : FinanceHubState.MUTED);
        icon.setBackground(h.bg(category.active ? (sandy ? 0xfff4ead7 : 0xffe2f0e8) : 0xffefebe2, 18));
        icon.setPadding(h.dp(12), h.dp(12), h.dp(12), h.dp(12));
        row.addView(icon, new LinearLayout.LayoutParams(h.dp(48), h.dp(48)));
        LinearLayout copy = new LinearLayout(h);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
        copyLp.leftMargin = h.dp(12);
        row.addView(copy, copyLp);
        TextView name = h.label(category.name, 16, FinanceHubState.INK, true);
        copy.addView(name);
        String metadataText = category.accountCode + " " + accountLabel(category.accountCode) + flags(category);
        SpannableString metadata = new SpannableString(metadataText);
        metadata.setSpan(new AccountCodePillSpan(h.dp(8), h.dp(3), 0xfff4ead7, 0xff81642d), 0, category.accountCode.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView details = h.label("", 13, FinanceHubState.MUTED, false);
        details.setText(metadata);
        LinearLayout.LayoutParams detailsLp = new LinearLayout.LayoutParams(-1, -2);
        detailsLp.topMargin = h.dp(2);
        copy.addView(details, detailsLp);
        android.widget.FrameLayout arrow = new android.widget.FrameLayout(h);
        arrow.setBackground(h.bg(SAND, 24));
        android.widget.ImageView chevron = new android.widget.ImageView(h);
        chevron.setImageResource(com.afrinuts.farmos.R.drawable.ic_chevron_right);
        chevron.setColorFilter(FinanceHubState.MUTED);
        android.widget.FrameLayout.LayoutParams chevronLp = new android.widget.FrameLayout.LayoutParams(h.dp(16), h.dp(16), Gravity.CENTER);
        arrow.addView(chevron, chevronLp);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(h.dp(36), h.dp(36));
        arrowLp.leftMargin = h.dp(8);
        row.addView(arrow, arrowLp);
        if (!category.active) row.setAlpha(.62f);
    }

    static void refreshPolicyFromServer(FinanceHubActivity h) {
        new Thread(() -> {
            try {
                com.google.firebase.firestore.DocumentSnapshot doc = Tasks.await(FirebaseFirestore.getInstance().collection("farms").document(String.valueOf(h.farm)).collection("expense_settings").document("policy").get(), 12, TimeUnit.SECONDS);
                if (!doc.exists()) return;
                ExpensePolicy.Settings before = ExpensePolicy.settings(h, h.farm);
                boolean changed = false;
                String[] keys = {"receipt", "supplier", "auto", "single", "capital"};
                for (String key : keys) {
                    Long value = doc.getLong(key);
                    if (value == null) continue;
                    if (before.value(key, 0) != value) changed = true;
                    ExpensePolicy.updateCachedSetting(h, h.farm, key, value);
                }
                if (changed) h.runOnUiThread(() -> { if (h.expenseCategoriesOpen) render(h); });
            } catch (Exception ignored) { }
        }, "expense-policy-load").start();
    }

    private static void addThreshold(FinanceHubActivity h, LinearLayout root, String label, String key, long fallback, String suffix) {
        ExpensePolicy.Settings settings = ExpensePolicy.settings(h, h.farm);
        long value = settings.value(key, fallback);
        String valueText = ("above".equals(suffix) ? "above " : "≤".equals(suffix) ? "≤ " : "") + String.format(Locale.US, "%,d", value) + ("FCFA".equals(suffix) ? " FCFA" : "");
        thresholdRow(h, root, label, valueText, true, v -> editThreshold(h, key, label, value));
    }

    private static void thresholdRow(FinanceHubActivity h, LinearLayout root, String label, String value, boolean divider, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(h);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = h.dp(11);
        root.addView(row, lp);
        TextView name = h.label(label, 14, FinanceHubState.MUTED, true);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView amount = h.label(value, 15, FinanceHubState.INK, true);
        amount.setGravity(Gravity.RIGHT);
        row.addView(amount, new LinearLayout.LayoutParams(-2, -2));
        if (click != null) row.setOnClickListener(click);
        if (divider) {
            View line = new View(h);
            line.setBackgroundColor(BORDER);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, h.dp(1));
            lineLp.topMargin = h.dp(10);
            root.addView(line, lineLp);
        }
    }

    private static void editThreshold(FinanceHubActivity h, String key, String label, long old) {
        EditText value = new EditText(h);
        value.setInputType(InputType.TYPE_CLASS_NUMBER);
        value.setText(String.valueOf(old));
        value.setSelectAllOnFocus(true);
        new AlertDialog.Builder(h).setTitle(label).setMessage("Applies to new submissions. Expenses already waiting keep their route.")
                .setView(value).setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    long next;
                    try { next = Long.parseLong(value.getText().toString().replace(",", "").trim()); }
                    catch (Exception ex) { Toast.makeText(h, "Enter a whole FCFA amount.", Toast.LENGTH_LONG).show(); return; }
                    if (next < 0) { Toast.makeText(h, "The threshold cannot be negative.", Toast.LENGTH_LONG).show(); return; }
                    saveThreshold(h, key, label, old, next);
                }).show();
    }

    private static void saveThreshold(FinanceHubActivity h, String key, String label, long old, long next) {
        if (old == next) return;
        SessionManager session = new SessionManager(h);
        String auditId = UUID.randomUUID().toString();
        long at = System.currentTimeMillis();
        Map<String,Object> policy = new HashMap<>();
        policy.put("id", "policy"); policy.put(key, next); policy.put("updatedAt", at); policy.put("updatedBy", session.getUserUid());
        Map<String,Object> audit = audit(h, auditId, "threshold", label, String.valueOf(old), String.valueOf(next), at, session);
        String farm = String.valueOf(h.farm);
        FirebaseFirestore fs = FirebaseFirestore.getInstance();
        new Thread(() -> {
            try {
                com.google.firebase.firestore.WriteBatch batch = fs.batch();
                batch.set(fs.collection("farms").document(farm).collection("expense_settings").document("policy"), policy, com.google.firebase.firestore.SetOptions.merge());
                batch.set(fs.collection("farms").document(farm).collection("expense_policy_audit").document(auditId), audit);
                Tasks.await(batch.commit(), 30, TimeUnit.SECONDS);
                ExpensePolicy.updateCachedSetting(h, h.farm, key, next);
                h.runOnUiThread(() -> { Toast.makeText(h, label + " updated for new submissions.", Toast.LENGTH_LONG).show(); render(h); });
            } catch (Exception error) { h.runOnUiThread(() -> Toast.makeText(h, "Could not save threshold. No change was applied.", Toast.LENGTH_LONG).show()); }
        }, "expense-policy-threshold-save").start();
    }

    private static Map<String,Object> audit(FinanceHubActivity h, String id, String type, String target, String old, String next, long at, SessionManager session) {
        Map<String,Object> row = new HashMap<>(); row.put("id", id); row.put("farmId", h.farm); row.put("type", type); row.put("target", target); row.put("oldValue", old); row.put("newValue", next); row.put("changedBy", session.getUserUid()); row.put("changedByName", session.getUserName()); row.put("capacity", h.capacity); row.put("changedAt", at); return row;
    }
    private static LinearLayout cardText(FinanceHubActivity h, String symbol, String text, int size, int color, int bg) {
        LinearLayout card = new LinearLayout(h);
        card.setGravity(Gravity.TOP);
        card.setPadding(h.dp(18), h.dp(18), h.dp(18), h.dp(18));
        card.setBackground(surface(h, bg, 0xffead9a8, 22));
        TextView icon = h.label(symbol, size + 1, color, true);
        icon.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        card.addView(icon, new LinearLayout.LayoutParams(h.dp(18), -2));
        TextView body = h.label(text, size, color, true);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(0, -2, 1);
        bodyLp.leftMargin = h.dp(14);
        card.addView(body, bodyLp);
        return card;
    }
    private static GradientDrawable surface(FinanceHubActivity h, int fill, int stroke, int radius) { GradientDrawable d = h.bg(fill, radius); d.setStroke(h.dp(1), stroke); return d; }
    private static String flags(ExpenseCategoryEntity e) { List<String> f = new ArrayList<>(); if (e.lotAllocatable) f.add("lot/block allocatable"); if (e.evidenceRequired) f.add("evidence required"); if ("TRAVEL".equals(e.key)) f.add("hybrid rates + receipts"); if ("OTHER".equals(e.key)) f.add("never auto-approved"); if (!e.active) f.add("deactivated"); return f.isEmpty() ? "" : " · " + String.join(" · ", f); }
    private static String accountLabel(String code) { if (code.startsWith("611") || code.startsWith("612")) return "Transports"; if (code.startsWith("621")) return "Sous-traitance"; if (code.startsWith("661")) return "Rémunérations"; if (code.startsWith("632")) return "Rémunérations d’intermédiaires"; if (code.startsWith("628")) return "Télécommunications"; if (code.startsWith("604")) return "Achats stockés"; if (code.startsWith("605")) return "Autres achats"; if (code.startsWith("622")) return "Locations"; if (code.startsWith("624")) return "Entretien et réparations"; if (code.startsWith("641")) return "Impôts et taxes"; if (code.startsWith("664")) return "Charges sociales"; if (code.startsWith("627")) return "Publicité"; return "SYSCOHADA"; }
    private static int iconFor(String key) { if (key.contains("TRANSPORT")) return com.afrinuts.farmos.R.drawable.ic_expense_transport; if (key.contains("FUEL")) return com.afrinuts.farmos.R.drawable.ic_expense_fuel; if (key.contains("SALAR") || key.contains("LABOUR")) return com.afrinuts.farmos.R.drawable.ic_person; if (key.contains("TRAVEL")) return com.afrinuts.farmos.R.drawable.ic_calendar; if (key.contains("INSPECTION") || key.contains("PROFESSIONAL")) return com.afrinuts.farmos.R.drawable.ic_certificate; if (key.contains("FARM")) return com.afrinuts.farmos.R.drawable.ic_nav_sprout; if (key.contains("PHONE")) return com.afrinuts.farmos.R.drawable.ic_phone; if (key.equals("OTHER") || key.contains("BANK") || key.contains("TAX")) return com.afrinuts.farmos.R.drawable.ic_audit_receipt; return com.afrinuts.farmos.R.drawable.ic_photo_expense; }
    private static boolean sandyIcon(String key) { return key.contains("LAND") || key.contains("FUEL") || key.contains("PHONE") || key.equals("OTHER") || key.contains("BANK") || key.contains("TAX") || key.contains("RENT") || key.contains("SECURITY"); }

    private static final class AccountCodePillSpan extends ReplacementSpan {
        private final int horizontalPadding;
        private final int verticalPadding;
        private final int background;
        private final int foreground;

        AccountCodePillSpan(int horizontalPadding, int verticalPadding, int background, int foreground) {
            this.horizontalPadding = horizontalPadding;
            this.verticalPadding = verticalPadding;
            this.background = background;
            this.foreground = foreground;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                paint.getFontMetricsInt(fm);
                fm.ascent -= verticalPadding;
                fm.top -= verticalPadding;
                fm.descent += verticalPadding;
                fm.bottom += verticalPadding;
            }
            return Math.round(paint.measureText(text, start, end)) + horizontalPadding * 2;
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            float pillTop = y + fm.ascent - verticalPadding;
            float pillBottom = y + fm.descent + verticalPadding;
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(background);
            canvas.drawRoundRect(new RectF(x, pillTop, x + getSize(paint, text, start, end, null), pillBottom), (pillBottom - pillTop) / 2f, (pillBottom - pillTop) / 2f, fill);
            int oldColor = paint.getColor();
            paint.setColor(foreground);
            canvas.drawText(text, start, end, x + horizontalPadding, y, paint);
            paint.setColor(oldColor);
        }
    }
}
