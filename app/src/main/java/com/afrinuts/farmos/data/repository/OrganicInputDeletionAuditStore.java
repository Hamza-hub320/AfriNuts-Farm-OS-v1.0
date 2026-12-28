package com.afrinuts.farmos.data.repository;

import android.content.Context;

import com.afrinuts.farmos.data.model.OrganicInputDeletionAudit;
import com.google.gson.Gson;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/** Private durable queue for deletion evidence; files remain as the local audit record after sync. */
public final class OrganicInputDeletionAuditStore {
    private static final Gson GSON = new Gson();

    private OrganicInputDeletionAuditStore() {}

    public static File fileFor(Context context, String inputId) {
        return new File(new File(context.getFilesDir(), "organic_input_deletion_audits"), inputId + ".json");
    }

    public static void write(Context context, OrganicInputDeletionAudit audit) throws IOException {
        File destination = fileFor(context, audit.inputId);
        File directory = destination.getParentFile();
        if (directory == null || (!directory.exists() && !directory.mkdirs())) {
            throw new IOException("Could not create the local deletion audit folder");
        }
        File pending = new File(directory, audit.inputId + ".json.pending");
        try (FileWriter writer = new FileWriter(pending, false)) {
            GSON.toJson(audit, writer);
            writer.flush();
        }
        if (!pending.renameTo(destination)) {
            pending.delete();
            throw new IOException("Could not save the local deletion audit");
        }
    }

    public static OrganicInputDeletionAudit read(Context context, String inputId) throws IOException {
        File file = fileFor(context, inputId);
        if (!file.isFile()) throw new IOException("Local deletion audit not found");
        try (FileReader reader = new FileReader(file)) {
            OrganicInputDeletionAudit audit = GSON.fromJson(reader, OrganicInputDeletionAudit.class);
            if (audit == null || !inputId.equals(audit.inputId)) throw new IOException("Local deletion audit is invalid");
            return audit;
        }
    }
}
