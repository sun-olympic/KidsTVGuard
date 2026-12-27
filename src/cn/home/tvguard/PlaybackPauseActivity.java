package cn.home.tvguard;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.widget.TextView;
import android.view.Gravity;

/**
 * An accessibility overlay alone leaves Mi TV's DetailsActivity resumed.
 * Put an opaque activity in its own task underneath the QR overlay so the
 * player receives onPause/onStop without finishing its task or losing its position.
 * All calls are on the main thread, and the overlay alone owns authorization.
 */
public final class PlaybackPauseActivity extends Activity {
    private static PlaybackPauseActivity current;
    private static boolean requested;

    static void show(Context context){
        requested=true;
        try{
            context.startActivity(new Intent(context,PlaybackPauseActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION |
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        }catch(RuntimeException unavailable){
            Log.w("FamilyTV","playback pause activity unavailable");
        }
    }

    static void release(){
        requested=false;
        if(current!=null)current.finish();
        current=null;
    }

    private boolean needed(){
        return requested && Guard.running &&
                WatchStore.get(this).time.locked(SystemClock.elapsedRealtime());
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(!needed()){finish();return;}
        current=this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        TextView page=new TextView(this);
        page.setBackgroundColor(0xff0a172c);
        page.setGravity(Gravity.CENTER);
        page.setTextColor(0xfff3f7ff);
        page.setTextSize(26);
        page.setText(WatchStore.get(this).time.waiting()?"正在核对电视时间":"本次观看时间已到");
        setContentView(page);
    }

    @Override protected void onResume(){
        super.onResume();
        if(!needed())finish();
    }

    @Override protected void onDestroy(){
        if(current==this)current=null;
        super.onDestroy();
    }
}
