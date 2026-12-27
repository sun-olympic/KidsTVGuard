package cn.home.tvguard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Pin {
    private static final String PHONES="trusted_browsers";
    private final SharedPreferences data;
    Pin(Context c) { data = c.getSharedPreferences("family", Context.MODE_PRIVATE); }
    boolean exists() { return data.contains("verifier"); }
    String group(){
        synchronized(Pin.class){
            String group=data.getString("group",null);
            if(group==null){
                group=java.util.UUID.randomUUID().toString();
                data.edit().putString("group",group).apply();
            }
            return group;
        }
    }
    Set<String> phones(){return data.getStringSet(PHONES,Collections.<String>emptySet());}
    boolean revoke(PhoneServer source)throws Exception{
        return source.commitIfLive(()->data.edit().remove(PHONES).remove("group").commit());
    }
    String bind(PhoneServer source,String key)throws Exception{
        Set<String> keys=new HashSet<>(phones());
        keys.add(key);
        if(keys.size()>Bindings.LIMIT)return "full";
        return source.commitIfLive(()->data.edit().putStringSet(PHONES,keys).commit())?"ok":"invalid";
    }
    int waitSeconds() {
        long left = data.getLong("retry", 0) - System.currentTimeMillis();
        return (int)Math.min(60, Math.max(0, (left+999)/1000));
    }
    private static byte[] derive(String digits, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(digits.toCharArray(), salt, 50000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } finally { spec.clearPassword(); }
    }
    boolean save(String digits, PhoneServer source) throws Exception {
        if (!digits.matches("[0-9]{6}")) return false;
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        SharedPreferences.Editor edit=data.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("verifier", Base64.encodeToString(derive(digits,salt), Base64.NO_WRAP))
            .remove("retry").remove("fails").remove(PHONES).remove("group");
        return source.commitIfLive(edit::commit);
    }
    boolean check(String digits) throws GeneralSecurityException {
        if (!exists() || waitSeconds() > 0) return false;
        byte[] salt = Base64.decode(data.getString("salt",""),Base64.DEFAULT);
        byte[] expected = Base64.decode(data.getString("verifier",""),Base64.DEFAULT);
        boolean ok = MessageDigest.isEqual(expected, derive(digits,salt));
        int failures = ok ? 0 : data.getInt("fails",0)+1;
        data.edit().putInt("fails",failures).putLong("retry",
            failures>=5 ? System.currentTimeMillis()+60000 : 0).commit();
        return ok;
    }
}
