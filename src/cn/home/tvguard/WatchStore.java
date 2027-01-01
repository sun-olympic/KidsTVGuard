package cn.home.tvguard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;

/** Shared by the service and the settings activity on the main thread. */
final class WatchStore {
    private static WatchStore instance;
    static WatchStore get(Context context){
        if(instance==null)instance=new WatchStore(context.getApplicationContext());
        return instance;
    }
    final WatchTime time;
    private final SharedPreferences data;
    private final String boot;
    private long nextCheckpoint;
    private static String bootId(Context context){
        // Android 6 on the Mi TV predates Settings.Global.BOOT_COUNT.
        try(BufferedReader in=new BufferedReader(new FileReader("/proc/sys/kernel/random/boot_id"))){
            String id=in.readLine();
            if(id!=null && id.length()==36)return id;
        }catch(IOException|SecurityException ignored){}
        try{
            int count=Settings.Global.getInt(context.getContentResolver(),"boot_count",-1);
            if(count>=0)return "count:"+count;
        }catch(SecurityException ignored){}
        return "";
    }
    private WatchStore(Context context){
        data=context.getSharedPreferences("viewing",Context.MODE_PRIVATE);
        boot=bootId(context);
        time=new WatchTime(data.getInt("minutes",WatchTime.DEFAULT));
        time.restorePolicy(data.getBoolean("requireParent",false));
        time.restore(data.getLong("end",0),data.getLong("wallEnd",0),data.getLong("left",0),
                data.getString("boot",""),boot,SystemClock.elapsedRealtime(),System.currentTimeMillis());
        if(time.enabled() && !time.waiting())save();
        Log.i("FamilyTV","timer restore: "+(time.awaitingParent()?"parent":time.waiting()?"waiting":!time.enabled()?"off":
                time.end()==WatchTime.EXPIRED?"locked":"active")+", boot marker="+!boot.isEmpty());
    }
    void tick(long now){
        if(time.reconcile(now,System.currentTimeMillis())){
            persist(now,true);
            Log.i("FamilyTV",time.locked(now)?"viewing expired":"viewing clock corrected");
        }else if(time.enabled() && !time.locked(now) && now>=nextCheckpoint){
            persist(now,false);
        }
    }
    void save(){
        long now=SystemClock.elapsedRealtime();
        time.reconcile(now,System.currentTimeMillis());
        persist(now,true);
    }
    private void persist(long now,boolean immediate){
        SharedPreferences.Editor edit=data.edit().putBoolean("requireParent",time.requireParent());
        if(!time.waiting()){
            nextCheckpoint=now+10000;
            edit.putInt("minutes",time.last()).putLong("end",time.end())
                    .putLong("wallEnd",time.wallEnd()).putLong("left",time.remaining(now)).putString("boot",boot);
        }
        if(!immediate)edit.apply();
        else if(!edit.commit())Log.w("FamilyTV","timer checkpoint write failed");
    }
}
