package cn.home.tvguard;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Loopback only, uses synthetic test credentials. Not included in the APK. */
public class PhoneHarness implements PhoneServer.Handler {
    CountDownLatch done;
    final AtomicInteger attempts=new AtomicInteger();
    final Set<String> keys=new HashSet<>();
    String group=UUID.randomUUID().toString();
    boolean wake;
    @Override public boolean requireParent(){return wake;}
    @Override public String group(){return group;}
    @Override public byte[] asset(String path)throws IOException{return Files.readAllBytes(Paths.get("assets",path));}
    @Override public String check(PhoneServer s,String old,String next,String binding,String proof)throws Exception{
        attempts.incrementAndGet();
        if(!proof.isEmpty())return s.matches(keys,proof)?"ok":"unbound";
        if(s.mode!=PhoneServer.Mode.CREATE && !old.equals("123456"))return old.equals("888888")?"wait:60":"wrong";
        if(s.mode.supportsBinding()){
            if(!binding.isEmpty())keys.add(binding);
        }else{
            if(s.mode!=PhoneServer.Mode.REVOKE && !next.equals("654321"))return "invalid";
            keys.clear();group=UUID.randomUUID().toString();
        }
        return "ok";
    }
    @Override public void accepted(PhoneServer s){done.countDown();}
    public static void main(String[] args)throws Exception{
        PhoneHarness h=new PhoneHarness();
        Inet4Address ip=(Inet4Address)InetAddress.getByName("127.0.0.1");
        int last=30;
        boolean enabled=false;
        for(String arg:args){
            PhoneServer.Mode mode=PhoneServer.Mode.valueOf(arg);
            String title=arg.equals("VERIFY")?"导航管理":arg.equals("CREATE")?"首次设置家长密码":
                    arg.equals("REVOKE")?"解除全部手机绑定":"修改家长密码";
            h.wake=mode==PhoneServer.Mode.WAKE;
            if(h.wake)enabled=true;
            if(mode.timer())title=h.wake?"开机需家长授权":mode==PhoneServer.Mode.TIMEUP?"本次观看时间已到":"观看限时与保护设置";
            h.done=new CountDownLatch(1);
            h.attempts.set(0);
            try(PhoneServer s=new PhoneServer(ip,8,title,mode,h,last,mode==PhoneServer.Mode.MANAGE && enabled?5:0,enabled)){
                System.out.println(s.open());
                if(!h.done.await(45,TimeUnit.SECONDS))throw new AssertionError("timeout");
                if(s.active() || s.commitIfLive(()->true))throw new AssertionError("reused");
                if(WatchTime.validMinutes(s.selection())){last=Integer.parseInt(s.selection());enabled=true;}
                if("stop".equals(s.selection()))enabled=false;
                System.out.println("accepted:"+h.attempts+(mode.timer()?":"+s.selection():""));
            }
        }
    }
}
