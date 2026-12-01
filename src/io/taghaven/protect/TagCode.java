package io.taghaven.protect;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class TagCode {
    static final int LEGACY_ON=1, TOGGLE=3;
    static final int START=1, STOP=2, LOCKED=3, WAIT=4;

    static byte[] seal(SecretKey key,byte[] uid,int role,byte[] token)throws GeneralSecurityException{
        if(token.length!=16)throw new GeneralSecurityException("Invalid key size");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);c.updateAAD(uid);
        byte[] clear=new byte[17];clear[0]=(byte)role;System.arraycopy(token,0,clear,1,16);
        byte[] ct=c.doFinal(clear),iv=c.getIV();if(iv.length!=12)throw new GeneralSecurityException("Unexpected IV size");
        byte[] p=new byte[46];p[0]=1;System.arraycopy(iv,0,p,1,12);System.arraycopy(ct,0,p,13,ct.length);return p;
    }
    static boolean matches(SecretKey key,byte[] uid,int role,byte[] p,byte[] expected)throws GeneralSecurityException{
        if(p==null||p.length!=46||p[0]!=1||expected.length!=32)return false;
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOfRange(p,1,13)));c.updateAAD(uid);
        try{
            byte[] clear=c.doFinal(p,13,p.length-13);
            return clear.length==17&&clear[0]==role&&MessageDigest.isEqual(hash(Arrays.copyOfRange(clear,1,17)),expected);
        }catch(javax.crypto.BadPaddingException e){return false;}
    }
    static byte[] hash(byte[] token)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-256").digest(token);}
    static int action(boolean running,boolean busy,boolean verified,long left){
        if(busy)return WAIT;
        if(!running)return START;
        if(!verified)return WAIT;
        return left>0?LOCKED:STOP;
    }
}
