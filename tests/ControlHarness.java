package cn.home.tvguard;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class ControlHarness extends PhoneHarness implements RemoteControl.Host {
    final WatchTime watch=new WatchTime(30);
    @Override public Set<String> keys(){return new HashSet<>(keys);}
    @Override public synchronized String apply(String key,String command){
        if(!keys.contains(key))return null;
        long now=System.nanoTime()/1000000L;
        return watch.snapshot(watch.apply(command,now),now);
    }
    public static void main(String[] args)throws Exception{
        ControlHarness h=new ControlHarness();
        RemoteControl controller=new RemoteControl(h);
        Inet4Address ip=(Inet4Address)InetAddress.getByName("127.0.0.1");
        LanServer.provide(ip,8,controller);
        try{
            for(PhoneServer.Mode m:new PhoneServer.Mode[]{PhoneServer.Mode.VERIFY,PhoneServer.Mode.REVOKE}){
                h.done=new CountDownLatch(1);
                try(PhoneServer prompt=new PhoneServer(ip,8,"测试",m,h)){
                    System.out.println(prompt.open());
                    if(!h.done.await(60,TimeUnit.SECONDS))throw new AssertionError();
                }
            }
            System.out.println("revoked");
            System.in.read();
        }finally{LanServer.remove(controller);}
    }
}
