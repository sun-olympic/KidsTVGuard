package cn.home.tvguard;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.IOException;
import java.net.Inet4Address;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.jmdns.JmDNS;
import javax.jmdns.impl.JmDNSImpl;

/** Publish one installation-specific IPv4 host name while the LAN server is open.
 * Never use a hardware identifier or a pairing credential as the public name. */
final class LocalName implements LanServer.Name {
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private final CountDownLatch ready=new CountDownLatch(1);
    private final String domain;
    private volatile JmDNS dns;
    private volatile boolean closed;
    private WifiManager.MulticastLock multicast;

    static void install(Context app){
        SharedPreferences prefs=app.getSharedPreferences("rules",Context.MODE_PRIVATE);
        String label=prefs.getString("localHost",null);
        if(label==null){
            label="tv-"+UUID.randomUUID().toString().substring(0,8);
            if(!prefs.edit().putString("localHost",label).commit())return;
        }
        final String name=label;
        LanServer.publisher=ip->new LocalName(app,ip,name);
    }

    private LocalName(Context app,Inet4Address ip,String label){
        domain=label+".local";
        io.execute(()->{
            try{
                if(closed)return;
                WifiManager wifi=(WifiManager)app.getSystemService(Context.WIFI_SERVICE);
                if(wifi!=null && wifi.isWifiEnabled()){
                    multicast=wifi.createMulticastLock("TVGuard-mdns");
                    multicast.setReferenceCounted(false);
                    multicast.acquire();
                }
                dns=JmDNS.create(ip,label);
            }catch(IOException|RuntimeException|LinkageError unavailable){
                Log.w("FamilyTV","local name unavailable, using IP");
                release();
            }finally{ready.countDown();}
        });
    }

    @Override public String host(boolean wait){
        if(wait)try{ready.await(6,TimeUnit.SECONDS);}
        catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        JmDNS current=dns;
        if(closed || current==null)return null;
        if(wait && current instanceof JmDNSImpl && !((JmDNSImpl)current).waitForAnnounced(6000))return null;
        // A name conflict must never silently move the parent to another host.
        return !closed && current!=null && (domain+".").equalsIgnoreCase(current.getHostName())?domain:null;
    }

    @Override public void close(){
        closed=true;
        io.execute(this::release);
    }
    private void release(){
        JmDNS current=dns;
        dns=null;
        try{if(current!=null)current.close();}catch(IOException|RuntimeException ignored){}
        if(multicast!=null){
            try{if(multicast.isHeld())multicast.release();}catch(RuntimeException ignored){}
            multicast=null;
        }
    }
}
