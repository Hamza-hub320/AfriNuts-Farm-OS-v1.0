package com.afrinuts.farmos.ui.compliance;

import android.content.Context;
import android.content.DialogInterface;

import androidx.appcompat.app.AlertDialog;

import com.afrinuts.farmos.utils.AccessMap;

/** Shared last-mile guard for every Certs create and edit dialog. */
final class CertsEditGuard {
    private CertsEditGuard() { }

    static boolean canEdit(Context context) {
        return context != null && new com.afrinuts.farmos.utils.SessionManager(context).canEditCerts();
    }

    static AlertDialog deniedDialog(Context context) {
        return new AlertDialog.Builder(context)
                .setMessage(AccessMap.certsEditDeniedMessage())
                .setPositiveButton("Close", (DialogInterface dialog, int which) -> dialog.dismiss())
                .create();
    }

    static void showDenied(Context context) {
        if (context != null) deniedDialog(context).show();
    }
}
