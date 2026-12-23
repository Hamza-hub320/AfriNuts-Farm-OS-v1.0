package com.afrinuts.farmos.data.notifications;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One registration per signed-in user and app installation. */
public final class WarehousePushTokens {
    private WarehousePushTokens() {}
    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("warehouse_push", Context.MODE_PRIVATE);
    }
    public static boolean eligible(Context c) {
        SessionManager s=new SessionManager(c);
        if (!s.isLoggedIn()) return false;
        String role=String.valueOf(s.getUserRole());
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        return u!=null && u.getUid().equals(s.getUserUid())
                && ("FORKLIFT_OPERATOR".equals(role)||"SUPERVISOR".equals(role));
    }
    private static boolean eligibleForPush(Context c) {
        if(eligible(c)) return true;
        SessionManager s=new SessionManager(c);
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        return s.isLoggedIn() && u!=null && u.getUid().equals(s.getUserUid()) &&
            com.afrinuts.farmos.utils.AccessMap.canRecordReceipt(s.getUserRole(),s.getBusinessRoles());
    }
    public static void register(Context c) {
        Context app=c.getApplicationContext();
        if (!eligibleForPush(app)) return;
        FirebaseMessaging.getInstance().getToken().addOnSuccessListener(t->register(app,t));
    }
    public static void register(Context c,String token) {
        Context app=c.getApplicationContext();
        if (!eligibleForPush(app) || token==null || token.isEmpty()) return;
        SessionManager session=new SessionManager(app);
        String uid=session.getUserUid(), role=String.valueOf(session.getUserRole());
        FirebaseFirestore db=FirebaseFirestore.getInstance();
        db.collection("users").document(uid).get().addOnSuccessListener(user->{
            if (!eligibleForPush(app) || !uid.equals(new SessionManager(app).getUserUid()) || !user.exists()
                    || Boolean.FALSE.equals(user.getBoolean("isActive")) || !role.equals(user.getString("role"))) return;
            Object farm=user.get("farmId"); if(farm==null)return;
            String farmId=String.valueOf(farm);
            cacheFarm(app,uid,farmId);
            SharedPreferences p=prefs(app);
            String install=p.getString("installation",null);
            if(install==null){install=UUID.randomUUID().toString();p.edit().putString("installation",install).apply();}
            String path="farms/"+farmId+"/warehouse_push_tokens/"+uid+"_"+install;
            Map<String,Object> values=new HashMap<>();
            values.put("uid",uid);values.put("farmId",farmId);values.put("role",role);
            values.put("installationId",install);values.put("token",token);values.put("updatedAt",System.currentTimeMillis());
            p.edit().putString("path",path).putString("uid",uid).putString("farm",farmId).apply();
            db.document(path).set(values).addOnFailureListener(e->
                    android.util.Log.w("WarehousePush", "Token registration failed", e));
        }).addOnFailureListener(e->android.util.Log.w("WarehousePush", "Warehouse account lookup failed", e));
    }
    public static void cacheFarm(Context c,String uid,String farm) {
        prefs(c).edit().putString("farm",farm).putString("farmUid",uid).apply();
    }
    public static String farm(Context c) {
        return new SessionManager(c).getUserUid().equals(prefs(c).getString("farmUid",null)) ? prefs(c).getString("farm",null) : null;
    }
    public static void unregister(Context c) {
        SharedPreferences p=prefs(c);
        FirebaseUser u=FirebaseAuth.getInstance().getCurrentUser();
        String path=p.getString("path",null);
        if(u!=null && path!=null && u.getUid().equals(p.getString("uid",null)))
            FirebaseFirestore.getInstance().document(path).delete();
    }
    public static void signOut() {
        FirebaseAuth auth=FirebaseAuth.getInstance();
        FirebaseUser user=auth.getCurrentUser();
        if(user==null)return;
        // The application context is supplied by the session before sign-out.
        Context app=WarehouseNotificationRuntime.context();
        if(app==null){auth.signOut();return;}
        SharedPreferences p=prefs(app);
        String path=p.getString("path",null), uid=user.getUid();
        if(path==null || !uid.equals(p.getString("uid",null))){auth.signOut();return;}
        Runnable finish=()->{
            if(auth.getCurrentUser()!=null && uid.equals(auth.getCurrentUser().getUid()))auth.signOut();
            p.edit().remove("path").remove("uid").remove("farm").apply();
        };
        new Handler(Looper.getMainLooper()).postDelayed(finish,2500);
        FirebaseFirestore.getInstance().document(path).delete().addOnCompleteListener(t->finish.run());
    }
}
