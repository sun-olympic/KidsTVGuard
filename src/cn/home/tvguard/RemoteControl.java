package cn.home.tvguard;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.US_ASCII;

/** One-use challenges and authenticated, encrypted commands for already paired browsers. */
final class RemoteControl {
    interface Host {
        byte[] asset(String name)throws IOException;
        Set<String> keys();
        String apply(String key,String command)throws Exception;
    }
    final Host host;
    private final SecureRandom rng=new SecureRandom();
    private final Map<String,Long> tickets=new LinkedHashMap<>();
    RemoteControl(Host host){this.host=host;}
    synchronized String challenge(){
        if(tickets.size()>=64)tickets.remove(tickets.keySet().iterator().next());
        byte[] bytes=new byte[16];
        rng.nextBytes(bytes);
        String id=PhoneServer.hex(bytes);
        tickets.put(id,System.nanoTime()+20000000000L);
        return id;
    }
    private synchronized boolean consume(String id){
        Long until=tickets.remove(id);
        return until!=null && until-System.nanoTime()>0;
    }
    static byte[] crypt(int mode,String secret,byte[] iv,String context,byte[] bytes)throws GeneralSecurityException{
        byte[] raw=new byte[32];
        for(int i=0;i<raw.length;i++)raw[i]=(byte)Integer.parseInt(secret.substring(i*2,i*2+2),16);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,new SecretKeySpec(raw,"AES"),new GCMParameterSpec(128,iv));
        cipher.updateAAD(context.getBytes(US_ASCII));
        return cipher.doFinal(bytes);
    }
    byte[] handle(byte[] packet){
        if(packet.length<64 || packet.length>200)return null;
        String id=new String(packet,0,32,US_ASCII);
        if(!consume(id))return null;
        byte[] iv=Arrays.copyOfRange(packet,32,44);
        byte[] body=Arrays.copyOfRange(packet,44,packet.length);
        for(String key:host.keys()){
            byte[] plain;
            try{
                plain=crypt(Cipher.DECRYPT_MODE,key,iv,"TVLock/request/"+id,body);
            }catch(GeneralSecurityException mismatch){continue;}
            try{
                String result=host.apply(key,new String(plain,US_ASCII));
                if(result==null)return null;
                byte[] nonce=new byte[12];
                rng.nextBytes(nonce);
                byte[] data=crypt(Cipher.ENCRYPT_MODE,key,nonce,"TVLock/response/"+id+"/"+PhoneServer.hex(iv),
                        result.getBytes(US_ASCII));
                byte[] response=Arrays.copyOf(nonce,nonce.length+data.length);
                System.arraycopy(data,0,response,nonce.length,data.length);
                return response;
            }catch(Exception unavailable){return null;}
        }
        return null;
    }
}
