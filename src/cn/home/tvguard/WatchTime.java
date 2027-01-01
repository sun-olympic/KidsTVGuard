package cn.home.tvguard;

/** Local session measured from approval using Android elapsedRealtime, including standby. */
final class WatchTime {
    static final int DEFAULT=30;
    static final int MAX=360;
    static final long MINUTE=60000L;
    static final long OFF=0, EXPIRED=-1, AWAITING_PARENT=-2;
    private boolean requireParent;
    private int last;
    private long end,wallEnd;
    private long waitUntil;
    private static final long CLOCK_SLOP=2000, SYNC_WAIT=90000;
    private long revision=System.nanoTime() & Long.MAX_VALUE;

    WatchTime(int last){
        this.last=last>=1 && last<=MAX?last:DEFAULT;
    }
    boolean requireParent(){return requireParent;}
    boolean awaitingParent(){return end==AWAITING_PARENT;}
    String lockTitle(){
        return awaitingParent()?"开机需家长授权":waiting()?"正在核对电视时间":"本次观看时间已到";
    }
    // A grant belongs to one awake session. Never carry it across a service restart.
    boolean lockForWake(){
        if(!requireParent || awaitingParent())return false;
        end=AWAITING_PARENT;
        wallEnd=waitUntil=0;
        revision++;
        return true;
    }
    void restorePolicy(boolean required){
        requireParent=required;
    }
    // The saved elapsed deadline is meaningful only within the original boot.
    // A cold start also consumes the time already spent booting the TV.
    void restore(long savedEnd,long deadline,long left,String savedBoot,String boot,long now,long wall){
        if(requireParent || savedEnd==AWAITING_PARENT){end=AWAITING_PARENT;return;}
        if(savedEnd==OFF)return;
        end=EXPIRED;
        // Older releases have no remaining-time checkpoint. Never turn one into a new grant.
        if(left<=0 || left>MAX*MINUTE || savedEnd<left || deadline<=left)return;
        boolean identified=!savedBoot.isEmpty() && !boot.isEmpty();
        boolean reboot=identified?!savedBoot.equals(boot):now<savedEnd-left;
        if(!reboot && now<savedEnd-left)return;
        end=reboot?left:savedEnd;
        wallEnd=deadline;
        if(now>=end){end=EXPIRED;return;}
        if(wallEnd-wall>end-now+CLOCK_SLOP){
            // Keep the gate closed while the TV's RTC is behind the last checkpoint.
            waitUntil=now+SYNC_WAIT;
        }else if(wallEnd>wall)end=Math.min(end,now+(wallEnd-wall));
        reconcile(now,wall);
    }
    boolean waiting(){return waitUntil!=0;}
    // Recheck after startup: the Mi TV can set its clock *after* starting the service.
    // Moving the wall clock backwards can never push either deadline out.
    boolean reconcile(long now,long wall){
        if(end<=OFF)return false;
        if(now>=end || (waiting() && now>=waitUntil) || (wallEnd>0 && wall>=wallEnd)){
            end=EXPIRED;waitUntil=0;revision++;return true;
        }
        if(wallEnd==0)wallEnd=wall+(end-now);
        long wallLeft=wallEnd-wall;
        if(waiting() && wallLeft>end-now+CLOCK_SLOP)return false;
        if(waiting() || wallLeft<end-now-CLOCK_SLOP){
            waitUntil=0;
            end=Math.min(end,now+wallLeft);
            revision++;return true;
        }
        return false;
    }
    long wallEnd(){return wallEnd;}
    static boolean validMinutes(String choice){
        return choice.matches("[1-9][0-9]{0,2}") && Integer.parseInt(choice)<=MAX;
    }
    void approve(String choice,long now){
        if("stop".equals(choice)){end=OFF;wallEnd=waitUntil=0;revision++;return;}
        if(!validMinutes(choice))throw new IllegalArgumentException("duration");
        last=Integer.parseInt(choice);
        end=now+last*MINUTE;wallEnd=waitUntil=0;revision++;
    }
    // Clients must act on the state they saw. Two phones cannot overwrite a newer decision.
    String apply(String command,long now){
        if(command.equals("status"))return "ok";
        String[] parts=command.split(":",-1);
        if(parts.length<2 || !parts[0].equals(Long.toString(revision)))return "stale";
        String action=parts[1];
        if(action.equals("wake") && parts.length==3){
            if(!"1".equals(parts[2]) && !"0".equals(parts[2]))return "invalid";
            requireParent="1".equals(parts[2]);
            // Changing the preference does not grant viewing or interrupt the current session.
            revision++;
            return "ok";
        }
        if(action.equals("lock") && parts.length==2){
            if(locked(now))return "stale";
            end=EXPIRED;wallEnd=waitUntil=0;revision++;return "ok";
        }
        if(action.equals("stop") && parts.length==2){
            if(!enabled())return "stale";
            approve("stop",now);return "ok";
        }
        if(parts.length!=3 || !validMinutes(parts[2]))return "invalid";
        if(action.equals("start")){
            if(enabled() && !locked(now))return "stale";
            approve(parts[2],now);return "ok";
        }
        if(!action.equals("add"))return "invalid";
        if(!enabled() || locked(now))return "stale";
        long extra=Integer.parseInt(parts[2])*MINUTE;
        if(remaining(now)+extra>MAX*MINUTE)return "limit";
        end+=extra;
        if(wallEnd>0)wallEnd+=extra;
        revision++;return "ok";
    }
    String snapshot(String result,long now){
        String state=!enabled()?"off":locked(now)?"locked":"active";
        return result+":"+revision+":"+state+":"+remaining(now)+":"+last+":"+
                (requireParent?"1":"0")+":"+(awaitingParent()?"1":"0");
    }
    int last(){return last;}
    long end(){return end;}
    boolean enabled(){return end!=OFF;}
    boolean locked(long now){return waiting() || (enabled() && now>=end);}
    long remaining(long now){return waiting()?0:Math.max(0,end-now);}
    int minutesLeft(long now){return (int)((remaining(now)+MINUTE-1)/MINUTE);}
}
