package cn.home.tvguard;

import android.os.Handler;
import java.io.*;
import java.net.*;
import java.util.Set;
import java.util.concurrent.*;

/** The accessibility service owns the LAN endpoint. Timer updates run on its UI thread. */
final class LocalControl implements RemoteControl.Host {
    private final Guard guard;
    private final Handler ui;
    private final Pin pin;
    private final RemoteControl control;
    private volatile boolean closed;
    LocalControl(Guard service,Handler handler,Pin pin){
        this.guard=service;this.ui=handler;this.pin=pin;
        control=new RemoteControl(this);
    }
    synchronized void update(boolean awake){
        if(closed)return;
        if(awake && !pin.phones().isEmpty()){
            try{
                InterfaceAddress network=LanServer.home();
                LanServer.provide((Inet4Address)network.getAddress(),network.getNetworkPrefixLength(),control);
                return;
            }catch(IOException|RuntimeException noNetwork){}
        }
        LanServer.remove(control);
    }
    synchronized void close(){
        closed=true;
        LanServer.remove(control);
    }
    @Override public Set<String> keys(){return pin.phones();}
    @Override public byte[] asset(String name)throws IOException{
        try(InputStream in=guard.getAssets().open(name)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buffer=new byte[8192];int read;
            while((read=in.read(buffer))!=-1)out.write(buffer,0,read);
            return out.toByteArray();
        }
    }
    @Override public String apply(String key,String command)throws Exception{
        FutureTask<String> work=new FutureTask<>(()->{
            if(closed || !Guard.running || !pin.phones().contains(key))return null;
            return guard.controlViewing(command);
        });
        if(!ui.post(work))return null;
        try{return work.get(3,TimeUnit.SECONDS);}
        finally{work.cancel(false);ui.removeCallbacks(work);}
    }
}
