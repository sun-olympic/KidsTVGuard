package cn.home.tvguard;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.nayuki.qrcodegen.QrCode;
import java.io.*;
import java.net.*;

/** A TV prompt. The remote can only leave or request another challenge. */
final class Pad extends LinearLayout implements PhoneServer.Handler {
    interface Host {void done(String selection); void cancel();}
    private final Host host;
    private final int last,left;
    private final boolean enabled,requireParent;
    @Override public boolean requireParent(){return requireParent;}
    private final Pin pin;
    private final PhoneServer.Mode mode;
    private final String feature;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ImageView qr;
    private final TextView status,link;
    private final int u;
    private volatile PhoneServer current;
    private volatile int generation;
    private boolean retry,useIP;
    private int networkRetries;

    Pad(Context context,String feature,PhoneServer.Mode mode,Host host){
        super(context);
        this.host=host;
        WatchTime watch=WatchStore.get(context).time;
        last=mode.timer()?watch.last():WatchTime.DEFAULT;
        left=mode.timer()?watch.minutesLeft(android.os.SystemClock.elapsedRealtime()):0;
        enabled=mode.timer() && watch.enabled();
        requireParent=watch.requireParent();
        pin=new Pin(context);
        this.mode=mode;
        this.feature=feature;
        u=Math.max(1,getResources().getDisplayMetrics().heightPixels/100);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff143a4e,0xff0a172c,0xff101828}));
        setGravity(Gravity.CENTER);
        setFocusableInTouchMode(true);
        setFocusable(true);
        LinearLayout copy=new LinearLayout(context);
        copy.setOrientation(VERTICAL);
        addView(copy,84*u,-2);
        line(copy,"电视家长锁    /    手机授权",3,0xff65edd2,9);
        line(copy,feature,mode==PhoneServer.Mode.MANAGE?5:6,0xfff3f7ff,13).setTypeface(Typeface.DEFAULT_BOLD);
        line(copy,"1    手机与电视连接同一家庭网络",3.4f,0xffdcebf7,8);
        line(copy,mode.gate() && requireParent?"2    手机扫码选时长或本次不限时":mode.timer()?"2    手机扫码选时长，授权后开始计时":mode==PhoneServer.Mode.VERIFY?"2    用家长手机扫码，点击授权":"2    用手机扫码，按提示输入密码",3.4f,0xffdcebf7,8);
        status=line(copy,"",3,0xff65edd2,11);
        line(copy,mode.gate()?"确定键换码    ·    返回键隐藏二维码":"确定键换码    ·    返回键取消",2.6f,0xffadc6dc,7);
        line(copy,"网址打不开时，按右键用 IP，左键用固定名称",2.4f,0xffadc6dc,5);
        link=line(copy,"",2.4f,0xffadc6dc,5);
        qr=new ImageView(context);
        qr.setScaleType(ImageView.ScaleType.CENTER);
        addView(qr,57*u,57*u);
    }
    private TextView line(LinearLayout group,String text,float size,int color,int height){
        TextView view=new TextView(getContext());
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTextSize(0,size*u);
        view.setTextColor(color);
        view.setText(text);
        group.addView(view,-1,height*u);
        return view;
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();requestFocus();start();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    void stop(){
        generation++;
        ui.removeCallbacks(tick);
        PhoneServer s=current;current=null;
        if(s!=null)s.close();
        qr.setImageDrawable(null);
        link.setText("");
        retry=false;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0){
            switch(event.getKeyCode()){
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                    stop();retry=true;
                    if(mode.gate())status.setText("已锁定，按确定键显示二维码");
                    else {status.setText("已取消，按确定键刷新");host.cancel();}
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    networkRetries=0;
                    if(retry || (current!=null && current.active()))start();
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    useIP=event.getKeyCode()==KeyEvent.KEYCODE_DPAD_RIGHT;
                    networkRetries=0;
                    start();
                    break;
            }
        }
        return true;
    }

    private PhoneServer localServer()throws IOException{
        InterfaceAddress network=LanServer.home();
        return new PhoneServer((Inet4Address)network.getAddress(),network.getNetworkPrefixLength(),feature,mode,this,last,left,enabled);
    }
    private static Bitmap bitmap(String url,int max){
        QrCode code=QrCode.encodeText(url,QrCode.Ecc.MEDIUM);
        int unit=Math.max(1,max/(code.size+8)),size=unit*(code.size+8);
        int[] pixels=new int[size*size];
        for(int y=0;y<size;y++)for(int x=0;x<size;x++)
            pixels[y*size+x]=code.getModule(x/unit-4,y/unit-4)?0xff000000:0xffffffff;
        Bitmap b=Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888);
        b.setDensity(Bitmap.DENSITY_NONE);
        return b;
    }
    private void start(){
        stop();
        final int id=generation;
        final boolean numeric=useIP;
        status.setText("正在生成二维码…");
        new Thread(()->{
            PhoneServer s=null;
            try{
                s=localServer();
                final PhoneServer ready=s;
                String url=s.open(numeric);
                String address=url.substring(0,url.indexOf("/q/"));
                Bitmap image=bitmap(url,57*u);
                ui.post(()->{
                    if(generation!=id){ready.close();return;}
                    current=ready;
                    if(ready.manualAddress()!=null)
                        link.setText("临时入口  "+ready.manualAddress());
                    else if(address.endsWith(":"+PhoneServer.PORT) && !pin.phones().isEmpty())
                        link.setText("手机控制页  "+address+"/control");
                    qr.setImageBitmap(image);
                    android.util.Log.i("FamilyTV","QR ready");
                    tick.run();
                });
            }catch(Exception failure){
                if(s!=null)s.close();
                android.util.Log.w("FamilyTV","QR unavailable: "+failure.getClass().getSimpleName());
                ui.post(()->{
                    if(generation!=id)return;
                    retry=true;
                    if(mode.gate() && networkRetries++<10){
                        status.setText("等待家庭网络，正在自动重试…");
                        ui.postDelayed(()->{if(generation==id && isAttachedToWindow())start();},3000);
                    }else status.setText("请检查电视网络，按确定键重试");
                });
            }
        },"TVLock-QR").start();
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            PhoneServer s=current;
            if(s==null || s.succeeded())return;
            if(!s.active()){
                stop();retry=true;
                status.setText("二维码已失效，按确定键刷新");
                return;
            }
            status.setText("二维码还有 "+s.remaining()+" 秒失效");
            ui.postDelayed(this,500);
        }
    };
    @Override public String group(){return pin.group();}
    @Override public byte[] asset(String file)throws IOException{
        try(InputStream in=getContext().getAssets().open(file)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buffer=new byte[8192];int read;
            while((read=in.read(buffer))!=-1)out.write(buffer,0,read);
            return out.toByteArray();
        }
    }
    @Override public String check(PhoneServer source,String oldPin,String newPin,String binding,String proof)throws Exception{
        synchronized(Pin.class){
            if(source!=current || !source.active())return "expired";
            if((mode==PhoneServer.Mode.CREATE)==pin.exists())return "expired";
            if(!proof.isEmpty())return source.matches(pin.phones(),proof)?"ok":"unbound";
            if(mode!=PhoneServer.Mode.CREATE && !pin.check(oldPin)){
                int seconds=pin.waitSeconds();
                return seconds>0?"wait:"+seconds:"wrong";
            }
            if(mode==PhoneServer.Mode.REVOKE)return pin.revoke(source)?"ok":"invalid";
            if(mode.supportsBinding())return binding.isEmpty()?"ok":pin.bind(source,binding);
            if(!pin.save(newPin,source))return "invalid";
            return "ok";
        }
    }
    @Override public void accepted(PhoneServer source){
        ui.post(()->{
            if(current==source && isAttachedToWindow()){
                stop();
                host.done(source.selection());
            }
        });
    }
}
