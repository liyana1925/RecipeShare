package recipes;

import java.security.*;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Passwords {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final int ROUNDS=600_000;

    static byte[] random(int length) {
        byte[] bytes=new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static byte[] derive(String text,byte[] salt,int rounds) throws GeneralSecurityException {
        var spec=new PBEKeySpec(text.toCharArray(),salt,rounds,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    static String hash(String text) throws GeneralSecurityException {
        byte[] salt=random(16);
        var b=Base64.getEncoder();
        return "pbkdf2-sha256$"+ROUNDS+"$"+b.encodeToString(salt)+"$"+b.encodeToString(derive(text,salt,ROUNDS));
    }
    static boolean matches(String text,String encoded) throws GeneralSecurityException {
        var fields=encoded.split("\\$");
        if(fields.length!=4 || !fields[0].equals("pbkdf2-sha256")) return false;
        var b=Base64.getDecoder();
        return MessageDigest.isEqual(b.decode(fields[3]),derive(text,b.decode(fields[2]),Integer.parseInt(fields[1])));
    }
}
