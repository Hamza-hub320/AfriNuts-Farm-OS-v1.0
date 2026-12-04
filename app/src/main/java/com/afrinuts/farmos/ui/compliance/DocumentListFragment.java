package com.afrinuts.farmos.ui.compliance;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.afrinuts.farmos.R;
import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.DocumentEntity;
import com.afrinuts.farmos.data.repository.DocumentRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DocumentListFragment extends Fragment {
    public static final String ARG_SELECTED_DOCUMENT_ID = "selected_document_id";

    public interface OnDocumentSelectedListener {
        void onDocumentSelected(String documentId);
    }

    private RecyclerView recyclerView;
    private DocumentAdapter adapter;
    private ProgressBar progressBar;
    private LinearLayout emptyView;
    private TextView tvEmptyTitle;
    private TextView tvEmptySubtitle;

    private DocumentRepository repository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private long farmId = 1;
    private List<DocumentEntity> documents = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_document_list, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        initViews(view);
        if (isTablet()) {
            GradientDrawable pane = new GradientDrawable();
            pane.setColor(Color.WHITE);
            pane.setCornerRadius(dp(24));
            view.setBackground(pane);
            view.setClipToOutline(true);
            int inset = dp(16);
            recyclerView.setPadding(inset, dp(12), inset, dp(96));
            recyclerView.setClipToPadding(false);
        }
        setupRecyclerView();
        Bundle args = getArguments();
        if (args != null) adapter.setSelectedDocumentId(args.getString(ARG_SELECTED_DOCUMENT_ID));

        executor.execute(() -> {
            try {
                farmId = AppDatabase.getInstance(requireContext()).farmDao().getFirstFarm().getId();
                repository = new DocumentRepository(requireContext(), farmId);
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> loadDocuments());
                }
            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        Toast.makeText(requireContext(), "Error loading documents", Toast.LENGTH_SHORT).show();
                    });
                }
            }
        });
    }

    private void initViews(View view) {
        recyclerView = view.findViewById(R.id.recyclerView);
        progressBar = view.findViewById(R.id.progressBar);
        emptyView = view.findViewById(R.id.emptyView);
        tvEmptyTitle = view.findViewById(R.id.tvEmptyTitle);
        tvEmptySubtitle = view.findViewById(R.id.tvEmptySubtitle);
    }

    private void setupRecyclerView() {
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new DocumentAdapter(documents, document -> {
            if (isTablet()) {
                if (getActivity() instanceof OnDocumentSelectedListener)
                    ((OnDocumentSelectedListener) getActivity()).onDocumentSelected(document.getDocumentId());
            } else {
                Intent intent = new Intent(requireContext(), DocumentDetailActivity.class);
                intent.putExtra(DocumentDetailActivity.EXTRA_DOCUMENT_ID, document.getDocumentId());
                startActivity(intent);
            }
        });
        recyclerView.setAdapter(adapter);
    }

    private void loadDocuments() {
        if (repository == null) return;

        repository.getAllDocuments().observe(getViewLifecycleOwner(), documentList -> {
            documents.clear();
            if (documentList != null) {
                documents.addAll(documentList);
            }

            showLoading(false);

            if (documents.isEmpty()) {
                showEmpty(true);
            } else {
                showEmpty(false);
                adapter.updateDocuments(documents);
                if (isTablet() && adapter.getSelectedDocumentId() == null) {
                    String selectedId = documents.get(0).getDocumentId();
                    adapter.setSelectedDocumentId(selectedId);
                    if (getActivity() instanceof OnDocumentSelectedListener)
                        ((OnDocumentSelectedListener) getActivity()).onDocumentSelected(selectedId);
                }
            }
        });
    }

    private boolean isTablet() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public void showAddDocumentDialog() {
        if (getActivity() == null) return;

        AddDocumentDialog dialog = AddDocumentDialog.newInstance(farmId);
        dialog.setOnDocumentAddedListener(() -> {
            loadDocuments();
            Toast.makeText(requireContext(), "Document added!", Toast.LENGTH_SHORT).show();
        });
        dialog.show(getParentFragmentManager(), "AddDocumentDialog");
    }

    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
        emptyView.setVisibility(View.GONE);
    }

    private void showEmpty(boolean show) {
        emptyView.setVisibility(show ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(show ? View.GONE : View.VISIBLE);
        progressBar.setVisibility(View.GONE);

        if (show) {
            tvEmptyTitle.setText("No Documents");
            tvEmptySubtitle.setText("Add your first document");
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (repository != null) {
            repository.shutdown();
        }
        executor.shutdown();
    }
}
