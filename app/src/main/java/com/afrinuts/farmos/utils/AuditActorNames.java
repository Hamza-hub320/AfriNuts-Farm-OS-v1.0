package com.afrinuts.farmos.utils;

import com.afrinuts.farmos.data.local.database.AppDatabase;
import com.afrinuts.farmos.data.local.entity.UserEntity;

/** Resolve an audit field known to contain a user UID on a background thread. */
public final class AuditActorNames {
    private AuditActorNames() {}
    public static String resolveUid(AppDatabase db,String uid) {
        if(uid==null || uid.trim().isEmpty()) return "Unknown user";
        try {
            UserEntity user=db.userDao().getUserByUid(uid);
            if(user!=null) {
                if(user.getName()!=null && !user.getName().trim().isEmpty()) return user.getName().trim();
                if(user.getEmail()!=null && !user.getEmail().trim().isEmpty()) return user.getEmail().trim();
                if(user.getRole()!=null) return user.getRole().getDisplayName();
            }
        } catch(Exception ignored) {}
        return "Unknown user";
    }
}
