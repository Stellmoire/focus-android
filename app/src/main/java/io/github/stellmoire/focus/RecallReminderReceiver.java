package io.github.stellmoire.focus;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Inexact local alarms; reboot and clock change rebuild from private Lab files. */
public final class RecallReminderReceiver extends BroadcastReceiver {
    static final String OPEN="focus.openDelayed", ENABLED="recall-reminders-enabled";
    private static final String ACTION="io.github.stellmoire.focus.RECALL_DUE", CHANNEL="recall";
    private static final int NOTICE=1101,REQUEST=1102;
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    @Override public void onReceive(Context c,Intent intent){
        PendingResult result=goAsync();Context app=c.getApplicationContext();
        WORK.execute(()->{try{rebuild(app);}catch(Exception e){FocusApplication.record(app,"reminder",e);}finally{result.finish();}});
    }
    static void refresh(Context c){
        Context app=c.getApplicationContext();
        WORK.execute(()->{try{rebuild(app);}catch(Exception e){FocusApplication.record(app,"reminder",e);}});
    }
    static boolean allowed(Context c){
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager n=c.getSystemService(NotificationManager.class);
        if(n==null||!n.areNotificationsEnabled())return false;
        NotificationChannel channel=n.getNotificationChannel(CHANNEL);
        return channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static JSONObject json(String s){try{return new JSONObject(s);}catch(JSONException e){return new JSONObject();}}
    private static void rebuild(Context c)throws Exception{
        SharedPreferences prefs=c.getSharedPreferences("focus",Context.MODE_PRIVATE);
        AlarmManager alarm=c.getSystemService(AlarmManager.class);
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(alarm==null||nm==null)return;
        PendingIntent fire=PendingIntent.getBroadcast(c,REQUEST,new Intent(c,RecallReminderReceiver.class).setAction(ACTION),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        alarm.cancel(fire);
        if(!prefs.getBoolean(ENABLED,false)||!allowed(c)){nm.cancel(NOTICE);return;}
        JSONArray history;
        try{history=new JSONArray(prefs.getString("lab-history","[]"));}catch(JSONException e){return;}
        JSONArray tasks=new JSONArray();
        File[] files=new File(c.getFilesDir(),"lab-packages").listFiles((dir,n)->n.endsWith(".json"));
        if(files!=null)for(File f:files){
            try(FileInputStream in=new FileInputStream(f)){
                JSONObject p=new JSONObject(new String(BackupCodec.read(in,LabPackage.MAX_BYTES),StandardCharsets.UTF_8));
                if(p.has("parentResultId"))tasks.put(new JSONObject().put("parentResultId",p.getString("parentResultId")).put("dueAt",p.optLong("dueAt")));
            }catch(Exception e){FocusApplication.record(c,"reminder-package",e);}
        }
        JSONObject pending=RecallReminderPlan.pending(tasks,history);
        JSONObject notified=json(prefs.getString("recall-reminders-notified","{}"));
        long now=System.currentTimeMillis();List<String> ready=RecallReminderPlan.ready(pending,notified,now);
        if(!ready.isEmpty()&&prefs.getBoolean(ENABLED,false)&&allowed(c)){
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Отложенная память",NotificationManager.IMPORTANCE_DEFAULT));
            Intent open=new Intent(c,MainActivity.class).putExtra(OPEN,true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(c,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_lab)
                .setContentTitle("FOCUS · Отложенная память").setContentText("Доступна проверка памяти. Открой Reading Lab.")
                .setContentIntent(tap).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
            // The grant may change between the checks; do not mark a failed delivery.
            try{
                if(Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED){
                    nm.notify(NOTICE,n);notified=RecallReminderPlan.mark(pending,notified,ready);
                }
            }catch(SecurityException ignored){}
        }else notified=RecallReminderPlan.mark(pending,notified,Collections.emptyList());
        if(!prefs.getBoolean(ENABLED,false)||!allowed(c)){nm.cancel(NOTICE);return;}
        prefs.edit().putString("recall-reminders-notified",notified.toString()).apply();
        if(pending.length()==0)nm.cancel(NOTICE);
        long next=RecallReminderPlan.next(pending,notified);
        if(next!=Long.MAX_VALUE)alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,Math.max(now+60000L,next),fire);
    }
}
