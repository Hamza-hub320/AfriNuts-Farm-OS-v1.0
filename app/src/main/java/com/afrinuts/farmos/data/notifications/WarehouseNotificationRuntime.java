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
    private static volatile Map<String,Map<String,String>> noticeOverrides=java.util.Collections.emptyMap();
    static Map<String,String> noticeOverride(String eventId){return noticeOverrides.get(eventId);}
    private static String eventOwner;
    private static java.util.List<DocumentSnapshot> activeEvents=java.util.Collections.emptyList();
    private static final java.util.concurrent.CopyOnWriteArrayList<WeakReference<Runnable>> taskObservers=new java.util.concurrent.CopyOnWriteArrayList<>();
    public static void observeTasks(Runnable observer){
        stopObservingTasks(observer);taskObservers.add(new WeakReference<>(observer));
    }
    public static void stopObservingTasks(Runnable observer){
        for(WeakReference<Runnable> ref:taskObservers)if(ref.get()==null||ref.get()==observer)taskObservers.remove(ref);
    }
    private static void tasksChanged(){
        for(WeakReference<Runnable> ref:taskObservers){Runnable r=ref.get();if(r==null)taskObservers.remove(ref);else r.run();}
    }
    private static final java.util.concurrent.ExecutorService taskIo=java.util.concurrent.Executors.newSingleThreadExecutor();
    private static androidx.room.InvalidationTracker.Observer databaseObserver;
    private static java.util.List<DocumentSnapshot> rawEvents=java.util.Collections.emptyList();
    private static String noticeFarm,noticeUid;
    private static int projectionGeneration;
    private static final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable refreshProjection=()->projectEvents();
    private static void projectEvents(){
        if(app==null||noticeFarm==null||noticeUid==null||foreground.get()==null)return;
        final int generation=++projectionGeneration;
        final String farm=noticeFarm,uid=noticeUid;
        final java.util.List<DocumentSnapshot> docs=new java.util.ArrayList<>(rawEvents);
        try{
            com.afrinuts.farmos.ui.plant.WarehouseFragment.actionableNotices(app,Long.parseLong(farm),"",docs,taskIo,(matches,count,overrides)->
                main.post(()->{
                    if(generation!=projectionGeneration||!java.util.Objects.equals(uid,noticeUid))return;
                    activeEvents=java.util.Collections.unmodifiableList(new java.util.ArrayList<>(matches));
                    openCount=count;
                    noticeOverrides=java.util.Collections.unmodifiableMap(new HashMap<>(overrides));
                    Activity a=foreground.get();if(a==null)return;
                    if(activeBanner!=null){
                        boolean found=false;for(DocumentSnapshot d:matches)if(d.getId().equals(activeBanner.get("eventId")))found=true;
                        if(!found){activeBanner=null;removeBanner();}
                    }
                    // A later part must never replace the first remaining part in the banner.
                    DocumentSnapshot next=WarehouseNoticeOrder.head(matches,
                        d->String.valueOf(d.get("batchId"))+":"+d.getString("type"),
                        d->d.getLong("partIndex")==null?1:d.getLong("partIndex").intValue(),
                        d->{Map<String,String> override=noticeOverrides.get(d.getId());
                            return override!=null?"true".equals(override.get("blocked")):Boolean.TRUE.equals(d.getBoolean("blocked"));},
                        WarehouseNotificationRuntime::noticeTime,DocumentSnapshot::getId);
                    if(next!=null)showBanner(a,WarehouseTaskNotice.from(next,uid,farm));
                    tasksChanged();
                    TextView badge=a.findViewById(R.id.warehouseNotificationBadge);
                    if(badge!=null)NotificationBell.refresh(a,badge);
                }));
        }catch(NumberFormatException ignored){}
    }
    // A due reminder is a new delivery even when its task is older.
    private static long noticeTime(DocumentSnapshot d){
        Object created=d.get("createdAt"),reminded=d.get("remindedAt");
        long c=created instanceof Number?((Number)created).longValue():0;
        long r=reminded instanceof Number?((Number)reminded).longValue():0;
        return Math.max(c,r);
    }
    private static void observeDatabase(){
        if(databaseObserver!=null)return;
        com.afrinuts.farmos.data.local.database.AppDatabase db=com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(app);
        databaseObserver=new androidx.room.InvalidationTracker.Observer("quality_batches","warehouse_locations","warehouse_parts",
                "warehouse_processing_picks","location_moves","processing_stage_records"){
            @Override public void onInvalidated(java.util.Set<String> tables){
                main.removeCallbacks(refreshProjection);main.postDelayed(refreshProjection,300);
            }
        };
        db.getInvalidationTracker().addObserver(databaseObserver);
    }
    private static final String CHANNEL="warehouse_tasks_v3";
    public static Context context(){return app;}
    public static int openCount(){return openCount;}
    public static java.util.List<DocumentSnapshot> activeEvents(){return activeEvents;}
    public static void install(Application a){
        app=a.getApplicationContext();channel();
        WarehouseNotificationRuntime runtime=new WarehouseNotificationRuntime();
        a.registerActivityLifecycleCallbacks(runtime);
        // Firebase can restore its authenticated user after the Activity resumes.
        com.google.firebase.auth.FirebaseAuth.getInstance().addAuthStateListener(auth->{
            Activity current=foreground.get();
            if(current!=null && !current.isFinishing()){
                if(!WarehousePushTokens.eligible(current) || noticeFarm==null)
                    runtime.onActivityResumed(current);
            }
        });
    }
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
        if(a!=null&&!a.isFinishing()){main.post(()->{if(noticeFarm!=null)projectEvents();});return;}
        if(Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        if(!app.getSystemService(NotificationManager.class).areNotificationsEnabled())return;
        if(!claim(d,"push"))return;
        channel();
        Intent intent=new Intent(app,PlantHubActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_NEW_TASK)
                .setAction("warehouse:"+d.get("eventId"));
        for(Map.Entry<String,String> e:d.entrySet())intent.putExtra("wh_"+e.getKey(),e.getValue());
        PendingIntent pi=PendingIntent.getActivity(app,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        if(StagingNotice.isStaging(d)){
            String body=WarehouseTaskNotice.value(d,"lot","Lot")+"\n"+StagingNotice.details(d);
            NotificationCompat.Builder staging=new NotificationCompat.Builder(app,CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(WarehouseTaskNotice.title(d))
                .setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setContentIntent(pi);
            app.getSystemService(NotificationManager.class).notify(d.get("eventId").hashCode(),staging.build());
            return;
        }
        NotificationCompat.Builder n=new NotificationCompat.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(WarehouseTaskNotice.title(d)).setContentText(WarehouseTaskNotice.value(d,"lot","")+" · "+WarehouseTaskNotice.part(d)+" — "+WarehouseTaskNotice.quantity(d))
            .setStyle(new NotificationCompat.BigTextStyle().bigText(
                WarehouseTaskNotice.routeFrom(d)+" → "+WarehouseTaskNotice.routeTo(d)+"\n"+
                WarehouseTaskNotice.value(d,"programme","")+" · "+WarehouseTaskNotice.value(d,"grade","")+
                (WarehouseTaskNotice.blocked(d)?"\n"+WarehouseTaskNotice.value(d,"reason",""):"")))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(pi);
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
            ch.enableVibration(true);ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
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
        // Warehouse tasks remain available in Plant and Notifications.
        if(!(a instanceof MainActivity))return;
        if(foreground.get()!=a||!permitted(d)||prefs().getBoolean("dismiss:"+deliveryKey(d),false))return;
        if(banner!=null && activeBanner!=null && !deliveryKey(activeBanner).equals(deliveryKey(d))){
            removeBanner();activeBanner=null;
        }
        if(banner!=null && activeBanner!=null && !activeBanner.equals(d)){
            removeBanner();activeBanner=null;
        }
        if(banner!=null && activeBanner!=null
                && java.util.Objects.equals(activeBanner.get("eventId"),d.get("eventId"))
                && !deliveryKey(activeBanner).equals(deliveryKey(d))){
            removeBanner();activeBanner=null;
        }
        if(banner!=null){
            if(!prefs().getBoolean("banner:"+deliveryKey(d),false))pending.put(deliveryKey(d),d);
            return;
        }
        if(a instanceof MainActivity){
            View header=a.findViewById(R.id.homeOverviewHeader);
            if(header==null || !(header.getParent() instanceof LinearLayout))return;
            LinearLayout content=(LinearLayout)header.getParent();
            int index=content.indexOfChild(header);
            if(index<0)return;
            boolean first=claim(d,"banner");
            activeBanner=new HashMap<>(d);
            LinearLayout box=buildBanner(a,d);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.bottomMargin=dp(a,12);
            content.addView(box,index+1,lp);
            banner=box;
            if(first)sound();
            return;
        }
    }
    private static LinearLayout routeColumn(Activity a,String title,String subtitle){
        LinearLayout col=new LinearLayout(a);col.setOrientation(LinearLayout.VERTICAL);
        col.addView(bannerText(a,title,14,0xFFFFFFFF,true));
        TextView sub=bannerText(a,subtitle,12,0xFFE1EEE5,false);
        sub.setPadding(0,dp(a,2),0,0);col.addView(sub);return col;
    }
    public static LinearLayout buildStagingBanner(Activity a,Map<String,String> d) {
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a,16),dp(a,16),dp(a,16),dp(a,16));
        box.setBackground(round(0xFF0A5530,dp(a,20)));
        box.addView(bannerText(a,"IN STAGING · READY FOR CREW",12,0xFFE1EEE5,true));
        box.addView(bannerText(a,"Lot in staging — "+WarehouseTaskNotice.value(d,"lot","Lot"),18,0xFFFFFFFF,true));
        TextView details=bannerText(a,StagingNotice.details(d),14,0xFFE1EEE5,false);
        details.setPadding(0,dp(a,6),0,dp(a,10));box.addView(details);
        LinearLayout actions=new LinearLayout(a);
        TextView view=bannerPill(a,"View staging",0x33FFFFFF,0xFFFFFFFF);
        view.setOnClickListener(v->StagingNotice.open(a,d));actions.addView(view);
        TextView dismiss=bannerPill(a,"Dismiss",0x33FFFFFF,0xFFFFFFFF);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-2,-2);dp.leftMargin=dp(a,8);actions.addView(dismiss,dp);
        dismiss.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));
            prefs().edit().putBoolean("dismiss:"+deliveryKey(d),true).apply();
            activeBanner=null;removeBanner();tasksChanged();});
        box.addView(actions);return box;
    }
    static LinearLayout buildBanner(Activity a,Map<String,String> d){
        if(StagingNotice.isStaging(d))return buildStagingBanner(a,d);
        boolean blocked=WarehouseTaskNotice.blocked(d);
        int seq=WarehouseTaskNotice.sequence(d), white=0xFFFFFFFF;
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a,20),dp(a,24),dp(a,20),dp(a,24));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
          blocked?new int[]{0xFFB3402A,0xFF8F2F1D}:seq>0?new int[]{0xFF9A7218,0xFF7A5A10}:new int[]{0xFF0E6B3C,0xFF0A5530});
        bg.setCornerRadius(dp(a,24));box.setBackground(bg);box.setElevation(dp(a,8));
        String kicker=blocked?"⚠  BLOCKED TASK · SUPERVISOR NOTIFIED":seq>0?"◷  REMINDER "+WarehouseTaskNotice.reminderNumber(d)+" OF 3 · 15 MIN":"NEW WAREHOUSE TASK";
        LinearLayout kickerRow=new LinearLayout(a);kickerRow.setGravity(Gravity.CENTER_VERTICAL);
        if(!blocked && seq==0){
            ImageView bell=new ImageView(a);bell.setImageResource(R.drawable.ic_notification);
            bell.setColorFilter(0xFFE1EEE5);kickerRow.addView(bell,new LinearLayout.LayoutParams(dp(a,18),dp(a,18)));
        }
        TextView kickerText=bannerText(a,kicker,12,0xFFE1EEE5,true);
        kickerText.setLetterSpacing(.08f);
        LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(-2,-2);
        if(!blocked && seq==0)kp.leftMargin=dp(a,7);
        kickerRow.addView(kickerText,kp);box.addView(kickerRow);
        String title=blocked?WarehouseTaskNotice.type(d)+" blocked — no eligible bin":
          seq>0?("true".equals(d.get("seen"))?"Seen, not confirmed":"Not yet seen"):
          WarehouseTaskNotice.type(d)+" — "+WarehouseTaskNotice.value(d,"lot","Lot")+" · "+WarehouseTaskNotice.value(d,"partIndex","1")+" of "+WarehouseTaskNotice.value(d,"totalParts","1");
        TextView heading=bannerText(a,title,18,white,true);heading.setPadding(0,dp(a,12),0,dp(a,6));box.addView(heading);
        String body=WarehouseTaskNotice.quantity(d)+" · "+WarehouseTaskNotice.value(d,"programme","")+" · "+WarehouseTaskNotice.value(d,"grade","");
        if(blocked)body=WarehouseTaskNotice.value(d,"lot","Lot")+" · "+WarehouseTaskNotice.part(d)+" · "+body+
            ". "+WarehouseTaskNotice.value(d,"reason","");
        if(seq>0&&!blocked){
            body=WarehouseTaskNotice.type(d)+" — "+WarehouseTaskNotice.value(d,"lot","Lot")+" · "+WarehouseTaskNotice.part(d)+" · "+body;
            if(new SessionManager(a).getUserRole()!=com.afrinuts.farmos.data.local.entity.UserEntity.UserRole.SUPERVISOR)
                body+=". Also sent to the Supervisor";
        }
        box.addView(bannerText(a,body,14,white,false));
        String from=WarehouseTaskNotice.routeFrom(d),to=WarehouseTaskNotice.routeTo(d),prog=WarehouseTaskNotice.value(d,"programme","");
        LinearLayout route=new LinearLayout(a);route.setGravity(Gravity.CENTER_VERTICAL);
        route.setPadding(dp(a,14),dp(a,14),dp(a,14),dp(a,14));route.setBackground(round(0x33FFFFFF,dp(a,16)));
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(a,16);box.addView(route,rp);
        String fromSub=WarehouseTaskNotice.routeDescription(from,prog);
        if(seq>0)try{fromSub="Waiting since "+new java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(Long.parseLong(d.get("createdAt"))));}catch(Exception ignored){}
        route.addView(routeColumn(a,from,fromSub),new LinearLayout.LayoutParams(0,-2,1));
        route.addView(bannerText(a,"  →  ",18,0xFFBFE3CC,true));
        route.addView(routeColumn(a,to,blocked?WarehouseTaskNotice.value(d,"reason","Needs a bin"):WarehouseTaskNotice.routeDescription(to,prog)),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout actions=new LinearLayout(a);actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,-2);ap.topMargin=dp(a,16);box.addView(actions,ap);
        TextView view=bannerPill(a,"View task",white,0xFF0A5530);
        actions.addView(view);
        TextView dismiss=bannerPill(a,"Dismiss",0x33FFFFFF,white);
        LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(-2,-2);dp.leftMargin=dp(a,8);actions.addView(dismiss,dp);
        view.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));open(a,d);});
        dismiss.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));
            prefs().edit().putBoolean("dismiss:"+deliveryKey(d),true).apply();
            activeBanner=null;removeBanner();tasksChanged();});
        return box;
    }
    private static void showNext(Activity a){
        if(pending.isEmpty() || foreground.get()!=a)return;
        String key=pending.keySet().iterator().next();
        Map<String,String> next=pending.remove(key);showBanner(a,next);
    }
    private static void removeBanner(){
        if(banner!=null){
            if(banner.getParent() instanceof ViewGroup)((ViewGroup)banner.getParent()).removeView(banner);
        }
        banner=null;
    }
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
    private static void detach(){
        if(listener!=null){listener.remove();listener=null;}
        if(databaseObserver!=null){
            com.afrinuts.farmos.data.local.database.AppDatabase.getInstance(app).getInvalidationTracker().removeObserver(databaseObserver);
            databaseObserver=null;
        }
        ++projectionGeneration;main.removeCallbacks(refreshProjection);noticeFarm=null;noticeUid=null;
        rawEvents=java.util.Collections.emptyList();removeBanner();pending.clear();
    }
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
            if(String.valueOf(s.getUserRole()).equals("SUPERVISOR"))q=q.whereEqualTo("state","OPEN");
            listener=q.addSnapshotListener((snap,err)->{
                if(snap==null||foreground.get()!=a)return;
                java.util.List<DocumentSnapshot> open=new java.util.ArrayList<>();
                for(DocumentSnapshot doc:snap.getDocuments())if("OPEN".equals(doc.getString("state")))open.add(doc);
                rawEvents=open;noticeFarm=farmId;noticeUid=uid;observeDatabase();projectEvents();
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
