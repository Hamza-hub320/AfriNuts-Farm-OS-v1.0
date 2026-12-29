package com.afrinuts.farmos.ui.traceability;

import android.content.Intent;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.BatchTraceabilityEntity;
import com.afrinuts.farmos.data.remote.PortalApiClient;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;

public class TraceabilityAdapter extends RecyclerView.Adapter<TraceabilityAdapter.TraceabilityViewHolder> {

    private List<BatchTraceabilityEntity> traceabilities;
    private OnTraceabilityClickListener listener;
    private long selectedTraceabilityId = -1;
    private boolean tabletMode;
    private Map<String, String> productTypes = new HashMap<>();
    private Map<String, PortalApiClient.SaleOfferBatch> saleOffers = new HashMap<>();
    private Map<String, String> statuses = new HashMap<>();
    private Map<String, String> displayStatuses = new HashMap<>();
    private String currentFilter = "ALL";

    public interface OnTraceabilityClickListener {
        void onTraceabilityClick(BatchTraceabilityEntity traceability);
    }

    public TraceabilityAdapter(List<BatchTraceabilityEntity> traceabilities, OnTraceabilityClickListener listener) {
        this.traceabilities = traceabilities != null ? traceabilities : new ArrayList<>();
        this.listener = listener;
    }

    @NonNull
    @Override
    public TraceabilityViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_traceability, parent, false);
        return new TraceabilityViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TraceabilityViewHolder holder, int position) {
        BatchTraceabilityEntity traceability = traceabilities.get(position);
        holder.bind(traceability, listener, traceability.getId() == selectedTraceabilityId,
                tabletMode, productTypes, saleOffers, statuses, displayStatuses, currentFilter);
    }

    @Override
    public int getItemCount() {
        return traceabilities != null ? traceabilities.size() : 0;
    }

    // ✅ Method for TraceabilityFragment
    public void updateTraceabilities(List<BatchTraceabilityEntity> newTraceabilities) {
        this.traceabilities = newTraceabilities != null ? newTraceabilities : new ArrayList<>();
        notifyDataSetChanged();
    }

    // ✅ Method for MasterTraceabilityDetailActivity
    public void updateBatches(List<BatchTraceabilityEntity> newTraceabilities) {
        this.traceabilities = newTraceabilities != null ? newTraceabilities : new ArrayList<>();
        notifyDataSetChanged();
    }

    // ✅ Set data method (alternative)
    public void setData(List<BatchTraceabilityEntity> newTraceabilities) {
        this.traceabilities = newTraceabilities != null ? newTraceabilities : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setSelectedTraceabilityId(long id) {
        selectedTraceabilityId = id;
        notifyDataSetChanged();
    }

    public void setTabletMode(boolean tabletMode) {
        this.tabletMode = tabletMode;
        notifyDataSetChanged();
    }

    public void setProductTypes(Map<String, String> productTypes) {
        this.productTypes = productTypes != null ? productTypes : new HashMap<>();
        notifyDataSetChanged();
    }

    public void setSaleOffers(Map<String, PortalApiClient.SaleOfferBatch> saleOffers) {
        this.saleOffers = saleOffers != null ? saleOffers : new HashMap<>();
        notifyDataSetChanged();
    }

    public void setStatuses(Map<String, String> statuses) {
        this.statuses = statuses != null ? statuses : new HashMap<>();
        notifyDataSetChanged();
    }

    public void setDisplayStatuses(Map<String, String> displayStatuses) {
        this.displayStatuses = displayStatuses != null ? displayStatuses : new HashMap<>();
        notifyDataSetChanged();
    }

    public void setCurrentFilter(String currentFilter) {
        this.currentFilter = currentFilter == null ? "ALL" : currentFilter;
        notifyDataSetChanged();
    }

    static class TraceabilityViewHolder extends RecyclerView.ViewHolder {

        private TextView tvBatchNumber;
        private TextView tvGrade;
        private TextView tvDate;
        private TextView tvWeight;
        private TextView tvBuyer;
        private TextView tvStatus;
        private TextView tvProductType;
        private View offerInfo;
        private TextView tvOfferBuyer;
        private TextView tvOfferStatus;
        private TextView tvOfferPrice;
        private TextView tvOfferWeight;
        private CardView cardView;

        private SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());

        TraceabilityViewHolder(@NonNull View itemView) {
            super(itemView);
            tvBatchNumber = itemView.findViewById(R.id.tvBatchNumber);
            tvGrade = itemView.findViewById(R.id.tvGrade);
            tvDate = itemView.findViewById(R.id.tvDate);
            tvWeight = itemView.findViewById(R.id.tvWeight);
            tvBuyer = itemView.findViewById(R.id.tvBuyer);
            tvStatus = itemView.findViewById(R.id.tvStatus);
            cardView = itemView.findViewById(R.id.cardView);

            LinearLayout content = (LinearLayout) cardView.getChildAt(0);
            LinearLayout gradeRow = (LinearLayout) tvGrade.getParent();
            int gradeIndex = gradeRow.indexOfChild(tvGrade);
            if (gradeIndex + 1 < gradeRow.getChildCount()
                    && gradeRow.getChildAt(gradeIndex + 1) instanceof TextView) {
                ((TextView) gradeRow.getChildAt(gradeIndex + 1)).setText(" · ");
            }
            tvProductType = new TextView(itemView.getContext());
            tvProductType.setTextSize(10);
            tvProductType.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            tvProductType.setPadding(dp(8), dp(2), dp(8), dp(2));
            LinearLayout.LayoutParams productParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            productParams.leftMargin = dp(6);
            gradeRow.addView(tvProductType, Math.min(gradeIndex + 2, gradeRow.getChildCount()), productParams);

            LinearLayout offerLayout = new LinearLayout(itemView.getContext());
            offerLayout.setOrientation(LinearLayout.VERTICAL);
            offerInfo = offerLayout;
            LinearLayout.LayoutParams offerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            offerParams.topMargin = dp(8);
            offerLayout.setLayoutParams(offerParams);
            offerLayout.setVisibility(View.GONE);
            View divider = new View(itemView.getContext());
            divider.setBackgroundColor(0xFFE9E1CF);
            offerLayout.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

            LinearLayout buyerRow = new LinearLayout(itemView.getContext());
            buyerRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams buyerRowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            buyerRowParams.topMargin = dp(7);
            offerLayout.addView(buyerRow, buyerRowParams);
            tvOfferBuyer = offerTextView(12, true);
            buyerRow.addView(tvOfferBuyer, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tvOfferStatus = offerTextView(10, true);
            tvOfferStatus.setPadding(dp(8), dp(3), dp(8), dp(3));
            buyerRow.addView(tvOfferStatus);

            LinearLayout detailRow = new LinearLayout(itemView.getContext());
            detailRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams detailRowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            detailRowParams.topMargin = dp(4);
            offerLayout.addView(detailRow, detailRowParams);
            tvOfferPrice = offerTextView(11.5f, true);
            detailRow.addView(tvOfferPrice, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tvOfferWeight = offerTextView(11.5f, true);
            detailRow.addView(tvOfferWeight);
            content.addView(offerLayout);
        }

        private TextView offerTextView(float sizeSp, boolean bold) {
            TextView text = new TextView(itemView.getContext());
            text.setTextSize(sizeSp);
            text.setTextColor(0xFF59544C);
            text.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
            return text;
        }

        private int dp(int value) {
            return Math.round(value * itemView.getResources().getDisplayMetrics().density);
        }

        void bind(BatchTraceabilityEntity traceability, OnTraceabilityClickListener listener,
                  boolean selected, boolean tabletMode, Map<String, String> productTypes,
                  Map<String, PortalApiClient.SaleOfferBatch> saleOffers, Map<String, String> statuses,
                  Map<String, String> displayStatuses, String currentFilter) {
            tvBatchNumber.setText((tabletMode ? "" : "#") + traceability.getBatchNumber());
            tvGrade.setText(traceability.getQualityGrade() != null ?
                    traceability.getQualityGrade() : "—");
            tvDate.setText(traceability.getFormattedProcessingDate());
            tvWeight.setText(traceability.getFormattedWeight());

            String productType = productTypes.get(traceability.getBatchNumber());
            if (traceability.getKernelWeightKg() > 0) productType = "KERNEL";
            String idKey = traceability.getQualityBatchId() == null ? "" : String.valueOf(traceability.getQualityBatchId());
            PortalApiClient.SaleOfferBatch offer = TraceabilityFragment.offerFor(saleOffers, traceability.getBatchNumber(), idKey);
            if ((productType == null || productType.trim().isEmpty())
                    && "SALE_OFFERED".equals(currentFilter) && offer != null) {
                productType = offer.productType;
            }
            if (productType == null || productType.trim().isEmpty()) {
                tvProductType.setVisibility(View.GONE);
            } else {
                boolean kernel = "KERNEL".equalsIgnoreCase(productType.trim());
                tvProductType.setText(kernel ? "Kernel" : "RCN");
                tvProductType.setTextColor(kernel ? 0xFF855D16 : 0xFF0A5530);
                tvProductType.setBackground(roundedBackground(kernel ? 0xFFF6EBD6 : 0xFFE2F0E8));
                tvProductType.setVisibility(View.VISIBLE);
            }

            String buyer = offer != null && offer.buyerName != null && !offer.buyerName.trim().isEmpty()
                    ? offer.buyerName : traceability.getBuyer();
            tvBuyer.setText(buyer == null || buyer.trim().isEmpty() ? "No buyer" : buyer);

            // Match the mutually-exclusive state used by the list filters.
            String derivedStatus = statuses.getOrDefault(traceability.getBatchNumber(), statuses.getOrDefault(idKey, "IN_STORE"));
            tvStatus.setVisibility(View.VISIBLE);
            String displayStatus = displayStatuses.getOrDefault(traceability.getBatchNumber(), displayStatuses.getOrDefault(idKey, derivedStatus.replace('_', ' ')));
            tvStatus.setText("HELD".equals(derivedStatus) ? "HELD — FAIL" : "DISPOSED".equals(derivedStatus) ? "DISPOSED" : displayStatus);
            if ("HELD".equals(derivedStatus) || "DISPOSED".equals(derivedStatus)) {
                tvStatus.setTextColor(0xFFB3402A);
                tvStatus.setBackground(roundedBackground(0xFFF8E4DD));
            } else if ("EXPORTED".equals(derivedStatus) || "PACKED".equals(derivedStatus)) {
                tvStatus.setTextColor(0xFF0A5530);
                tvStatus.setBackgroundResource(R.drawable.bg_traceability_status_exported);
            } else if ("PROCESSING".equals(derivedStatus)) {
                tvStatus.setTextColor(0xFF0A5530);
                tvStatus.setBackgroundResource(R.drawable.bg_traceability_status_exported);
            } else {
                tvStatus.setTextColor(0xFF8A6414);
                tvStatus.setBackgroundResource(R.drawable.bg_traceability_status_processing);
            }

            if (offer == null) {
                offerInfo.setVisibility(View.GONE);
            } else {
                offerInfo.setVisibility(View.VISIBLE);
                tvOfferBuyer.setText(offer.buyerName == null || offer.buyerName.trim().isEmpty()
                        ? "Sale offer" : offer.buyerName);
                String status = offer.status == null ? "PENDING" : offer.status.toUpperCase(Locale.ROOT);
                tvOfferStatus.setText(status);
                if ("ACCEPTED".equals(status)) {
                    tvOfferStatus.setTextColor(0xFF0A5530);
                    tvOfferStatus.setBackgroundResource(R.drawable.bg_traceability_status_exported);
                } else if ("REJECTED".equals(status)) {
                    tvOfferStatus.setTextColor(0xFF9D3026);
                    tvOfferStatus.setBackground(roundedBackground(0xFFF8E4DF));
                } else {
                    tvOfferStatus.setTextColor(0xFF8A6414);
                    tvOfferStatus.setBackgroundResource(R.drawable.bg_traceability_status_processing);
                }
                tvOfferPrice.setText(offer.pricePerKgFcfa > 0
                        ? String.format(Locale.US, "%,.0f FCFA/kg", offer.pricePerKgFcfa) : "");
                tvOfferWeight.setText(offer.saleWeightKg > 0
                        ? String.format(Locale.US, "%,.0f kg", offer.saleWeightKg) : "");
            }

            cardView.setCardBackgroundColor(selected ? 0xFFE1F0E7 : android.graphics.Color.WHITE);
            if (cardView.getChildAt(0) != null) cardView.getChildAt(0).setBackgroundColor(selected ? 0xFFE1F0E7 : android.graphics.Color.WHITE);
            cardView.setOnClickListener(v -> listener.onTraceabilityClick(traceability));
        }

        private GradientDrawable roundedBackground(int color) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(color);
            drawable.setCornerRadius(itemView.getResources().getDisplayMetrics().density * 24f);
            return drawable;
        }
    }
}
