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

final class TagKeys {
    static final String MIME_TYPE="application/vnd.io.taghaven.key";
    static final byte[] MIME=MIME_TYPE.getBytes(StandardCharsets.US_ASCII);
    static final String ALIAS="taghaven_nfc_v1"; // Retain the original Keystore key for upgrades.
    static final SecureRandom RNG=new SecureRandom();
    final Store store;
    TagKeys(Store s){store=s;}
    static String enc(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP);}
    static byte[] dec(String s){return Base64.decode(s,Base64.NO_WRAP);}
    int role(){return store.p.contains("hash3")?TagCode.TOGGLE:TagCode.LEGACY_ON;}
    static final String UID_PAIR="nfc_a_compatibility_fingerprint";
    boolean compatibility(){return store.p.contains(UID_PAIR);}
    boolean has(){return compatibility()||store.p.contains("hash"+role());}
    static byte[] compatibilityId(Tag tag)throws IOException{
        byte[] id=tag.getId();
        if(NfcA.get(tag)==null||!TagIdentifier.eligible(id))
            throw new IOException("This scan didn’t provide a usable NFC-A identifier. Try the encrypted-code scan or a different tag.");
        return id.clone();
    }
    void saveCompatibility(byte[] id)throws IOException{
        if(!store.p.edit().putString(UID_PAIR,enc(TagIdentifier.fingerprint(id))).remove("hash3").remove("uid3").remove("hash1").remove("uid1").remove("model1").remove("hash2").remove("uid2").remove("model2").commit())
            throw new IOException("Pairing couldn’t be saved. Try again.");
    }
    void checkCompatibility(Tag tag)throws IOException{
        if(!TagIdentifier.matches(compatibilityId(tag),dec(store.p.getString(UID_PAIR,""))))
            throw new IOException("This isn’t the tag registered on this phone.");
    }
    boolean matchesRegisteredId(Tag tag){
        try{
            if(compatibility()){checkCompatibility(tag);return true;}
            byte[] id=uid(tag);
            return id!=null&&enc(id).equals(store.p.getString("uid"+role(),""));
        }catch(IOException|RuntimeException e){return false;}
    }
    void checkLiveCompatibility(Tag tag)throws IOException{
        checkCompatibility(tag);
        // Intent extras select a candidate, not proof a tag is on the reader.
        try(NfcA tech=NfcA.get(tag)){
            tech.connect();
            if(!tech.isConnected())throw new IOException("The tag is no longer in range.");
        }
    }
    String label(){return compatibility()?"Registered · tag ID only":has()?(role()==TagCode.LEGACY_ON?"Registered · original ON tag":"Registered · ON & OFF"):"Not registered";}
    static byte[] uid(Tag tag){byte[] id=tag.getId();return NfcA.get(tag)!=null&&id!=null&&id.length==7?id:null;}
    static synchronized SecretKey key(boolean create)throws Exception{
        KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);
        if(k.containsAlias(ALIAS))return (SecretKey)k.getKey(ALIAS,null);
        if(!create)throw new KeyStoreException("No device key");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());return g.generateKey();
    }
    static boolean ours(NdefRecord r){return r.getTnf()==NdefRecord.TNF_MIME_MEDIA&&Arrays.equals(r.getType(),MIME);}
    static byte[] payload(NdefMessage m){
        if(m==null)return null;
        NdefRecord[] records=m.getRecords();
        return records.length==1&&ours(records[0])?records[0].getPayload():null;
    }
    static Ndef ndef(Tag tag)throws IOException{
        Ndef n=Ndef.get(tag);
        if(n!=null&&!Ndef.NFC_FORUM_TYPE_2.equals(n.getType()))throw new IOException("Incompatible tag type: "+n.getType()+". Use an NTAG213, NTAG215 or NTAG216.");
        return n;
    }
    static byte[] live(Ndef n)throws Exception{
        try(Ndef x=n){x.connect();return payload(x.getNdefMessage());}
    }
    static boolean carry(NdefMessage old){
        if(old==null)return true;
        for(NdefRecord r:old.getRecords())if(!ours(r)&&r.getTnf()!=NdefRecord.TNF_EMPTY)return false;
        return true;
    }
    static final class Pairing {
        final byte[] uid,payload,hash;
        final boolean rescan;
        Pairing(byte[] id,byte[] data,byte[] check,boolean again){uid=id.clone();payload=data;hash=check;rescan=again;}
    }
    Pairing write(Tag t)throws Exception{
        byte[] id=uid(t);
        if(id==null)throw new IOException("Incompatible tag. Use a writable NTAG213, NTAG215 or NTAG216.");
        byte[] random=new byte[16];RNG.nextBytes(random);
        byte[] data=TagCode.seal(key(true),id,TagCode.TOGGLE,random);
        byte[] hash=TagCode.hash(random);
        NdefMessage m=new NdefMessage(new NdefRecord[]{new NdefRecord(NdefRecord.TNF_MIME_MEDIA,MIME,new byte[0],data)});
        Ndef n=ndef(t);
        if(n!=null){try(Ndef x=n){
            x.connect();
            if(!carry(x.getNdefMessage()))throw new IOException("This tag has other NFC data. Use a blank tag.");
            if(!x.isWritable())throw new IOException("This tag is read-only. Use a writable tag.");
            if(x.getMaxSize()<m.getByteArrayLength())throw new IOException("This tag is too small for the Taghaven code.");
            x.writeNdefMessage(m);
            if(!Arrays.equals(data,payload(x.getNdefMessage())))throw new IOException("Could not verify the tag write. Hold the tag steady and try again.");
        }return new Pairing(id,data,hash,false);}
        NdefFormatable f=NdefFormatable.get(t);
        if(f==null){
            try(Type2Tag raw=new Type2Tag(t,true)){
                raw.writeBlank(m);
                if(!Arrays.equals(data,payload(raw.read())))throw new IOException("Could not verify the tag write. Hold the tag steady and try again.");
            }
            return new Pairing(id,data,hash,false);
        }
        try(NdefFormatable x=f){x.connect();x.format(m);}
        catch(FormatException e){throw new IOException("Android couldn’t format this tag. It may be locked or incompatible. Try a writable, NDEF-formatted tag.",e);}
        // The Tag obtained during formatting has no Ndef technology; verify on a fresh discovery.
        return new Pairing(id,data,hash,true);
    }
    void verify(Tag t,Pairing p)throws Exception{
        if(!Arrays.equals(uid(t),p.uid))throw new IOException("Scan the same tag again to finish registration.");
        Ndef n=ndef(t);
        byte[] found;
        if(n!=null)found=live(n);
        else try(Type2Tag raw=new Type2Tag(t,false)){found=payload(raw.read());}
        if(!Arrays.equals(found,p.payload))throw new IOException("Could not verify the new code. Cancel and register the tag again.");
    }
    void save(Pairing pair)throws IOException{
        if(!store.p.edit().remove(UID_PAIR).putString("hash3",enc(pair.hash)).putString("uid3",enc(pair.uid)).remove("hash1").remove("uid1").remove("model1").remove("hash2").remove("uid2").remove("model2").commit())throw new IOException("Pairing couldn’t be saved. Try again.");
    }
    void check(Tag t)throws Exception{
        byte[] id=uid(t);int role=role();
        if(id==null)throw new IOException("Incompatible tag. Use an NTAG213, NTAG215 or NTAG216.");
        Ndef n=ndef(t);
        if(n==null){
            if(NdefFormatable.get(t)!=null)throw new IOException("This tag isn’t formatted yet. Register it in Settings → Protection tag.");
            try(Type2Tag raw=new Type2Tag(t,false)){
                byte[] data=payload(raw.read());
                if(data==null)throw new IOException("No Taghaven code found. Register a blank, writable sticker first.");
                authenticate(id,role,data);
            }
            return;
        }
        byte[] data;try(Ndef x=n){
            x.connect();NdefMessage m=x.getNdefMessage();data=payload(m);
            if(data==null){
                if(!x.isWritable())throw new IOException("This tag has no Taghaven code and is read-only. Use a writable tag.");
                if(m==null||carry(m))throw new IOException("This tag has no Taghaven code. Register it in Settings → Protection tag.");
                throw new IOException("This tag has other NFC data. Use your registered protection tag.");
            }
        }
        authenticate(id,role,data);
    }
    void authenticate(byte[] id,int role,byte[] data)throws Exception{
        if(!enc(id).equals(store.p.getString("uid"+role,""))||
            !TagCode.matches(key(false),id,role,data,dec(store.p.getString("hash"+role,""))))
            throw new IOException("This Taghaven code isn’t registered on this phone.");
    }
}
