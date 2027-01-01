package cn.home.tvguard;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.view.KeyEvent;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;

public final class Guard extends AccessibilityService {
    private static final String TAG="FamilyTV";
    static volatile boolean running;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Session session=new Session();
    private volatile Thread worker;
    private volatile boolean granted;
    private WindowManager wm;
    private Pad pad;
    private Pin pin;
    private SharedPreferences rules;
    private long blockedAt;
    private WatchStore watch;
    private LocalControl remote;
    private PowerManager power;
    private AudioManager audio;
    private boolean timeGate, holdingAudio, pausedForLock;
    private boolean powerEventsRegistered;
    private String gateTitle;
    private boolean gatePolicy;
    private final BroadcastReceiver powerEvents=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent event){
            if(!running || watch==null)return;
            if(Intent.ACTION_SCREEN_ON.equals(event.getAction())){
                requireNewGrant();
                if(power.isInteractive() && watch.time.locked(SystemClock.elapsedRealtime()))showTimeGate();
            }else{
                sleepScreen();
                if(watch.time.enabled())watch.save();
            }
        }
    };
    private void requireNewGrant(){
        if(watch.time.lockForWake()){
            watch.save();
            Log.i(TAG,"waiting for parent");
        }
    }
    private void sleepScreen(){
        if(watch.time.requireParent()){
            requireNewGrant();
            session.reset();
            MainActivity.closeForTimeout();
            if(pad!=null)dismissPad();
        }
        if(timeGate){dismissPad();timeGate=false;releasePlayback();}
    }
    private long reminderEnd;
    private int reminder;
    private final AudioManager.OnAudioFocusChangeListener focusChange=change->{};

    static void approveViewing(Context context,String choice){
        if(!running){
            Toast.makeText(context,"无障碍服务未运行，无法计时",Toast.LENGTH_LONG).show();
            return;
        }
        WatchStore watch=WatchStore.get(context);
        watch.time.approve(choice,SystemClock.elapsedRealtime());
        watch.save();
        boolean active=watch.time.enabled();
        Toast.makeText(context,active?"已开始计时，可观看 "+watch.time.last()+" 分钟":"限时已关闭，恢复正常观看",
                Toast.LENGTH_SHORT).show();
        Log.i(TAG,active?"viewing started":"viewing disabled");
    }

    String controlViewing(String command){
        if(!power.isInteractive())return null;
        WatchTime time=watch.time;
        long now=SystemClock.elapsedRealtime();
        watch.tick(now);
        boolean previousPolicy=time.requireParent();
        String result=time.apply(command,now);
        if(result.equals("ok") && !command.equals("status")){
            watch.save();
            if(previousPolicy!=time.requireParent()){
                MainActivity.closeTimerPrompt();
                if(time.locked(now))showTimeGate();
                return time.snapshot(result,now);
            }
            MainActivity.closeTimerPrompt();
            if(time.locked(now))showTimeGate();
            else{
                if(timeGate)releaseTimeGate();
                String message=time.enabled()?"剩余观看时间约 "+time.minutesLeft(now)+" 分钟":"限时已关闭";
                Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
            }
            Log.i(TAG,"phone timer updated");
        }
        return time.snapshot(result,SystemClock.elapsedRealtime());
    }
    private void releaseTimeGate(){
        dismissPad();
        timeGate=false;
        releasePlayback();
        Log.i(TAG,"time gate released");
    }

    private void sendPause(){
        if(audio==null)return;
        try{
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_MEDIA_PAUSE));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_MEDIA_PAUSE));
            Log.i(TAG,"media pause sent");
        }catch(RuntimeException ex){Log.w(TAG,"media pause unavailable");}
    }
    private final Runnable retryPause=()->{
        if(!timeGate || !pausedForLock || audio==null)return;
        try{
            // Some players ignore the first media key while transferring focus.
            // Only send PAUSE, never the play/pause toggle that could restart a paused video.
            if(audio.isMusicActive())sendPause();
        }catch(RuntimeException ignored){}
    };
    private void pauseForLock(){
        if(pausedForLock)return;
        pausedForLock=true;
        sendPause();
        PlaybackPauseActivity.show(this);
        if(audio==null)return;
        ui.postDelayed(retryPause,1200);
        try{
            holdingAudio=audio.requestAudioFocus(focusChange,AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }catch(RuntimeException ignored){}
    }
    private void releasePlayback(){
        ui.removeCallbacks(retryPause);
        PlaybackPauseActivity.release();
        pausedForLock=false;
        if(holdingAudio)try{audio.abandonAudioFocus(focusChange);}catch(RuntimeException ignored){}
        holdingAudio=false;
    }
    private void showTimeGate(){
        String title=watch.time.lockTitle();
        if(timeGate && pad!=null && title.equals(gateTitle) && gatePolicy==watch.time.requireParent())return;
        gateTitle=title;
        gatePolicy=watch.time.requireParent();
        session.reset();
        dismissPad();
        MainActivity.closeForTimeout();
        timeGate=true;
        pauseForLock();
        PhoneServer.Mode mode=watch.time.awaitingParent()?PhoneServer.Mode.WAKE:PhoneServer.Mode.TIMEUP;
        attach(new Pad(this,title,mode,new Pad.Host(){
            public void done(String selection){
                if(!timeGate || !running || !power.isInteractive())return;
                approveViewing(Guard.this,selection);
                releaseTimeGate();
            }
            public void cancel(){} // Back only hides the QR on the expired prompt.
        }));
    }
    private final Runnable clock=new Runnable(){
        @Override public void run(){
            if(!running)return;
            long now=SystemClock.elapsedRealtime();
            WatchTime time=watch.time;
            watch.tick(now);
            if(timeGate && !time.locked(now))releaseTimeGate();
            if(!power.isInteractive()){
                sleepScreen();
            }else if(time.locked(now)){
                showTimeGate();
            }else if(time.enabled()){
                if(reminderEnd!=time.end()){reminderEnd=time.end();reminder=0;}
                long left=time.remaining(now);
                if(left<=10000 && reminder<2){
                    reminder=2;
                    Toast.makeText(Guard.this,"本次观看还有 10 秒",Toast.LENGTH_SHORT).show();
                }else if(time.last()>1 && left<=60000 && reminder<1){
                    reminder=1;
                    Toast.makeText(Guard.this,"本次观看还有 1 分钟",Toast.LENGTH_SHORT).show();
                }
            }
            ui.postDelayed(this,time.enabled() && !time.locked(now)?Math.min(500,time.remaining(now)):500);
        }
    };

    private Screen currentTask() {
        try {
            ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);
            List<ActivityManager.RunningTaskInfo> tasks=manager.getRunningTasks(1);
            if(tasks.isEmpty())return Screen.UNKNOWN;
            ComponentName top=tasks.get(0).topActivity;
            if(top==null)return Screen.UNKNOWN;
            return Screen.classify(top.getPackageName(),top.getClassName());
        }catch(RuntimeException ex){return Screen.UNKNOWN;}
    }

    @Override protected void onServiceConnected(){
        LocalName.install(getApplicationContext());
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        pin=new Pin(this);
        rules=getSharedPreferences("rules", MODE_PRIVATE);
        watch=WatchStore.get(this);
        if(!powerEventsRegistered){
            IntentFilter filter=new IntentFilter(Intent.ACTION_SHUTDOWN);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(powerEvents,filter);
            powerEventsRegistered=true;
        }
        power=(PowerManager)getSystemService(POWER_SERVICE);
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        if(remote==null)remote=new LocalControl(this,ui,pin);
        running=true;
        requireNewGrant();
        ui.removeCallbacks(clock);
        ui.post(clock);
        if(worker==null){
            worker=new Thread(this::poll,"TVGuard");
            worker.start();
        }
        Log.i(TAG,"ready");
    }

    // Android 6 getRunningTasks can return the launcher even while a different app is
    // foreground. Inspect the focused app and system panels. Do not store diagnostic output.
    private void poll(){
        PowerManager power=(PowerManager)getSystemService(Context.POWER_SERVICE);
        long nextScan=0,nextNetwork=0;
        boolean providing=false;
        while(worker==Thread.currentThread()){
            try{
                granted=checkSelfPermission("android.permission.DUMP")==PackageManager.PERMISSION_GRANTED;
                boolean awake=power.isInteractive();
                boolean paired=awake && !pin.phones().isEmpty();
                if(paired!=providing || SystemClock.elapsedRealtime()>=nextNetwork){
                    remote.update(awake);
                    providing=paired;
                    nextNetwork=SystemClock.elapsedRealtime()+4000;
                }
                Screen task=awake ? currentTask() : Screen.OTHER;
                if(awake && granted){
                    Screen top=inspect(false);
                    if(top!=Screen.UNKNOWN)task=top;
                    if(task==Screen.HOME && SystemClock.elapsedRealtime()>=nextScan){
                        Screen detail=inspect(true);
                        nextScan=SystemClock.elapsedRealtime()+850;
                        if(detail==Screen.SHORT && inspect(false)==Screen.HOME)task=Screen.SHORT;
                        else if(detail.protectedPage())task=detail;
                    }
                }
                if(task!=Screen.HOME && task!=Screen.SHORT)nextScan=0;
                final Screen screen=task;
                ui.post(()->{
                    if(worker==null)return;
                    observe(screen);
                    if(!granted && screen==Screen.HOME && pad==null)checkFocus();
                });
                Thread.sleep(awake ? 310 : 1500);
            }catch(InterruptedException ex){return;}
        }
    }

    private Screen inspect(boolean launcher){
        java.lang.Process p=null;
        try{
            String[] cmd=launcher
                ? new String[]{"/system/bin/dumpsys","activity","-p",Screen.DESK,"top"}
                : new String[]{"/system/bin/dumpsys","window","windows"};
            p=new ProcessBuilder(cmd).redirectErrorStream(true).start();
            try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()),16384)){
                return launcher ? Screen.parse(r) : Screen.foreground(r);
            }
        }catch(IOException|SecurityException e){return Screen.UNKNOWN;}
        finally{if(p!=null)p.destroy();}
    }

    private void checkFocus(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null)return;
        try{
            if(!Screen.DESK.contentEquals(String.valueOf(root.getPackageName())))return;
            AccessibilityNodeInfo f=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if(f!=null)try{if(matchesHeader(f,0))observe(Screen.SHORT);}finally{f.recycle();}
        }finally{root.recycle();}
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!Screen.DESK.contentEquals(String.valueOf(e.getPackageName())))return;
        if(e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED){
            Screen page=Screen.classify(Screen.DESK,String.valueOf(e.getClassName()));
            if(page.protectedPage())observe(page);
        }
        if(granted || e.getEventType()!=AccessibilityEvent.TYPE_VIEW_FOCUSED || pad!=null)return;
        AccessibilityNodeInfo n=e.getSource();
        if(n!=null)try{if(matchesHeader(n,0))observe(Screen.SHORT);}finally{n.recycle();}
    }

    private boolean matchesHeader(AccessibilityNodeInfo n,int depth){
        String id=n.getViewIdResourceName();
        if(id!=null && (id.endsWith(":id/main_header_text")||id.endsWith(":id/header_text"))
             && "短视频".contentEquals(String.valueOf(n.getText())) && n.isVisibleToUser())return true;
        if(depth<3)for(int i=0;i<Math.min(n.getChildCount(),8);i++){
            AccessibilityNodeInfo c=n.getChild(i);
            if(c!=null)try{if(matchesHeader(c,depth+1))return true;}finally{c.recycle();}
        }
        return false;
    }

    private void observe(Screen screen){
        if(watch==null || timeGate || watch.time.locked(SystemClock.elapsedRealtime()))return;
        if(screen==Screen.UNKNOWN)return;
        if(session.visit(screen))dismissPad();
        if(screen==Screen.SHORT){home("短视频已限制");return;}
        if(!session.needsPin() || pad!=null)return;
        if(screen!=Screen.NAV && (!rules.getBoolean(screen.key(),true) || !pin.exists()))return;
        if(pin.exists())showPad(screen);
        else home("请先打开「电视家长锁」设置密码");
    }

    private void home(String message){
        long now=SystemClock.elapsedRealtime();
        if(blockedAt!=0 && now-blockedAt<1200)return;
        blockedAt=now;
        if(!performGlobalAction(GLOBAL_ACTION_HOME))performGlobalAction(GLOBAL_ACTION_BACK);
        if(message!=null)Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
    }

    private void showPad(Screen page){
        attach(new Pad(this,page.label,PhoneServer.Mode.VERIFY,new Pad.Host(){
            public void done(String selection){
                if(session.allow(page)){dismissPad();Log.i(TAG,"authorized");}
            }
            public void cancel(){home(null);}
        }));
    }
    private void attach(Pad view){
        pad=view;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-1,-1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_FULLSCREEN|
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.OPAQUE);
        lp.setTitle(timeGate?"TVGuardTime":"TVGuardPIN");
        try{wm.addView(pad,lp);Log.i(TAG,timeGate?"time gate":"gate");}
        catch(RuntimeException e){pad=null;Log.w(TAG,"overlay unavailable");home(null);}
    }
    private void dismissPad(){
        if(pad!=null){wm.removeViewImmediate(pad);pad=null;}
    }
    @Override public void onInterrupt(){}
    @Override public void onDestroy(){
        running=false;
        if(powerEventsRegistered){unregisterReceiver(powerEvents);powerEventsRegistered=false;}
        if(watch!=null && watch.time.enabled())watch.save();
        Thread thread=worker;worker=null;
        if(thread!=null)thread.interrupt();
        if(remote!=null)remote.close();
        ui.removeCallbacksAndMessages(null);dismissPad();releasePlayback();super.onDestroy();
    }
}
