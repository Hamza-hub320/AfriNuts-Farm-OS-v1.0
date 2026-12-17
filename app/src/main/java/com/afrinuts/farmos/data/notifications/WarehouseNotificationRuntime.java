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
    private static final String CHANNEL="warehouse_tasks_v2";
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
    private static boolean claim(Map<String,String> d,String kind){
        String k=kind+":"+deliveryKey(d);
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
        if(!claim(d,"push"))return;
        channel();
        Intent intent=new Intent(app,PlantHubActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NEW_TASK)
                .setAction("warehouse:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())intent.putExtra("wh_"+e.getKey(),e.getValue());
        PendingIntent pi=PendingIntent.getActivity(app,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n=new NotificationCompat.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(WarehouseTaskNotice.title(d)).setContentText(WarehouseTaskNotice.value(d,"lot","")+" · "+WarehouseTaskNotice.part(d)+" — "+WarehouseTaskNotice.quantity(d))
            .setStyle(new NotificationCompat.BigTextStyle().bigText(
                WarehouseTaskNotice.routeFrom(d)+" → "+WarehouseTaskNotice.routeTo(d)+"\n"+
                WarehouseTaskNotice.value(d,"programme","")+" · "+WarehouseTaskNotice.value(d,"grade","")+
                (WarehouseTaskNotice.blocked(d)?"\n"+WarehouseTaskNotice.value(d,"reason",""):"")))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(pi);
        android.widget.RemoteViews expanded=new android.widget.RemoteViews(app.getPackageName(),R.layout.warehouse_notification);
        expanded.setTextViewText(R.id.warehouse_notice_title,WarehouseTaskNotice.title(d));
        expanded.setTextViewText(R.id.warehouse_notice_body,WarehouseTaskNotice.value(d,"lot","Lot")+" · "+
            WarehouseTaskNotice.part(d)+" — "+WarehouseTaskNotice.quantity(d));
        String from=WarehouseTaskNotice.routeFrom(d),to=WarehouseTaskNotice.routeTo(d),prog=WarehouseTaskNotice.value(d,"programme","");
        expanded.setTextViewText(R.id.warehouse_notice_route,from+" → "+to+"\n"+
            WarehouseTaskNotice.routeDescription(from,prog)+" → "+(WarehouseTaskNotice.blocked(d)
            ?WarehouseTaskNotice.value(d,"reason","Needs a bin"):WarehouseTaskNotice.routeDescription(to,prog)));
        expanded.setTextViewText(R.id.warehouse_notice_programme,prog);
        expanded.setTextViewText(R.id.warehouse_notice_grade,WarehouseTaskNotice.value(d,"grade",""));
        expanded.setTextViewText(R.id.warehouse_notice_part,WarehouseTaskNotice.part(d));
        n.setStyle(new NotificationCompat.DecoratedCustomViewStyle()).setCustomBigContentView(expanded);
        app.getSystemService(NotificationManager.class).notify(d.get("eventId").hashCode(),n.build());
    }
    private static void channel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel(CHANNEL,"Warehouse tasks",NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Directed warehouse work and reminders");
            ch.enableVibration(true);
            ch.setSound(android.net.Uri.parse("android.resource://"+app.getPackageName()+"/raw/warehouse_task_tone"),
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
                android.media.MediaPlayer player=android.media.MediaPlayer.create(app,R.raw.warehouse_task_tone,
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
                    AudioManager.AUDIO_SESSION_ID_GENERATE);
                if(player!=null){player.setOnCompletionListener(android.media.MediaPlayer::release);player.start();}
            }
            if(mode!=AudioManager.RINGER_MODE_SILENT){
                Vibrator v=(Vibrator)app.getSystemService(Context.VIBRATOR_SERVICE);
                if(v!=null){if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE));else v.vibrate(250);}
            }
        }catch(Exception ignored){}
    }
    private static Map<String,String> activeBanner;
    private static TextView bannerText(Activity a,String text,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(text);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);return t;
    }
    private static TextView bannerPill(Activity a,String label,int bg,int fg){
        TextView t=bannerText(a,label,14,fg,true);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(a,16),dp(a,10),dp(a,16),dp(a,10));t.setBackground(round(bg,dp(a,30)));return t;
    }
    private static void showBanner(Activity a,Map<String,String> d){
        if(foreground.get()!=a||!permitted(d))return;
        if(banner!=null){
            if(!prefs().getBoolean("banner:"+deliveryKey(d),false))pending.put(deliveryKey(d),d);
            return;
        }
        ViewGroup root=a.findViewById(android.R.id.content);if(root==null)return;
        boolean restore=activeBanner!=null&&deliveryKey(activeBanner).equals(deliveryKey(d));
        if(!restore&&!claim(d,"banner"))return;
        activeBanner=new HashMap<>(d);
        boolean blocked=WarehouseTaskNotice.blocked(d);
        int seq=WarehouseTaskNotice.sequence(d), white=0xFFFFFFFF;
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a,16),dp(a,16),dp(a,16),dp(a,16));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
          blocked?new int[]{0xFFB3402A,0xFF8F2F1D}:seq>0?new int[]{0xFF9A7218,0xFF7A5A10}:new int[]{0xFF0E6B3C,0xFF0A5530});
        bg.setCornerRadius(dp(a,24));box.setBackground(bg);box.setElevation(dp(a,8));
        String kicker=blocked?"⚠  BLOCKED TASK · SUPERVISOR NOTIFIED":seq>0?"◷  REMINDER "+seq+" OF 3 · 15 MIN":"♧  NEW WAREHOUSE TASK";
        box.addView(bannerText(a,kicker,12,0xFFE1EEE5,true));
        String title=blocked?WarehouseTaskNotice.type(d)+" blocked — no eligible bin":
          seq>0?("true".equals(d.get("seen"))?"Seen, not confirmed":"Not yet seen"):
          WarehouseTaskNotice.type(d)+" — "+WarehouseTaskNotice.value(d,"lot","Lot")+" · "+WarehouseTaskNotice.value(d,"partIndex","1")+" of "+WarehouseTaskNotice.value(d,"totalParts","1");
        TextView heading=bannerText(a,title,18,white,true);heading.setPadding(0,dp(a,8),0,dp(a,4));box.addView(heading);
        String body=WarehouseTaskNotice.quantity(d)+" · "+WarehouseTaskNotice.value(d,"programme","")+" · "+WarehouseTaskNotice.value(d,"grade","");
        if(blocked)body+=". "+WarehouseTaskNotice.value(d,"reason","");
        if(seq>0)body=WarehouseTaskNotice.type(d)+" — "+WarehouseTaskNotice.value(d,"lot","Lot")+" · "+body+". Also sent to the Supervisor";
        box.addView(bannerText(a,body,14,white,false));
        String from=WarehouseTaskNotice.routeFrom(d),to=WarehouseTaskNotice.routeTo(d),prog=WarehouseTaskNotice.value(d,"programme","");
        LinearLayout route=new LinearLayout(a);route.setGravity(Gravity.CENTER_VERTICAL);
        route.setPadding(dp(a,12),dp(a,10),dp(a,12),dp(a,10));route.setBackground(round(0x33FFFFFF,dp(a,16)));
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(a,12);box.addView(route,rp);
        String fromSub=WarehouseTaskNotice.routeDescription(from,prog);
        if(seq>0)try{fromSub="Waiting since "+new java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(Long.parseLong(d.get("createdAt"))));}catch(Exception ignored){}
        route.addView(bannerText(a,from+"\n"+fromSub,13,white,true),new LinearLayout.LayoutParams(0,-2,1));
        route.addView(bannerText(a,"  →  ",18,white,true));
        route.addView(bannerText(a,to+"\n"+(blocked?WarehouseTaskNotice.value(d,"reason","Needs a bin"):WarehouseTaskNotice.routeDescription(to,prog)),13,white,true),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout actions=new LinearLayout(a);actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(a,12);box.addView(actions,ap);
        TextView view=bannerPill(a,blocked?"Open Warehouse map":"View task",white,0xFF0A5530);
        actions.addView(view);
        TextView dismiss=bannerPill(a,"Dismiss",0x33FFFFFF,white);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-2,-2);dp.leftMargin=dp(a,8);actions.addView(dismiss,dp);
        view.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));activeBanner=null;removeBanner();open(a,d);});
        dismiss.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));activeBanner=null;removeBanner();showNext(a);});
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
        lp.setMargins(dp(a,16),dp(a,12),dp(a,16),0);root.addView(box,lp);banner=box;if(!restore)sound();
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
            activeBanner=null;activeEvents=java.util.Collections.emptyList();eventOwner=null;openCount=0;tasksChanged();return;
        }
        String currentUid=new SessionManager(a).getUserUid();
        if(!java.util.Objects.equals(eventOwner,currentUid)){
            activeBanner=null;activeEvents=java.util.Collections.emptyList();openCount=0;eventOwner=currentUid;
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
            WarehousePushTokens.cacheFarm(a,uid,farmId);
            Query q=FirebaseFirestore.getInstance().collection("farms").document(farmId).collection("warehouse_notification_events");
            if(String.valueOf(s.getUserRole()).equals("SUPERVISOR"))q=q.whereEqualTo("supervisorVisible",true);
            listener=q.addSnapshotListener((snap,err)->{
                if(snap==null||foreground.get()!=a)return;
                if(activeBanner!=null && banner==null){
                    for(DocumentSnapshot doc:snap.getDocuments())
                        if(doc.getId().equals(activeBanner.get("eventId")) && "OPEN".equals(doc.getString("state"))
                            && WarehouseTaskNotice.from(doc,uid,farmId).get("delivery").equals(activeBanner.get("delivery"))) {
                            showBanner(a,activeBanner);break;
                        }
                }
                int count=0;
                java.util.List<DocumentSnapshot> open=new java.util.ArrayList<>();
                for(DocumentSnapshot doc:snap.getDocuments()){
                    if(!"OPEN".equals(doc.getString("state")))continue;
                    count++;open.add(doc);
                    Map<String,String> d=WarehouseTaskNotice.from(doc,uid,farmId);
                    showBanner(a,d);
                }
                if(activeBanner!=null){
                    String activeId=activeBanner.get("eventId");
                    boolean stillOpen=false;
                    for(DocumentSnapshot doc:open)if(doc.getId().equals(activeId))stillOpen=true;
                    if(!stillOpen){activeBanner=null;removeBanner();}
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
