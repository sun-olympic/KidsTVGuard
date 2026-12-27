package cn.home.tvguard;

import android.app.Activity;
import cn.home.tvguard.PhoneServer.Mode;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private int u;
    private static MainActivity visible;
    private Pad prompt;
    private Mode promptMode;
    static void closeTimerPrompt(){
        if(visible!=null && visible.prompt!=null && visible.promptMode==Mode.MANAGE)closeForTimeout();
    }
    static void closeForTimeout(){
        MainActivity activity=visible;
        if(activity!=null){
            if(activity.prompt!=null)activity.prompt.stop();
            activity.finish();
        }
    }
    private SharedPreferences prefs;
    private static final int MINT=0xff65edd2, WHITE=0xfff3f7ff, MUTED=0xffb2c7dd;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        u=Math.max(1,getResources().getDisplayMetrics().heightPixels/100);
        prefs=getSharedPreferences("rules",MODE_PRIVATE);
        visible=this;
        if(Guard.running && WatchStore.get(this).time.locked(android.os.SystemClock.elapsedRealtime())){
            finish();return;
        }
        password(!new Pin(this).exists()?Mode.CREATE:Guard.running?Mode.MANAGE:Mode.VERIFY);
    }

    private void password(Mode mode){
        boolean editing=mode==Mode.CHANGE || mode==Mode.REVOKE;
        String title=mode==Mode.CHANGE?"修改家长密码":mode==Mode.REVOKE?"解除全部手机绑定":
                mode==Mode.CREATE?"首次设置家长密码":mode==Mode.MANAGE?"观看限时与保护设置":"保护设置";
        promptMode=mode;
        prompt=new Pad(this,title,mode,new Pad.Host(){
            public void done(String selection){
                if(isFinishing())return;
                if(mode==Mode.MANAGE && !"settings".equals(selection)){
                    Guard.approveViewing(MainActivity.this,selection);
                    finish();return;
                }
                if(mode!=Mode.VERIFY && mode!=Mode.MANAGE)Toast.makeText(MainActivity.this,
                        mode==Mode.REVOKE?"已解除全部绑定":"家长密码已保存",Toast.LENGTH_SHORT).show();
                settings();
            }
            public void cancel(){if(editing)settings();else finish();}
        });
        setContentView(prompt);
    }

    private TextView text(String value,float size,int color){
        TextView t=new TextView(this);
        t.setText(value); t.setTextColor(color); t.setTextSize(0,size*u);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void settings(){
        prompt=null;
        LinearLayout bg=new LinearLayout(this);
        bg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff142e43,0xff0a172c,0xff101828}));
        bg.setGravity(Gravity.CENTER);
        LinearLayout col=new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        bg.addView(col,new LinearLayout.LayoutParams(Math.min(108*u,getResources().getDisplayMetrics().widthPixels-12*u),-2));
        boolean ready=Guard.running && checkSelfPermission("android.permission.DUMP")==PackageManager.PERMISSION_GRANTED;
        col.addView(text(ready?"电视家长锁    /    保护运行中":"电视家长锁    /    请检查无障碍服务与诊断权限",2.7f,
                ready?MINT:0xffffc670),-1,6*u);
        TextView title=text("选择需要手机授权的功能",5,WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title,-1,9*u);
        col.addView(text("导航管理始终加锁，短视频自动退出。",2.8f,MUTED),-1,7*u);
        for(Screen feature:Screen.OPTIONS)row(col,feature,null);
        row(col,null,Mode.CHANGE);
        row(col,null,Mode.REVOKE);
        col.addView(text("上下键选择    ·    确定键切换并保存    ·    返回键退出",2.5f,MUTED),-1,8*u);
        setContentView(bg);
        col.getChildAt(3).requestFocus();
    }
    private void row(LinearLayout col, Screen feature, Mode action){
        int count=new Pin(this).phones().size();
        boolean revoke=action==Mode.REVOKE;
        LinearLayout line=new LinearLayout(this);
        line.setFocusable(true);line.setFocusableInTouchMode(true);
        line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(u*4,0,u*4,0);
        TextView label=text(revoke?"解除全部手机绑定":feature==null?"修改家长密码":feature.label,3.5f,WHITE);
        TextView state=text("",3,MINT);
        line.addView(label,new LinearLayout.LayoutParams(0,-1,1));line.addView(state,-2,-1);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,10*u);size.topMargin=2*u;
        col.addView(line,size);
        Runnable paint=()->{
            boolean focus=line.hasFocus();
            boolean locked=feature!=null && prefs.getBoolean(feature.key(),true);
            GradientDrawable shape=new GradientDrawable();
            shape.setCornerRadius(1.5f*u);
            shape.setColor(focus?MINT:0xff20374f); line.setBackground(shape);
            label.setTextColor(focus?0xff092838:WHITE);
            state.setTextColor(focus?0xff092838:locked?MINT:MUTED);
            state.setText(revoke?"已绑定 "+count+" 个浏览器  ›":feature==null?"手机扫码  ›":locked?"已加锁":"未加锁");
        };
        line.setOnFocusChangeListener((v,focused)->paint.run());
        line.setOnClickListener(v->{
            if(revoke && count==0){Toast.makeText(this,"还没有绑定的手机",Toast.LENGTH_SHORT).show();return;}
            if(action!=null){password(action);return;}
            prefs.edit().putBoolean(feature.key(),!prefs.getBoolean(feature.key(),true)).apply();
            paint.run();
        });
        paint.run();
    }
    @Override protected void onStop(){
        if(visible==this)visible=null;
        if(prompt!=null)prompt.stop();
        super.onStop();if(!isFinishing())finish();
    }
}
