package cn.home.tvguard;

import java.lang.reflect.Field;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Exercise the actual expiry and cancellation checks without waiting two minutes. */
public final class PhoneLifetimeTest {
    private static void require(boolean value) {if(!value) throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Inet4Address ip=(Inet4Address)InetAddress.getByName("192.0.2.3");
        require(PhoneServer.sameLan(ip,InetAddress.getByName("192.0.2.45"),24));
        require(!PhoneServer.sameLan(ip,InetAddress.getByName("198.51.100.45"),24));
        require(!PhoneServer.sameLan(ip,InetAddress.getByName("192.0.2.131"),25));
        require(!PhoneServer.sameLan(ip,ip,0));
        Field deadline=PhoneServer.class.getDeclaredField("deadline");
        deadline.setAccessible(true);
        AtomicInteger writes=new AtomicInteger();
        PhoneServer s=new PhoneServer(ip,24,"系统设置",PhoneServer.Mode.CHANGE,new PhoneHarness());
        deadline.setLong(s,System.nanoTime()+TimeUnit.SECONDS.toNanos(PhoneServer.SECONDS));
        require(s.active() && s.remaining()==120);
        require(s.commitIfLive(()->writes.incrementAndGet()==1));
        deadline.setLong(s,System.nanoTime()-1);
        require(!s.active() && s.remaining()==0);
        require(!s.commitIfLive(()->writes.incrementAndGet()==2));
        deadline.setLong(s,System.nanoTime()+TimeUnit.SECONDS.toNanos(120));
        s.close();s.close();
        require(!s.active() && !s.commitIfLive(()->writes.incrementAndGet()==2));
        require(writes.get()==1);
        System.out.println("10 phone lifetime and subnet checks passed");
    }
}
