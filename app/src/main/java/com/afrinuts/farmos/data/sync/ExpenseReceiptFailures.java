package com.afrinuts.farmos.data.sync;

import android.content.Context;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.storage.StorageException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** Stable queue codes and plain-language receipt retry messages. */
public final class ExpenseReceiptFailures {
    public static final String CONTENT_CHANGED = "RECEIPT_CONTENT_CHANGED";
    public static final String RECORD_DENIED = "RECEIPT_RECORD_DENIED";
    public static final String FILE_MISSING = "RECEIPT_FILE_MISSING";
    public static final String UPLOAD_DENIED = "RECEIPT_UPLOAD_DENIED";
    public static final String NETWORK = "RECEIPT_NETWORK";
    public static final String UPLOAD_FAILED = "RECEIPT_UPLOAD_FAILED";
    private static final String SEPARATOR = " | ";

    private ExpenseReceiptFailures() {}

    public static String encode(String code, String explanation) { return code + SEPARATOR + explanation; }
    public static boolean isReceiptFailure(String value) { return value != null && value.startsWith("RECEIPT_"); }
    public static String code(String value) {
        if (!isReceiptFailure(value)) return "";
        int end = value.indexOf(SEPARATOR);
        return end < 0 ? value : value.substring(0, end);
    }
    public static String userMessage(String value, String expenseName) {
        String name = expenseName == null || expenseName.trim().isEmpty() ? "This expense" : expenseName.trim();
        switch (code(value)) {
            case CONTENT_CHANGED: return name + ": the server refused the receipt-only change because submitted details changed. Restore the submitted details, then retry.";
            case RECORD_DENIED: return name + ": the server refused the receipt record change, so the receipt was not sent. Sign in as the recorder and retry.";
            case FILE_MISSING: return name + ": the receipt file is missing on this device. Attach it again from this expense.";
            case UPLOAD_DENIED: return name + ": receipt upload was denied. Sign in as the recorder and retry.";
            case NETWORK: return name + ": the receipt upload could not reach the server. Check the connection and retry.";
            case UPLOAD_FAILED: return name + ": the receipt upload did not finish. Retry or attach the receipt again.";
            default: return value == null || value.isEmpty() ? name + ": the receipt upload did not finish." : value;
        }
    }

    /** Prevents the lifecycle poll and the sync listener from showing the same failure twice. */
    public static boolean shouldShowFailureToast(Context context,String expenseId,String failureValue) {
        String key=(expenseId==null?"unknown":expenseId)+"_"+code(failureValue);
        android.content.SharedPreferences prefs=context.getSharedPreferences("expense_receipt_failure_toasts",Context.MODE_PRIVATE);
        long now=System.currentTimeMillis(),last=prefs.getLong(key,0);
        if(last>0&&now-last<30000)return false;
        prefs.edit().putLong(key,now).apply();
        return true;
    }

    public static String classify(Throwable error) {
        String message = message(error);
        if (message.contains("Submitted expense content changed locally")) return CONTENT_CHANGED;
        if (message.contains("Expense receipt file is missing")
                || message.contains("local file is unavailable")) return FILE_MISSING;
        if (hasStorageError(error, StorageException.ERROR_NOT_AUTHORIZED)
                || hasStorageError(error, StorageException.ERROR_NOT_AUTHENTICATED)) return UPLOAD_DENIED;
        if (message.contains("PERMISSION_DENIED")) return RECORD_DENIED;
        if (isNetworkFailure(error)) return NETWORK;
        return UPLOAD_FAILED;
    }

    public static boolean isNetworkFailure(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof SocketTimeoutException || current instanceof UnknownHostException) return true;
            if (current instanceof FirebaseFirestoreException) {
                FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) current).getCode();
                if (code == FirebaseFirestoreException.Code.UNAVAILABLE || code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) return true;
            }
            if (current instanceof StorageException) {
                int code = ((StorageException) current).getErrorCode();
                if (code == StorageException.ERROR_RETRY_LIMIT_EXCEEDED) return true;
            }
            if (current instanceof FileNotFoundException) return false;
        }
        return false;
    }

    private static boolean hasStorageError(Throwable error, int expected) {
        for (Throwable current = error; current != null; current = current.getCause())
            if (current instanceof StorageException && ((StorageException) current).getErrorCode() == expected) return true;
        return false;
    }
    private static String message(Throwable error) {
        for (Throwable current = error; current != null; current = current.getCause())
            if (current.getMessage() != null) return current.getMessage();
        return "";
    }
}
