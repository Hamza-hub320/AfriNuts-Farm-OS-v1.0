package com.afrinuts.farmos.data.notifications;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.core.app.NotificationCompat;
import com.afrinuts.farmos.MainActivity;
import com.afrinuts.farmos.R;
import com.afrinuts.farmos.ui.plant.PlantHubActivity;
import com.afrinuts.farmos.ui.notifications.NotificationBell;
import com.afrinuts.farmos.utils.SessionManager;
import com.google.firebase.firestore.*;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/** Foreground fallback, notification channel and task handoff share one delivery ledger. */
public final class WarehouseNotificationRuntime implements Application.ActivityLifecycleCallbacks {
    private static Context app;
    private static WeakReference<Activity> foreground=new WeakReference<>(null);
    private static ListenerRegistration listener;
    private static View banner;
    private static final java.util.LinkedHashMap<String,Map<String,String>> pending=new java.util.LinkedHashMap<>();
    private static int openCount;
    private static String eventOwner;
    private static java.util.List<DocumentSnapshot> activeEvents=java.util.Collections.emptyList();
    private static WeakReference<Runnable> taskObserver=new WeakReference<>(null);
    public static java.util.List<DocumentSnapshot> activeEvents(){return activeEvents;}
    public static void observeTasks(Runnable observer){taskObserver=new WeakReference<>(observer);}
    public static void stopObservingTasks(Runnable observer){if(taskObserver.get()==observer)taskObserver.clear();}
    private static void tasksChanged(){Runnable r=taskObserver.get();if(r!=null)r.run();}
    private static final String CHANNEL="warehouse_tasks_v1";
    public static Context context(){return app;}
    public static int openCount(){return openCount;}
    public static void install(Application a){app=a.getApplicationContext();a.registerActivityLifecycleCallbacks(new WarehouseNotificationRuntime());}
    private static SharedPreferences prefs(){return app.getSharedPreferences("warehouse_delivery",Context.MODE_PRIVATE);}
    private static String deliveryKey(Map<String,String> d){return d.get("uid")+":"+d.get("eventId")+":"+d.get("delivery");}
    private static boolean permitted(Map<String,String> d){
        if(app==null||!WarehousePushTokens.eligible(app))return false;
        SessionManager s=new SessionManager(app);
        return s.getUserUid().equals(d.get("uid")) && d.get("farmId")!=null
                && d.get("farmId").equals(WarehousePushTokens.farm(app));
    }
    private static boolean claim(Map<String,String> d){
        String k=deliveryKey(d);
        synchronized(WarehouseNotificationRuntime.class){
            if(prefs().getBoolean(k,false))return false;
            prefs().edit().putBoolean(k,true).apply();return true;
        }
    }
    public static void receive(Context c, Map<String,String> d){
        if(app==null)app=c.getApplicationContext();
        if(!permitted(d))return;
        Activity a=foreground.get();
        if(a!=null&&!a.isFinishing()){a.runOnUiThread(()->showBanner(a,d));return;}
        if(Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        if(!app.getSystemService(NotificationManager.class).areNotificationsEnabled())return;
        if(!claim(d))return;
        channel();
        Intent intent=new Intent(app,PlantHubActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NEW_TASK)
                .setAction("warehouse:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())intent.putExtra("wh_"+e.getKey(),e.getValue());
        PendingIntent pi=PendingIntent.getActivity(app,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n=new NotificationCompat.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(d.get("title")).setContentText(d.get("body")).setStyle(new NotificationCompat.BigTextStyle().bigText(d.get("body")))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(pi);
        app.getSystemService(NotificationManager.class).notify(d.get("eventId").hashCode(),n.build());
    }
    private static void channel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel(CHANNEL,"Warehouse tasks",NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Directed warehouse work and reminders");
            ch.enableVibration(true);
            ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
            app.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
    private static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private static GradientDrawable round(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(radius);return g;}
    private static void sound(){
        try{
            AudioManager audio=app.getSystemService(AudioManager.class);
            NotificationManager nm=app.getSystemService(NotificationManager.class);
            if(Build.VERSION.SDK_INT>=23 && nm.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL
                    && nm.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_UNKNOWN)return;
            int mode=audio.getRingerMode();
            if(mode==AudioManager.RINGER_MODE_NORMAL){
                Ringtone r=RingtoneManager.getRingtone(app,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
                if(r!=null){r.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());r.play();}
            }
            if(mode!=AudioManager.RINGER_MODE_SILENT){
                Vibrator v=(Vibrator)app.getSystemService(Context.VIBRATOR_SERVICE);
                if(v!=null){if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE));else v.vibrate(250);}
            }
        }catch(Exception ignored){}
    }
    private static void showBanner(Activity a,Map<String,String> d){
        if(foreground.get()!=a||!permitted(d))return;
        if(banner!=null){
            if(!prefs().getBoolean(deliveryKey(d),false))pending.put(deliveryKey(d),d);
            return;
        }
        if(!claim(d))return;
        ViewGroup root=a.findViewById(android.R.id.content);if(root==null)return;
        if(banner!=null && banner.getParent() instanceof ViewGroup)((ViewGroup)banner.getParent()).removeView(banner);
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(a,16),dp(a,12),dp(a,16),dp(a,12));
        boolean blocked="true".equals(d.get("blocked")), reminder=!"0-0".equals(d.get("delivery"));
        box.setBackground(round(blocked?0xFFF8DDD7:reminder?0xFFF7E8C8:0xFFDDEDE3,dp(a,20)));box.setElevation(dp(a,8));
        TextView title=new TextView(a);title.setText(d.get("title"));title.setTextColor(0xFF1C1B1A);title.setTextSize(16);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);box.addView(title);
        TextView body=new TextView(a);body.setText(d.get("body"));body.setTextColor(0xFF3D3A35);body.setTextSize(14);box.addView(body);
        LinearLayout actions=new LinearLayout(a);box.addView(actions);
        Button view=new Button(a);view.setText(blocked?"View task":"View task");actions.addView(view);
        Button dismiss=new Button(a);dismiss.setText("Dismiss");actions.addView(dismiss);
        view.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));removeBanner();open(a,d);});
        dismiss.setOnClickListener(v->{removeBanner();showNext(a);});
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
        lp.setMargins(dp(a,16),dp(a,12),dp(a,16),0);root.addView(box,lp);banner=box;sound();
    }
    private static void showNext(Activity a){
        if(pending.isEmpty() || foreground.get()!=a)return;
        String key=pending.keySet().iterator().next();
        Map<String,String> next=pending.remove(key);showBanner(a,next);
    }
    private static void removeBanner(){if(banner!=null && banner.getParent() instanceof ViewGroup)((ViewGroup)banner.getParent()).removeView(banner);banner=null;}
    private static void open(Activity a,Map<String,String> d){
        Intent i=new Intent(a,PlantHubActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .setAction("warehouse:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())i.putExtra("wh_"+e.getKey(),e.getValue());
        a.startActivity(i);
    }
    public static void markSeen(String farm,String event){
        if(app==null||farm==null||event==null||!WarehousePushTokens.eligible(app))return;
        Map<String,Object> m=new HashMap<>();m.put("seenAt",System.currentTimeMillis());m.put("seenBy",new SessionManager(app).getUserUid());
        FirebaseFirestore.getInstance().collection("farms").document(farm).collection("warehouse_notification_events").document(event).update(m);
    }
    private static void detach(){if(listener!=null){listener.remove();listener=null;}removeBanner();pending.clear();}
    @Override public void onActivityResumed(Activity a){
        detach();foreground=new WeakReference<>(a);
        if(!WarehousePushTokens.eligible(a)){
            activeEvents=java.util.Collections.emptyList();eventOwner=null;openCount=0;tasksChanged();return;
        }
        String currentUid=new SessionManager(a).getUserUid();
        if(!java.util.Objects.equals(eventOwner,currentUid)){
            activeEvents=java.util.Collections.emptyList();openCount=0;eventOwner=currentUid;
        }
        WarehousePushTokens.register(a);
        SessionManager s=new SessionManager(a);
        if(a instanceof MainActivity && Build.VERSION.SDK_INT>=33
                && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                && !prefs().getBoolean("permission:"+s.getUserUid(),false)){
            prefs().edit().putBoolean("permission:"+s.getUserUid(),true).apply();
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},4201);
        }
        String uid=s.getUserUid();
        FirebaseFirestore.getInstance().collection("users").document(uid).get().addOnSuccessListener(u->{
            if(foreground.get()!=a||!WarehousePushTokens.eligible(a)||!u.exists()||Boolean.FALSE.equals(u.getBoolean("isActive")))return;
            Object farm=u.get("farmId");if(farm==null)return;
            String farmId=String.valueOf(farm);
            Query q=FirebaseFirestore.getInstance().collection("farms").document(farmId).collection("warehouse_notification_events");
            if(String.valueOf(s.getUserRole()).equals("SUPERVISOR"))q=q.whereEqualTo("supervisorVisible",true);
            listener=q.addSnapshotListener((snap,err)->{
                if(snap==null||foreground.get()!=a)return;
                int count=0;
                java.util.List<DocumentSnapshot> open=new java.util.ArrayList<>();
                for(DocumentSnapshot doc:snap.getDocuments()){
                    if(!"OPEN".equals(doc.getString("state")))continue;
                    count++;open.add(doc);
                    Map<String,String> d=new HashMap<>();d.put("uid",uid);d.put("farmId",farmId);d.put("eventId",doc.getId());
                    d.put("batchId",String.valueOf(doc.get("batchId")));d.put("taskType",String.valueOf(doc.get("type")));
                    d.put("partIndex",String.valueOf(doc.get("partIndex")));
                    d.put("delivery",doc.getLong("revision")+"-"+doc.getLong("deliverySequence"));
                    boolean blocked=Boolean.TRUE.equals(doc.getBoolean("blocked"));
                    d.put("blocked",String.valueOf(blocked));
                    d.put("title",blocked?"Warehouse task blocked":doc.getLong("deliverySequence")!=null&&doc.getLong("deliverySequence")>0?"Warehouse reminder":"New warehouse task");
                    d.put("body",String.valueOf(doc.get("type"))+" · "+doc.get("lot")+" · "+doc.get("partIndex")+" of "+doc.get("totalParts")
                            +" · "+(doc.getLong("units")!=null && doc.getLong("units")>0?doc.get("units")+" "+doc.get("unit")+" · ":"")+doc.get("kg")+" kg · "+doc.get("programme")+" · "+doc.get("grade")+" · "+(doc.get("from")!=null?doc.get("from"):"")+" → "+(doc.get("to")!=null?doc.get("to"):"")
                            +(blocked?" · "+doc.get("reason"):"")
                            +(doc.getLong("deliverySequence")!=null && doc.getLong("deliverySequence")>0
                              ? (doc.getLong("seenAt")!=null && doc.getLong("seenAt")>0?" · Seen, not confirmed":" · Not confirmed"):""));
                    showBanner(a,d);
                }
                openCount=count;activeEvents=java.util.Collections.unmodifiableList(open);tasksChanged();
                TextView badge=a.findViewById(R.id.warehouseNotificationBadge);
                if(badge!=null)NotificationBell.refresh(a,badge);
            });
        });
    }
    @Override public void onActivityPaused(Activity a){if(foreground.get()==a){foreground.clear();detach();}}
    @Override public void onActivityCreated(Activity a,Bundle b){}
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){}
}
