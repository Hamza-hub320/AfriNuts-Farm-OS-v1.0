package com.afrinuts.farmos.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.afrinuts.farmos.MainActivity;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.analytics.AnalyticsHubActivity;
import com.afrinuts.farmos.ui.compliance.ComplianceHubActivity;
import com.afrinuts.farmos.ui.farm.FarmHubActivity;
import com.afrinuts.farmos.ui.finance.FinanceHubActivity;
import com.afrinuts.farmos.ui.notifications.NotificationBell;

public abstract class BaseHubActivity extends BaseActivity {
    private android.widget.TextView notificationBadge;

    protected void wireNotificationBell(int viewId) {
        android.widget.ImageButton bell = findViewById(viewId);
        notificationBadge = NotificationBell.wire(this, bell);
        NotificationBell.refresh(this, notificationBadge);
    }

    @Override protected void onResume() {
        super.onResume();
        NotificationBell.refresh(this, notificationBadge);
    }

    // Bottom Navigation Views
    private LinearLayout navHome;
    private LinearLayout navFarm;
    private LinearLayout navFinance;
    private LinearLayout navAnalytics;
    private LinearLayout navCompliance;
    private LinearLayout navPlant;

    private ImageView navHomeIcon;
    private ImageView navFarmIcon;
    private ImageView navFinanceIcon;
    private ImageView navAnalyticsIcon;
    private ImageView navComplianceIcon;
    private ImageView navPlantIcon;

    private TextView navHomeText;
    private TextView navFarmText;
    private TextView navFinanceText;
    private TextView navAnalyticsText;
    private TextView navComplianceText;
    private TextView navPlantText;

    private CardView bottomNavCard;

    // Scroll tracking
    private int lastScrollY = 0;
    private boolean isNavbarVisible = true;
    private static final int HIDE_THRESHOLD = 20; // Minimum scroll distance to trigger hide

    // Current selected tab
    protected int currentNavItem = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        setContentView(getLayoutResourceId());
        initBottomNavigation();
        setupBottomNavigation();
        onHubCreate(savedInstanceState);
    }

    protected abstract int getLayoutResourceId();
    protected abstract void onHubCreate(Bundle savedInstanceState);
    protected abstract int getCurrentNavItem();

    /**
     * Call this method to attach scroll listener to a RecyclerView
     */
    protected void attachScrollListenerToRecyclerView(RecyclerView recyclerView) {
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                handleScroll(dy);
            }
        });
    }

    /**
     * Call this method to attach scroll listener to a ViewPager2
     */
    protected void attachScrollListenerToViewPager(ViewPager2 viewPager) {
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                super.onPageScrolled(position, positionOffset, positionOffsetPixels);
            }
        });

        // Also listen for nested scrolling
        viewPager.getChildAt(0).setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                int dy = scrollY - oldScrollY;
                handleScroll(dy);
            }
        });
    }

    /**
     * Handle scroll direction to show/hide navbar
     */
    private void handleScroll(int dy) {
        if (dy > HIDE_THRESHOLD && isNavbarVisible) {
            // Scrolling down - hide navbar
            hideNavbar();
        } else if (dy < -HIDE_THRESHOLD && !isNavbarVisible) {
            // Scrolling up - show navbar
            showNavbar();
        }
    }

    /**
     * Hide the bottom navigation bar with animation
     */
    private void hideNavbar() {
        if (!isNavbarVisible || bottomNavCard == null) return;

        isNavbarVisible = false;
        bottomNavCard.animate()
                .translationY(bottomNavCard.getHeight() + 50)
                .setDuration(250)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        bottomNavCard.setVisibility(View.INVISIBLE);
                    }
                })
                .start();
    }

    /**
     * Show the bottom navigation bar with animation
     */
    private void showNavbar() {
        if (isNavbarVisible || bottomNavCard == null) return;

        bottomNavCard.setVisibility(View.VISIBLE);
        bottomNavCard.animate()
                .translationY(0)
                .setDuration(250)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();

        isNavbarVisible = true;
    }

    /**
     * Reset navbar visibility (call this when refreshing content)
     */
    protected void resetNavbarVisibility() {
        if (!isNavbarVisible && bottomNavCard != null) {
            bottomNavCard.setVisibility(View.VISIBLE);
            bottomNavCard.setTranslationY(0);
            isNavbarVisible = true;
        }
    }

    /** Shows or hides the shared navigation immediately for full-screen detail screens. */
    protected void setNavbarVisibleImmediately(boolean visible) {
        if (bottomNavCard == null) return;
        bottomNavCard.animate().cancel();
        bottomNavCard.setTranslationY(0);
        bottomNavCard.setVisibility(visible ? View.VISIBLE : View.GONE);
        isNavbarVisible = visible;
    }

    private void initBottomNavigation() {
        bottomNavCard = findViewById(R.id.bottomNavCard);
        navHome = findViewById(R.id.navHome);
        navFarm = findViewById(R.id.navFarm);
        navFinance = findViewById(R.id.navFinance);
        navAnalytics = findViewById(R.id.navAnalytics);
        navCompliance = findViewById(R.id.navCompliance);
        navPlant = findViewById(R.id.navPlant);

        navHomeIcon = findViewById(R.id.navHomeIcon);
        navFarmIcon = findViewById(R.id.navFarmIcon);
        navFinanceIcon = findViewById(R.id.navFinanceIcon);
        navAnalyticsIcon = findViewById(R.id.navAnalyticsIcon);
        navComplianceIcon = findViewById(R.id.navComplianceIcon);
        navPlantIcon = findViewById(R.id.navPlantIcon);

        navHomeText = findViewById(R.id.navHomeText);
        navFarmText = findViewById(R.id.navFarmText);
        navFinanceText = findViewById(R.id.navFinanceText);
        navAnalyticsText = findViewById(R.id.navAnalyticsText);
        navComplianceText = findViewById(R.id.navComplianceText);
        navPlantText = findViewById(R.id.navPlantText);
        if (navAnalyticsText != null) navAnalyticsText.setText("Reports");
        if (navComplianceText != null) navComplianceText.setText("Certs");

        // Initially visible
        bottomNavCard.setVisibility(View.VISIBLE);
        bottomNavCard.setTranslationY(0);
        isNavbarVisible = true;
        lastScrollY = 0;
    }

    private void setupBottomNavigation() {
        currentNavItem = getCurrentNavItem();
        updateNavSelection(currentNavItem);

        if (navHome != null) navHome.setOnClickListener(v -> navigateTo(MainActivity.class, 0));
        if (navFarm != null) navFarm.setOnClickListener(v -> navigateTo(FarmHubActivity.class, 1));
        if (navFinance != null) navFinance.setOnClickListener(v -> navigateTo(FinanceHubActivity.class, 2));
        if (navAnalytics != null) navAnalytics.setOnClickListener(v -> navigateTo(AnalyticsHubActivity.class, 3));
        if (navCompliance != null) navCompliance.setOnClickListener(v -> navigateTo(ComplianceHubActivity.class, 4));
        if (navPlant != null) navPlant.setOnClickListener(v -> navigateTo(com.afrinuts.farmos.ui.plant.PlantHubActivity.class, 5));
    }

    private void navigateTo(Class<?> targetActivity, int targetNavItem) {
        if (currentNavItem == targetNavItem) return;
        String roles = "";
        if (targetNavItem == 5) {
            android.os.StrictMode.ThreadPolicy previous = android.os.StrictMode.getThreadPolicy();
            try {
                android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder(previous).permitAll().build());
                com.afrinuts.farmos.data.local.entity.UserEntity user = com.afrinuts.farmos.data.local.database.AppDatabase
                        .getInstance(this).userDao().getUserByUid(sessionManager.getUserUid());
                if (user != null) roles = user.getBusinessRoles();
            } catch (Exception ignored) { }
            finally { android.os.StrictMode.setThreadPolicy(previous); }
        }
        if (!com.afrinuts.farmos.utils.AccessMap.canOpenHub(targetNavItem, sessionManager.getUserRole(), roles)) {
            android.widget.Toast.makeText(this, com.afrinuts.farmos.utils.AccessMap.hubDeniedMessage(targetNavItem), android.widget.Toast.LENGTH_LONG).show();
            return;
        }

        Intent intent = new Intent(this, targetActivity);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    protected void updateNavSelection(int selectedPosition) {
        boolean tablet = getResources().getConfiguration().smallestScreenWidthDp >= 600;
        boolean financeAllowed=com.afrinuts.farmos.utils.AccessMap.canOpenHub(2,sessionManager.getUserRole());
        if (navFinance != null) navFinance.setVisibility((tablet || financeAllowed) ? View.VISIBLE : View.GONE);
        setNavItemState(navHome, navHomeIcon, navHomeText, selectedPosition == 0);
        setNavItemState(navFarm, navFarmIcon, navFarmText, selectedPosition == 1);
        setNavItemState(navFinance, navFinanceIcon, navFinanceText, selectedPosition == 2);
        setNavItemState(navAnalytics, navAnalyticsIcon, navAnalyticsText, selectedPosition == 3);
        if (navAnalytics != null) navAnalytics.setVisibility(sessionManager.canViewAnalytics() ? View.VISIBLE : View.GONE);
        setNavItemState(navCompliance, navComplianceIcon, navComplianceText, selectedPosition == 4);
        setNavItemState(navPlant, navPlantIcon, navPlantText, selectedPosition == 5);
        applyNavGeometry();
    }

    private void setNavItemState(LinearLayout item, ImageView icon, TextView label, boolean active) {
        // Some secondary screens, such as Weather, intentionally expose only a subset of hub tabs.
        if (item == null || icon == null || label == null) return;
        int inactive = 0xFFC9C2B4;
        item.setOrientation(active ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        item.setGravity(android.view.Gravity.CENTER);
        int horizontalPadding = active ? dp(16) : 0;
        item.setPadding(horizontalPadding, 0, horizontalPadding, 0);
        item.setBackgroundResource(active ? R.drawable.bg_nav_active_pill : 0);
        label.setVisibility(active ? View.VISIBLE : View.GONE);
        label.setTextSize(14);
        label.setTypeface(Typeface.create(ResourcesCompat.getFont(this, R.font.manrope_extrabold), Typeface.NORMAL));
        label.setTextColor(active ? android.graphics.Color.WHITE : inactive);
        label.setAlpha(1f);
        LinearLayout.LayoutParams labelParams = (LinearLayout.LayoutParams) label.getLayoutParams();
        labelParams.topMargin = 0;
        labelParams.setMarginStart(active ? dp(7) : 0);
        label.setLayoutParams(labelParams);
        ViewGroup.LayoutParams iconParams = icon.getLayoutParams();
        iconParams.width = dp(20);
        iconParams.height = dp(20);
        icon.setLayoutParams(iconParams);
        icon.setColorFilter(active ? android.graphics.Color.WHITE : inactive);
        item.setLayoutParams(new LinearLayout.LayoutParams(
                active ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(44), dp(48)));
    }

    /** Presentation role; access checks always use the signed-in session. */
    protected com.afrinuts.farmos.data.local.entity.UserEntity.UserRole navigationPresentationRole() {
        return sessionManager.getUserRole();
    }

    protected boolean showAnalyticsInNavigation() {
        return sessionManager.canViewAnalytics();
    }

    private void applyNavGeometry() {
        if (navHome == null || !(navHome.getParent() instanceof android.widget.LinearLayout)) return;
        android.widget.LinearLayout row = (android.widget.LinearLayout) navHome.getParent();
        row.setPadding(dp(6), dp(6), dp(6), dp(6));
        row.removeAllViews();
        android.widget.LinearLayout.LayoutParams gap = new android.widget.LinearLayout.LayoutParams(0, 1, 1f);
        android.widget.LinearLayout[] items = getResources().getConfiguration().smallestScreenWidthDp >= 600
                ? new android.widget.LinearLayout[]{navHome, navFarm, navFinance, navAnalytics, navCompliance, navPlant}
                : com.afrinuts.farmos.utils.AccessMap.canOpenHub(2,navigationPresentationRole())
                    ? new android.widget.LinearLayout[]{navHome, navFarm, navFinance, navAnalytics, navCompliance, navPlant}
                    : new android.widget.LinearLayout[]{navHome, navFarm, navAnalytics, navCompliance, navPlant};
        if (navigationPresentationRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FORKLIFT_OPERATOR
                || navigationPresentationRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.OPERATOR) {
            items = new android.widget.LinearLayout[]{navHome, navPlant};
        }
        if (navigationPresentationRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR) {
            items = new android.widget.LinearLayout[]{navHome, navFarm, navPlant};
        }
        if (navigationPresentationRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.QC_OFFICER) {
            items = new android.widget.LinearLayout[]{navHome, navPlant, navAnalytics};
        }
        if (navigationPresentationRole() == com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.FIELD_OFFICER) {
            items = new android.widget.LinearLayout[]{navHome, navFarm};
        }
        if (!showAnalyticsInNavigation()) {
            java.util.ArrayList<android.widget.LinearLayout> allowed = new java.util.ArrayList<>();
            for (android.widget.LinearLayout item : items) if (item != navAnalytics) allowed.add(item);
            items = allowed.toArray(new android.widget.LinearLayout[0]);
        }
        row.setWeightSum(items.length - 1f);
        for (int i = 0; i < items.length; i++) {
            android.widget.LinearLayout item = items[i];
            boolean active = item == navHome && navHomeText.getVisibility() == View.VISIBLE
                    || item == navFarm && navFarmText.getVisibility() == View.VISIBLE
                    || item == navFinance && navFinanceText.getVisibility() == View.VISIBLE
                    || item == navAnalytics && navAnalyticsText.getVisibility() == View.VISIBLE
                    || item == navCompliance && navComplianceText.getVisibility() == View.VISIBLE
                    || item == navPlant && navPlantText.getVisibility() == View.VISIBLE;
            item.setVisibility(View.VISIBLE);
            item.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                    active ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(44), dp(48)));
            row.addView(item);
            if (i < items.length - 1)
                row.addView(new android.widget.Space(this), new android.widget.LinearLayout.LayoutParams(gap));
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

}
