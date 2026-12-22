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
        if("DISPATCH_READY".equals(d.get("taskType"))){
            String body=WarehouseTaskNotice.value(d,"lot","Lot")+" · "+WarehouseTaskNotice.quantity(d)+"\n"+dispatchBins(d);
            NotificationCompat.Builder notification=new NotificationCompat.Builder(app,CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(WarehouseTaskNotice.title(d))
                .setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setContentIntent(pi);
            app.getSystemService(NotificationManager.class).notify(d.get("eventId").hashCode(),notification.build());
            return;
        }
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
    private static TextView stagingText(Activity a,String label,float size,int color,boolean bold) {
        TextView t=new TextView(a);t.setText(label);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);
        t.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(a,
                bold?R.font.manrope_extrabold:R.font.manrope_medium));
        return t;
    }
    private static TextView stagingChip(Activity a,String label,int fill,int color) {
        TextView t=stagingText(a,label,12,color,true);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(a,11),dp(a,5),dp(a,11),dp(a,5));t.setBackground(round(fill,dp(a,30)));
        return t;
    }
    /** Measures each child against the available width and wraps at the banner edge. */
    private static final class StagingFlow extends ViewGroup {
        private final int gap;
        private final java.util.ArrayList<android.graphics.Rect> positions=new java.util.ArrayList<>();
        StagingFlow(Activity a) { super(a);gap=dp(a,8); }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int width=MeasureSpec.getSize(widthSpec),x=0,y=0,line=0;
            positions.clear();
            for(int i=0;i<getChildCount();i++) {
                View child=getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                int w=child.getMeasuredWidth(),h=child.getMeasuredHeight();
                if(x>0&&x+w>width){x=0;y+=line+gap;line=0;}
                if("staging-kicker".equals(getTag()) && i==1) x=Math.max(x,width-w);
                positions.add(new android.graphics.Rect(x,y,x+w,y+h));
                x+=w+gap;line=Math.max(line,h);
            }
            setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(y+line,heightSpec));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
            for(int i=0;i<getChildCount();i++){
                android.graphics.Rect p=positions.get(i);getChildAt(i).layout(p.left,p.top,p.right,p.bottom);
            }
        }
    }
    private static TextView stagingMetaChip(Activity a,String label,int fill,int color) {
        TextView chip=stagingChip(a,label,fill,color);
        chip.setPadding(dp(a,11),dp(a,5),dp(a,11),dp(a,5));
        return chip;
    }
    private static void stagingMargin(LinearLayout parent,View child,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=Math.round(top*parent.getResources().getDisplayMetrics().density);
        parent.addView(child,p);
    }
    private static View stagingBinRow(Activity a,StagingNotice.Bin bin) {
        LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(a,12),dp(a,11),dp(a,12),dp(a,11));
        GradientDrawable bg=round(0x33FFFFFF,dp(a,16));
        bg.setStroke(dp(a,1),0x33FFFFFF);row.setBackground(bg);
        ImageView icon=new ImageView(a);icon.setImageResource(R.drawable.ic_warehouse);
        icon.setColorFilter(0xFFE1EEE5);icon.setPadding(dp(a,7),dp(a,7),dp(a,7),dp(a,7));
        icon.setBackground(round(0x33FFFFFF,dp(a,12)));
        TextView code=stagingText(a,bin.code,15.5f,0xFFFFFFFF,true);
        String[] segments=bin.code.split("-");
        String bay=segments.length>=3?" · Bay "+segments[1]:"";
        TextView subtitle=stagingText(a,"Processing staging"+bay,11.5f,0xFFE1EEE5,false);
        LinearLayout labels=new LinearLayout(a);labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(code);labels.addView(subtitle);
        LinearLayout identity=new LinearLayout(a);identity.setGravity(Gravity.TOP);
        identity.addView(icon,new LinearLayout.LayoutParams(dp(a,34),dp(a,34)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(a,8);
        identity.addView(labels,lp);
        TextView part=stagingChip(a,bin.part(),0xFFFFFFFF,0xFF0A5530);
        LinearLayout top=new LinearLayout(a) {
            @Override protected void onMeasure(int w,int h) {
                int available=MeasureSpec.getSize(w);
                int needed=dp(a,34+8+8)+Math.round(code.getPaint().measureText(bin.code))
                        +Math.round(part.getPaint().measureText(bin.part()))+dp(a,22);
                boolean stack=needed>available;
                int orientation=stack?VERTICAL:HORIZONTAL;
                if(getOrientation()!=orientation) {
                    setOrientation(orientation);
                    identity.setLayoutParams(new LinearLayout.LayoutParams(stack?-1:0,-2,stack?0:1));
                    LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-2,-2);
                    if(stack){pp.leftMargin=dp(a,42);pp.topMargin=dp(a,4);}else pp.leftMargin=dp(a,8);
                    part.setLayoutParams(pp);
                }
                super.onMeasure(w,h);
            }
        };
        top.setGravity(Gravity.CENTER_VERTICAL);top.addView(identity,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams initialPart=new LinearLayout.LayoutParams(-2,-2);initialPart.leftMargin=dp(a,8);
        top.addView(part,initialPart);row.addView(top,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout qty=new LinearLayout(a);qty.setOrientation(LinearLayout.VERTICAL);qty.setGravity(Gravity.END);
        qty.addView(stagingText(a,bin.weight(),14.5f,0xFFFFFFFF,true));
        qty.addView(stagingText(a,bin.quantity(),11.5f,0xFFE1EEE5,false));
        LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(-2,-2);qp.gravity=Gravity.END;qp.topMargin=dp(a,8);
        row.addView(qty,qp);
        row.setContentDescription(bin.description());row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        top.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        qty.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        return row;
    }
    public static LinearLayout buildStagingBanner(Activity a,Map<String,String> d) {
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a,18),dp(a,18),dp(a,18),dp(a,18));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0E6B3C,0xFF0A5530});
        bg.setCornerRadius(dp(a,24));box.setBackground(bg);box.setElevation(dp(a,8));
        LinearLayout kicker=new LinearLayout(a);kicker.setGravity(Gravity.CENTER_VERTICAL);
        ImageView bell=new ImageView(a);bell.setImageResource(R.drawable.ic_notification);bell.setColorFilter(0xFFE1EEE5);
        kicker.addView(bell,new LinearLayout.LayoutParams(dp(a,18),dp(a,18)));
        TextView kickerText=stagingText(a,"IN STAGING",12,0xFFE1EEE5,true);
        kickerText.setLetterSpacing(.08f);
        LinearLayout.LayoutParams kp=new LinearLayout.LayoutParams(-2,-2);kp.leftMargin=dp(a,7);kicker.addView(kickerText,kp);
        StagingFlow kickerRow=new StagingFlow(a);kickerRow.addView(kicker);
        TextView ready=stagingChip(a,"READY FOR CREW",0xFFFFFFFF,0xFF0A5530);
        ready.setLetterSpacing(.05f);ready.setPadding(dp(a,11),dp(a,4),dp(a,11),dp(a,4));kickerRow.addView(ready);
        kickerRow.setTag("staging-kicker");
        box.addView(kickerRow);
        stagingMargin(box,stagingText(a,"Lot in staging — "+WarehouseTaskNotice.value(d,"lot","Lot"),20,0xFFFFFFFF,true),10);
        java.util.List<StagingNotice.Bin> bins=StagingNotice.bins(d);
        StagingFlow meta=new StagingFlow(a);
        String programme=d.get("programme"),grade=d.get("grade"),line=d.get("plantLine");
        if(programme!=null&&!programme.trim().isEmpty())meta.addView(stagingMetaChip(a,programme,0xFFFFFFFF,0xFF0A5530));
        if(grade!=null&&!grade.trim().isEmpty()) {
            String displayGrade="PREMIUM".equalsIgnoreCase(grade)?"Premium":grade;
            TextView gradePill=stagingMetaChip(a,displayGrade,0xFFF0E3CD,0xFF71551D);
            meta.addView(gradePill);
        }
        if(line!=null&&!line.trim().isEmpty())meta.addView(stagingMetaChip(a,"Line "+line,0x33FFFFFF,0xFFFFFFFF));
        if(!bins.isEmpty())meta.addView(stagingMetaChip(a,StagingNotice.total(bins),0x33FFFFFF,0xFFFFFFFF));
        stagingMargin(box,meta,10);
        if(bins.isEmpty()){
            stagingMargin(box,stagingText(a,StagingNotice.details(d),14,0xFFE1EEE5,false),8);
        }else{
            boolean first=true;
            for(StagingNotice.Bin bin:bins){stagingMargin(box,stagingBinRow(a,bin),first?12:8);first=false;}
            LinearLayout route=new LinearLayout(a);route.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout from=new LinearLayout(a);from.setOrientation(LinearLayout.VERTICAL);
            from.addView(stagingText(a,"Staging bins",14,0xFFE1EEE5,true));
            from.addView(stagingText(a,"Send the pallet-jack crew here",11.5f,0xFFE1EEE5,false));
            route.addView(from,new LinearLayout.LayoutParams(0,-2,1));
            route.addView(stagingText(a,"  →  ",16,0xFFBFE3CC,true));
            LinearLayout to=new LinearLayout(a);to.setOrientation(LinearLayout.VERTICAL);
            to.addView(stagingText(a,"Calibration",14,0xFFE1EEE5,true));
            to.addView(stagingText(a,"Release bin by bin",11.5f,0xFFE1EEE5,false));
            route.addView(to,new LinearLayout.LayoutParams(-2,-2));
            stagingMargin(box,route,12);
        }
        StagingFlow actions=new StagingFlow(a);
        TextView view=bannerPill(a,"View staging  →",0xFFFFFFFF,0xFF0A5530);
        view.setMinHeight(dp(a,48));view.setContentDescription("View staging");
        view.setOnClickListener(v->StagingNotice.open(a,d));actions.addView(view);
        TextView dismiss=bannerPill(a,"Dismiss",0x33FFFFFF,0xFFFFFFFF);
        dismiss.setMinHeight(dp(a,48));actions.addView(dismiss);
        dismiss.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));
            prefs().edit().putBoolean("dismiss:"+deliveryKey(d),true).apply();
            activeBanner=null;removeBanner();tasksChanged();});
        stagingMargin(box,actions,12);return box;
    }
    private static String dispatchBins(Map<String,String> d) {
        StringBuilder result=new StringBuilder();
        try {
            com.google.gson.JsonArray bins=com.google.gson.JsonParser.parseString(d.get("dispatchBins")).getAsJsonArray();
            for(com.google.gson.JsonElement e:bins){
                com.google.gson.JsonObject bin=e.getAsJsonObject();
                if(result.length()>0)result.append("\n");
                result.append(bin.get("code").getAsString()).append(" · ")
                    .append(bin.get("units").getAsInt()).append(" ").append(WarehouseTaskNotice.value(d,"unit","units"))
                    .append(" · ").append(String.format(java.util.Locale.US,"%,.0f kg",bin.get("kg").getAsDouble()));
            }
        } catch(RuntimeException ignored){}
        return result.toString();
    }
    private static LinearLayout buildDispatchBanner(Activity a,Map<String,String> d) {
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a,18),dp(a,18),dp(a,18),dp(a,18));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xFF0E6B3C,0xFF0A5530});
        bg.setCornerRadius(dp(a,24));box.setBackground(bg);box.setElevation(dp(a,8));
        box.addView(bannerText(a,"IN DISPATCH",12,0xFFE1EEE5,true));
        stagingMargin(box,bannerText(a,"Lot ready to confirm — "+WarehouseTaskNotice.value(d,"lot","Lot"),20,0xFFFFFFFF,true),8);
        StagingFlow pills=new StagingFlow(a);
        pills.addView(stagingChip(a,WarehouseTaskNotice.value(d,"programme","—"),0xFFFFFFFF,0xFF0A5530));
        pills.addView(stagingChip(a,WarehouseTaskNotice.value(d,"grade","—"),0xFFF0E4CA,0xFF725720));
        pills.addView(stagingChip(a,WarehouseTaskNotice.quantity(d),0x33FFFFFF,0xFFFFFFFF));
        stagingMargin(box,pills,10);
        try {
            com.google.gson.JsonArray bins=com.google.gson.JsonParser.parseString(d.get("dispatchBins")).getAsJsonArray();
            for(com.google.gson.JsonElement element:bins){
                com.google.gson.JsonObject bin=element.getAsJsonObject();
                LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(a,12),dp(a,11),dp(a,12),dp(a,11));
                GradientDrawable fill=round(0x33FFFFFF,dp(a,16));fill.setStroke(dp(a,1),0x33FFFFFF);row.setBackground(fill);
                row.addView(stagingText(a,bin.get("code").getAsString(),16,0xFFFFFFFF,true));
                row.addView(stagingText(a,"Part "+bin.get("partIndex").getAsInt()+" of "+bin.get("totalParts").getAsInt(),12,0xFFE1EEE5,false));
                row.addView(stagingText(a,bin.get("units").getAsInt()+" "+bin.get("unit").getAsString()+" · "+
                    String.format(java.util.Locale.US,"%,.0f kg",bin.get("kg").getAsDouble()),14,0xFFFFFFFF,true));
                stagingMargin(box,row,8);
            }
        }catch(RuntimeException ignored){}
        stagingMargin(box,bannerText(a,WarehouseTaskNotice.value(d,"buyer","")+" · "+WarehouseTaskNotice.value(d,"offer",""),14,0xFFE1EEE5,false),10);
        StagingFlow actions=new StagingFlow(a);
        TextView confirm=bannerPill(a,"Confirm dispatch  →",0xFFFFFFFF,0xFF0A5530);
        confirm.setMinHeight(dp(a,48));
        confirm.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));open(a,d);});
        actions.addView(confirm);
        TextView dismiss=bannerPill(a,"Dismiss",0x33FFFFFF,0xFFFFFFFF);dismiss.setMinHeight(dp(a,48));actions.addView(dismiss);
        dismiss.setOnClickListener(v->{markSeen(d.get("farmId"),d.get("eventId"));
            prefs().edit().putBoolean("dismiss:"+deliveryKey(d),true).apply();activeBanner=null;removeBanner();tasksChanged();});
        stagingMargin(box,actions,12);return box;
    }
    static LinearLayout buildBanner(Activity a,Map<String,String> d){
        if("DISPATCH_READY".equals(d.get("taskType")))return buildDispatchBanner(a,d);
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
