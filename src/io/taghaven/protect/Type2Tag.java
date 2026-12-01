package io.taghaven.protect;

import android.nfc.FormatException;
import android.nfc.NdefMessage;
import android.nfc.Tag;
import android.nfc.tech.NfcA;
import java.io.IOException;
import java.util.Arrays;

final class Type2Tag implements AutoCloseable {
    private final NfcA tag;
    private final int capacity;
    Type2Tag(Tag t,boolean write)throws IOException {
        tag=NfcA.get(t);
        if(tag==null)throw incompatible(t);
        try {
            tag.connect();
            // Check the manufacturer, NTAG version, and layout before accessing user memory.
            byte[] uid=t.getId();
            if(uid==null||uid.length!=7||uid[0]!=4||tag.getSak()!=0)throw incompatible(t);
            int limit=Type2Layout.limit(tag.transceive(new byte[]{0x60}));
            if(limit==0)throw incompatible(t);
            byte[] header=tag.transceive(new byte[]{0x30,0});
            capacity=Type2Layout.capacity(header,limit,write);
            if(write&&(header[10]!=0||header[11]!=0))throw new IOException("This sticker has locked pages. Use an unlocked sticker.");
        }catch(IOException|RuntimeException e){try{tag.close();}catch(IOException ignored){}throw e;}
    }
    static IOException incompatible(Tag t){
        String tech=Arrays.toString(t.getTechList()).replace("android.nfc.tech.","");
        return new IOException("No compatible NFC data interface found. Detected: "+tech+". For a detected NFC-A sticker, try Use tag ID during registration.");
    }
    private byte[] readAll()throws IOException {
        byte[] result=new byte[capacity];
        for(int off=0;off<capacity;){
            int size=Math.min(64,capacity-off),first=4+off/4,last=first+size/4-1;
            byte[] block=tag.transceive(new byte[]{0x3a,(byte)first,(byte)last});
            if(block.length!=size)throw new IOException("Could not read the sticker’s NFC data. Hold one sticker still against the phone.");
            System.arraycopy(block,0,result,off,size);off+=size;
        }
        return result;
    }
    NdefMessage read()throws IOException,FormatException {
        byte[] data=Type2Layout.message(readAll());return data==null?null:new NdefMessage(data);
    }
    void writeBlank(NdefMessage ndef)throws IOException,FormatException {
        if(read()!=null)throw new IOException("This sticker already contains NFC data. Use a blank sticker or your current tag.");
        byte[] data=Type2Layout.frame(ndef.toByteArray(),capacity);
        // Confirm the first page accepts writes before touching data pages. An interrupted
        // transfer must not publish a positive NDEF length before the payload is complete.
        byte[] empty=new byte[]{3,0,(byte)0xfe,0};
        page(4,empty,0);
        for(int i=4;i<data.length;i+=4)page(4+i/4,data,i);
        page(4,data,0);
    }
    private void page(int page,byte[] b,int i)throws IOException {
        byte[] a=tag.transceive(new byte[]{(byte)0xa2,(byte)page,b[i],b[i+1],b[i+2],b[i+3]});
        if(a.length!=1||a[0]!=0x0a)throw new IOException("The sticker refused a write. It may be locked or have moved out of range.");
    }
    @Override public void close()throws IOException{tag.close();}
}
