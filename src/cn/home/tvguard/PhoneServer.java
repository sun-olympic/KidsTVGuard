package cn.home.tvguard;

import java.io.*;
import java.net.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import static java.nio.charset.StandardCharsets.*;

/** A single, expiring TV prompt. Only an active prompt can accept a PIN. */
final class PhoneServer implements Closeable {
    enum Mode { VERIFY, CREATE, CHANGE, REVOKE, MANAGE, TIMEUP, WAKE;
        boolean gate(){return this==TIMEUP || this==WAKE;}
        boolean timer(){return this==MANAGE || gate();}
        boolean supportsBinding(){return this==VERIFY || timer();}
        boolean permits(String choice,boolean enabled){
            if(!timer())return choice.isEmpty();
            if("settings".equals(choice))return this==MANAGE;
            if("stop".equals(choice))return enabled;
            return WatchTime.validMinutes(choice);
        }
    }
    private final int last, left;
    private final boolean enabled;
    private String selection="";
    String selection(){return selection;}
    // A browser origin includes the port. Share the same origin with the bound controller.
    static final int PORT=38741;
    interface Handler {
        default boolean requireParent(){return false;}
        String group();
        byte[] asset(String file) throws IOException;
        String check(PhoneServer source, String oldPin, String newPin, String binding, String proof) throws Exception;
        void accepted(PhoneServer source);
    }
    static final int SECONDS=120;
    private static final SecureRandom RANDOM=new SecureRandom();
    private static KeyPair pair;
    private static synchronized KeyPair keys() throws GeneralSecurityException {
        if(pair==null){
            KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048,RANDOM);
            pair=gen.generateKeyPair();
        }
        return pair;
    }
    final Handler handler;
    final Mode mode;
    private final String label;
    private final Inet4Address address;
    private final int prefix;
    private final String ticket;
    private String shortcut,target,authority;
    private int wrongLinks;
    synchronized String manualLink(String code,String host){
        if(shortcut==null || !active() || !authority.equals(host) || wrongLinks>=5)return null;
        if(!shortcut.equals(code)){wrongLinks++;return null;}
        return target;
    }
    String manualAddress(){return shortcut==null?null:"http://"+authority+"/"+shortcut;}
    boolean matches(Set<String> keys, String proof)throws GeneralSecurityException{
        return mode.supportsBinding() && active() && Bindings.matches(keys,mode.name(),ticket,selection,proof);
    }
    private final AtomicBoolean busy=new AtomicBoolean();
    private volatile LanServer lan;
    final String path;
    private volatile boolean closed,consumed;
    private volatile long deadline;
    private String modulus;
    private KeyPair key;
    byte[] page;

    PhoneServer(Inet4Address address, int prefix, String label, Mode mode, Handler handler) {
        this(address,prefix,label,mode,handler,WatchTime.DEFAULT,0,false);
    }
    PhoneServer(Inet4Address address,int prefix,String label,Mode mode,Handler handler,int last,int left,boolean enabled){
        this.last=last;this.left=left;this.enabled=enabled;
        this.address=address; this.prefix=prefix; this.label=label; this.mode=mode; this.handler=handler;
        byte[] nonce=new byte[20]; RANDOM.nextBytes(nonce); ticket=hex(nonce);
        RANDOM.nextBytes(nonce);path="/q/"+hex(nonce);
    }
    static String hex(byte[] in) {
        StringBuilder b=new StringBuilder(in.length*2);
        for(byte v:in)b.append(Character.forDigit((v>>4)&15,16)).append(Character.forDigit(v&15,16));
        return b.toString();
    }
    static boolean sameLan(InetAddress a, InetAddress b, int bits){
        if(!(a instanceof Inet4Address) || !(b instanceof Inet4Address) || bits<1 || bits>32)return false;
        byte[] x=a.getAddress(), y=b.getAddress();
        for(int i=0;i<bits;i++)if(((x[i/8]^y[i/8]) & (128>>(i%8)))!=0)return false;
        return true;
    }
    String open() throws Exception {return open(false);}
    String open(boolean useIP) throws Exception {
        key=keys();
        RSAPublicKey pub=(RSAPublicKey)key.getPublic();
        modulus=pub.getModulus().toString(16);
        String digest=hex(MessageDigest.getInstance("SHA-256").digest(modulus.getBytes(US_ASCII))).substring(0,24);
        String template=new String(handler.asset("index.html"),UTF_8);
        page=template.replace("@@MINUTES@@",Integer.toString(last)).replace("@@LEFT@@",Integer.toString(left))
                .replace("@@WAKE@@",handler.requireParent()?"yes":"no")
                .replace("@@ENABLED@@",enabled?"yes":"no").replace("@@GROUP@@",handler.group()).replace("@@FEATURE@@",label).replace("@@MODE@@",mode.name())
                .replace("@@MODULUS@@",modulus).replace("@@EXP@@",pub.getPublicExponent().toString(16))
                .getBytes(UTF_8);
        synchronized(this){
            if(closed)throw new IOException("closed");
            lan=LanServer.attach(address,prefix,this);
            page=new String(page,UTF_8).replace("@@CAN_BIND@@",lan.fixed?"yes":"no").getBytes(UTF_8);
            deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(SECONDS);
        }
        String stable=useIP?null:lan.alias(true);
        synchronized(this){
            if(!active())throw new IOException("network changed");
            deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(SECONDS);
            authority=stable==null?lan.host:stable;
            target=path+"#"+ticket+"."+digest;
            // Short-lived alternative to scanning a management QR. This only opens
            // the form. The existing PIN or browser proof is still mandatory.
            if(mode.timer())shortcut=String.format(Locale.ROOT,"%08d",RANDOM.nextInt(100000000));
            return "http://"+authority+target;
        }
    }
    int remaining(){return (int)Math.max(0,(deadline-System.nanoTime()+999999999L)/1000000000L);}
    boolean succeeded(){return consumed;}
    boolean active(){return !closed && !consumed && deadline-System.nanoTime()>0 && (lan==null || lan.live());}
    synchronized boolean commitIfLive(java.util.concurrent.Callable<Boolean> write)throws Exception{
        return active() && write.call();
    }
    String authorize(byte[] encrypted){
        if(!busy.compareAndSet(false,true))return "busy";
        try{
            if(!active())return "expired";
            Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPPadding");
            rsa.init(Cipher.DECRYPT_MODE,key.getPrivate(),new OAEPParameterSpec(
                    "SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT));
            String[] parts=new String(rsa.doFinal(encrypted),US_ASCII).split(":",-1);
            if(parts.length!=7 || !MessageDigest.isEqual(ticket.getBytes(US_ASCII),parts[0].getBytes(US_ASCII))
                    || !mode.name().equals(parts[1]))return "expired";
            if(!mode.permits(parts[6],enabled))return "invalid";
            selection=parts[6];
            String old=parts[2], next=parts[3], binding=parts[4], proof=parts[5];
            if(!binding.isEmpty() || !proof.isEmpty()){
                if(!mode.supportsBinding() || !lan.fixed)return "invalid";
                if(!binding.isEmpty() && (!binding.matches("[0-9a-f]{64}") || !proof.isEmpty()))return "invalid";
                if(!proof.isEmpty() && !proof.matches("[0-9a-f]{64}"))return "invalid";
            }
            boolean needOld=mode!=Mode.CREATE && proof.isEmpty();
            boolean needNew=mode==Mode.CREATE || mode==Mode.CHANGE;
            if(!(needOld?old.matches("[0-9]{6}"):old.isEmpty()) ||
               !(needNew?next.matches("[0-9]{6}"):next.isEmpty()))return "invalid";
            if(!active())return "expired";
            String result=handler.check(this,old,next,binding,proof);
            synchronized(this){
                if(!active())return "expired";
                if("ok".equals(result))consumed=true;
            }
            return result;
        }catch(Exception e){return "invalid";}
        finally{busy.set(false);}
    }
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;
        LanServer.detach(this);
    }
}
