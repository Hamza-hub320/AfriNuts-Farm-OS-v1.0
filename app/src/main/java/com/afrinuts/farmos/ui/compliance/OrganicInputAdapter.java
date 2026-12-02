package com.afrinuts.farmos.ui.compliance;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.entity.OrganicInputEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class OrganicInputAdapter extends RecyclerView.Adapter<OrganicInputAdapter.Holder> {
    public interface OnInputClickListener { void onInputClick(OrganicInputEntity input); }
    private final List<OrganicInputEntity> items = new ArrayList<>();
    private final OnInputClickListener listener;
    public OrganicInputAdapter(OnInputClickListener listener) { this.listener = listener; }
    public void setItems(List<OrganicInputEntity> inputs) {
        items.clear(); if (inputs != null) items.addAll(inputs); notifyDataSetChanged();
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_organic_input, parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder h, int position) {
        OrganicInputEntity item = items.get(position);
        h.name.setText(item.getInputName() == null ? "—" : item.getInputName());
        h.type.setText(item.getInputType() == null ? "—" : item.getInputType().getDisplayName());
        String quantity = item.getQuantity() == null ? "—" : String.format(Locale.getDefault(), "%s %s", item.getQuantity(), item.getUnit() == null ? "" : item.getUnit()).trim();
        h.meta.setText(item.getFormattedApplicationDate() + " · " + quantity + " · " + (item.getBlockId() == null ? "Farm-wide" : item.getBlockId()));
        h.compliance.setVisibility(item.isCertificationCompliance() ? View.VISIBLE : View.GONE);
        h.itemView.setOnClickListener(v -> { if (listener != null) listener.onInputClick(item); });
    }
    @Override public int getItemCount() { return items.size(); }
    static class Holder extends RecyclerView.ViewHolder {
        TextView name, type, meta, compliance;
        Holder(View item) { super(item); name=item.findViewById(R.id.tvInputName); type=item.findViewById(R.id.tvInputType); meta=item.findViewById(R.id.tvInputMeta); compliance=item.findViewById(R.id.tvInputCompliance); }
    }
}
