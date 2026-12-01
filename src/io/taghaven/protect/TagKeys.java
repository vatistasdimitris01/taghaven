package io.taghaven.protect;
import android.nfc.*;
import android.nfc.tech.*;
import android.security.keystore.*;
import android.util.Base64;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class TagKeys {
    static final int ON=1,OFF=2;
    static final byte[] MIME="application/vnd.io.taghaven.key".getBytes(StandardCharsets.US_ASCII);
    static final String ALIAS="taghaven_nfc_v1";
    static final SecureRandom RNG=new SecureRandom();
    final Store store;
    TagKeys(Store s){store=s;}
    static String enc(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP);}
    static byte[] dec(String s){return Base64.decode(s,Base64.NO_WRAP);}
    static String role(int r){return r==ON?"ON":"OFF";}
    boolean has(int r){return store.p.contains("hash"+r);}
    String label(int r){return store.p.getString("model"+r,"Not registered");}
    static String model(Tag tag)throws IOException{
        NfcA tech=NfcA.get(tag);byte[] uid=tag.getId();
        if(tech==null||uid==null||uid.length!=7)throw new IOException("Use an NTAG213, NTAG215 or NTAG216.");
        byte[] v;try(NfcA t=tech){t.connect();v=t.transceive(new byte[]{0x60});}
        if(v==null||v.length!=8||v[1]!=4||v[2]!=4||v[3]!=2||v[7]!=3)throw new IOException("Use an NTAG213, NTAG215 or NTAG216.");
        switch(v[6]){case 0x0f:return "NTAG213";case 0x11:return "NTAG215";case 0x13:return "NTAG216";default:throw new IOException("Unsupported tag model.");}
    }
    static synchronized SecretKey key(boolean create)throws Exception{
        KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);
        if(k.containsAlias(ALIAS))return (SecretKey)k.getKey(ALIAS,null);
        if(!create)throw new KeyStoreException("No device key");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());return g.generateKey();
    }
    byte[] envelope(byte[] uid,int r,byte[] token)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));c.updateAAD(uid);
        byte[] clear=new byte[17];clear[0]=(byte)r;System.arraycopy(token,0,clear,1,16);
        byte[] ct=c.doFinal(clear),iv=c.getIV();if(iv.length!=12)throw new GeneralSecurityException("Unexpected IV size");
        byte[] p=new byte[1+iv.length+ct.length];p[0]=1;System.arraycopy(iv,0,p,1,12);System.arraycopy(ct,0,p,13,ct.length);return p;
    }
    static byte[] payload(NdefMessage m){
        if(m!=null)for(NdefRecord r:m.getRecords())if(r.getTnf()==NdefRecord.TNF_MIME_MEDIA&&Arrays.equals(r.getType(),MIME))return r.getPayload();
        return null;
    }
    void write(Tag t,int r)throws Exception{
        byte[] uid=t.getId();String model=model(t); String id=enc(uid);
        if(id.equals(store.p.getString("uid"+(r==ON?OFF:ON),"")))throw new IOException("ON and OFF need two different tags.");
        byte[] random=new byte[16];RNG.nextBytes(random);
        NdefMessage m=new NdefMessage(new NdefRecord[]{new NdefRecord(NdefRecord.TNF_MIME_MEDIA,MIME,new byte[0],envelope(uid,r,random))});
        Ndef n=Ndef.get(t);
        if(n!=null){try(Ndef x=n){x.connect();NdefMessage existing=x.getNdefMessage();if(existing!=null&&payload(existing)==null){
                for(NdefRecord rec:existing.getRecords())if(rec.getTnf()!=NdefRecord.TNF_EMPTY)throw new IOException("Tag has other content. Use a blank tag.");}
            if(!x.isWritable()||x.getMaxSize()<m.getByteArrayLength())throw new IOException("This tag is read-only or too small.");x.writeNdefMessage(m);
            if(!Arrays.equals(payload(m),payload(x.getNdefMessage())))throw new IOException("Could not verify tag write. Try again.");}}
        else { NdefFormatable f=NdefFormatable.get(t);if(f==null)throw new IOException("Android could not write this tag. Try an NDEF-formatted tag.");
            try(NdefFormatable x=f){x.connect();x.format(m);} }
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(random);
        if(!store.p.edit().putString("hash"+r,enc(hash)).putString("uid"+r,id).putString("model"+r,model).commit())throw new IOException("Pairing couldn’t be saved. Try again.");
    }
    int read(Tag t)throws Exception{
        byte[] uid=t.getId();if(uid==null)return 0;String actual=enc(uid);
        boolean on=actual.equals(store.p.getString("uid"+ON,"")),off=actual.equals(store.p.getString("uid"+OFF,""));if(!on&&!off)return 0;
        model(t);Ndef n=Ndef.get(t);if(n==null)return 0;
        byte[] p;try(Ndef x=n){x.connect();p=payload(x.getNdefMessage());}
        if(p==null||p.length!=46||p[0]!=1)return 0;
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Arrays.copyOfRange(p,1,13)));c.updateAAD(uid);
        byte[] clear;try{clear=c.doFinal(p,13,p.length-13);}catch(AEADBadTagException e){return 0;}
        if(clear.length!=17)return 0;int r=clear[0];if(!(r==ON&&on||r==OFF&&off))return 0;
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(Arrays.copyOfRange(clear,1,clear.length));
        return MessageDigest.isEqual(hash,dec(store.p.getString("hash"+r,"")))?r:0;
    }
}
