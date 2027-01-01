package cn.home.tvguard;

import static cn.home.tvguard.PhoneServer.Mode.*;

public final class WatchTest {
    static int cases;
    static void check(boolean v){if(!v)throw new AssertionError("watch check "+(cases+1));cases++;}
    static WatchTime restore(int last,long end,long deadline,long left,String oldBoot,String boot,long now,long wall){
        WatchTime w=new WatchTime(last);
        w.restore(end,deadline,left,oldBoot,boot,now,wall);
        return w;
    }
    static void rebootCases(){
        final long boot=1798342825354L-29067, drift=3113922, start=20616, sync=29067;
        long deadline=boot+60000, oldEnd=drift+60000;
        // Captured MiTV4A clock jump. Both old clocks used to agree on a bogus 52:33.
        WatchTime w=restore(60,oldEnd,deadline,61000,"A","B",start,boot-drift+start);
        check(w.waiting() && w.locked(start) && w.remaining(start)==0);
        check(w.snapshot("ok",start).contains(":locked:0:"));
        check(!w.reconcile(start+500,boot-drift+start+500));
        check(w.reconcile(sync,boot+sync));
        check(!w.waiting() && w.remaining(sync)==60000-sync);
        check(w.reconcile(60000,deadline) && w.locked(60000));
        check(!w.reconcile(61000,boot) && w.locked(61000));
        // Late network clock correction must also shorten a running session.
        w=restore(60,oldEnd,deadline,oldEnd,"A","B",start,boot-drift+start);
        check(w.reconcile(sync,boot+sync) && w.remaining(sync)==60000-sync);
        check(!w.reconcile(sync+1000,boot-drift) && w.remaining(sync+1000)==60000-sync-1000);
        // Old active records, already locked, disabled, and corrupt records.
        check(restore(60,oldEnd,deadline,0,"","B",start,boot-drift+start).locked(start));
        check(restore(60,-1,deadline,0,"A","B",start,boot).locked(start));
        check(!restore(60,0,deadline,0,"A","B",start,boot).enabled());
        check(restore(60,oldEnd,deadline,oldEnd+1,"A","B",start,boot).locked(start));
        check(restore(60,oldEnd,deadline,10000,"A","B",start,boot-drift+start).locked(start));
        check(restore(60,oldEnd,deadline,61000,"A","B",start,deadline).locked(start));
        // Consecutive reboots, including recovery without a kernel boot identifier.
        w=restore(60,oldEnd,deadline,61000,"A","B",start,boot+start);
        check(w.remaining(start)==60000-start);
        w=restore(60,w.end(),w.wallEnd(),w.remaining(start),"B","C",10000,boot+start+15000);
        check(w.remaining(10000)==60000-start-15000);
        check(restore(60,oldEnd,deadline,61000,"","",start,boot+start).remaining(start)==60000-start);
        w=restore(60,oldEnd,boot+300000,301000,"A","B",start,boot-drift+start);
        check(w.waiting() && w.reconcile(start+90000,boot-drift+start+90000) && w.locked(start+90000));
        check(!w.waiting() && !w.reconcile(start+91000,boot+start+91000));
        // Explicit reauthorization while waiting supersedes the old deadline.
        w=restore(60,oldEnd,deadline,61000,"A","B",start,boot-drift+start);
        w.approve("15",sync);w.reconcile(sync,boot+sync);
        check(!w.waiting() && w.remaining(sync)==900000 && w.wallEnd()==boot+sync+900000);
        String rev=w.snapshot("ok",sync).split(":")[1];
        check(w.apply(rev+":add:5",sync).equals("ok") && w.wallEnd()==boot+sync+1200000);
        check(restore(15,w.end(),w.wallEnd(),1200000,"B","B",sync+500,boot+sync+500).remaining(sync+500)==1199500);
    }
    static String rev(WatchTime w){return w.snapshot("ok",1000).split(":")[1];}
    static void wakeCases(){
        WatchTime w=new WatchTime(30);
        check(!w.requireParent() && !w.lockForWake() && !w.locked(1000));
        check(w.apply(rev(w)+":wake:2",1000).equals("invalid"));
        check(w.apply(rev(w)+":wake:1",1000).equals("ok"));
        check(w.requireParent() && !w.enabled());
        String previous=rev(w);
        check(w.lockForWake() && w.locked(1000) && w.awaitingParent());
        check(!w.lockForWake() && w.snapshot("ok",1000).endsWith(":1:1"));
        check(w.apply(previous+":start:30",1000).equals("stale"));
        check(w.apply(rev(w)+":stop",1000).equals("ok") && !w.enabled() && w.requireParent());
        check(w.lockForWake() && w.locked(2000));
        check(w.apply(rev(w)+":start:15",2000).equals("ok") && w.remaining(2000)==900000);
        previous=rev(w);
        check(w.lockForWake() && w.remaining(3000)==0 && w.wallEnd()==0 && w.last()==15);
        check(w.apply(previous+":stop",3000).equals("stale"));
        check(w.apply(rev(w)+":wake:0",3000).equals("ok") && w.locked(3000));
        w.approve("stop",3000);
        check(!w.lockForWake() && !w.locked(3000));
        for(long end:new long[]{0,WatchTime.EXPIRED,WatchTime.AWAITING_PARENT,900000}){
            WatchTime restored=new WatchTime(15);
            restored.restorePolicy(true);
            restored.restore(end,9900000,800000,"A","B",1000,9100000);
            check(restored.awaitingParent() && restored.locked(1000));
            restored.approve("stop",1500);
            check(!restored.locked(1500) && restored.lockForWake());
        }
        check(WAKE.gate() && WAKE.supportsBinding() && WAKE.permits("stop",true));
        check(WAKE.permits("30",true) && !WAKE.permits("settings",true) && !WAKE.permits("",true));
    }
    public static void main(String[] args){
        wakeCases();
        rebootCases();
        long start=123450L, wall=1700000000000L;
        WatchTime w=new WatchTime(0);
        check(!w.enabled() && w.last()==30);
        check(!w.locked(start+9000000L));
        for(String s:new String[]{"0","-5","1.2","015","10 ","361","999999999999","+30","stop","settings",""}){
            check(!WatchTime.validMinutes(s));
        }
        for(String s:new String[]{"1","15","30","45","60","123","360"}){
            check(MANAGE.permits(s,false) && TIMEUP.permits(s,true));
            check(!VERIFY.permits(s,true) && !CHANGE.permits(s,true));
        }
        check(!TIMEUP.permits("settings",true) && MANAGE.permits("settings",true));
        check(!MANAGE.permits("stop",false) && TIMEUP.permits("stop",true));
        check(!TIMEUP.permits("",true) && !MANAGE.permits("",true));
        w.approve("1",start);
        check(w.enabled() && w.minutesLeft(start)==1 && w.last()==1);
        check(w.remaining(start+59999)==1 && !w.locked(start+59999));
        check(w.locked(start+60000) && w.reconcile(start+60000,wall+60000));
        check(w.enabled() && !w.reconcile(start+70000,wall+70000));
        check(w.locked(start+2000000));
        w.approve("15",start+80000);
        check(w.remaining(start+80000)==900000);
        w.approve("17",start+90000);
        check(w.remaining(start+90000)==1020000);
        check(w.minutesLeft(start+150000)==16);
        WatchTime restored=restore(17,w.end(),wall+1110000,1020000,"A","A",start+100000,wall+100000);
        check(restored.remaining(start+100000)==1010000);
        check(restore(17,w.end(),wall+1110000,1020000,"A","B",500,wall+400000).remaining(500)==710000);
        check(restore(17,w.end(),wall+1110000,1020000,"A","A",start+1200000,wall+1200000).locked(start+1200000));
        check(restore(17,WatchTime.EXPIRED,wall,0,"A","B",5,wall-5000).locked(5));
        w.approve("stop",start+110000);
        check(!w.enabled() && w.last()==17 && !w.locked(start+2000000));
        String rev=w.snapshot("ok",start).split(":")[1];
        check("ok".equals(w.apply(rev+":start:30",start)));
        check("stale".equals(w.apply(rev+":lock",start)));
        rev=w.snapshot("ok",start).split(":")[1];
        check("invalid".equals(w.apply(rev+":add:0",start)));
        check("limit".equals(w.apply(rev+":add:331",start)));
        check("ok".equals(w.apply(rev+":add:15",start+1234)));
        check(w.remaining(start+1234)==45*60000L-1234);
        check(restore(w.last(),w.end(),wall+45*60000L,45*60000L,"A","A",start,wall).remaining(start)==45*60000L);
        check("stale".equals(w.apply(rev+":add:15",start+1234)));
        rev=w.snapshot("ok",start).split(":")[1];
        check("ok".equals(w.apply(rev+":lock",start)));
        check(w.locked(start) && w.remaining(start)==0);
        rev=w.snapshot("ok",start).split(":")[1];
        check("stale".equals(w.apply(rev+":add:15",start)));
        check("ok".equals(w.apply(rev+":start:45",start)));
        check(!w.locked(start) && w.remaining(start)==45*60000L);
        System.out.println(cases+" viewing time checks passed");
    }
}
