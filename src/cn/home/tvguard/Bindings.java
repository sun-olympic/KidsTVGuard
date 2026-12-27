package cn.home.tvguard;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.US_ASCII;

/** Each opt-in browser gets an independent 256-bit random secret. Never use the PIN as a key. */
final class Bindings {
    static final int LIMIT=8;
    static boolean matches(Set<String> keys,String mode,String challenge,String selection,String proof)throws GeneralSecurityException{
        if(!proof.matches("[a-f0-9]{64}"))return false;
        byte[] supplied=proof.getBytes(US_ASCII);
        for(String key:keys){
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(US_ASCII),"HmacSHA256"));
            byte[] actual=mac.doFinal(("TVLock/v2/"+mode+"/"+challenge+"/"+selection).getBytes(US_ASCII));
            if(MessageDigest.isEqual(PhoneServer.hex(actual).getBytes(US_ASCII),supplied))return true;
        }
        return false;
    }
}
