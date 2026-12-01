package io.taghaven.protect;

import java.io.IOException;
import java.util.Arrays;

/** Conservative NFC Forum Type 2 layout: never write manufacturer, CC, lock or config pages. */
final class Type2Layout {
    private static final byte[] PREFIX={0,4,4,2,1,0};
    static int limit(byte[] version) {
        if(version.length!=8||version[7]!=3||!Arrays.equals(PREFIX,Arrays.copyOf(version,6)))return 0;
        switch(version[6]) {case 0x0f:return 144;case 0x11:return 496;case 0x13:return 872;default:return 0;}
    }
    static int capacity(byte[] header,int limit,boolean write)throws IOException {
        if(header.length!=16||(header[12]&255)!=0xe1||header[13]!=0x10)
            throw new IOException("The NTAG has no standard NDEF formatting. Format a blank sticker as NDEF, or use a preformatted sticker.");
        int access=header[15]&255;
        if((access&0xf0)!=0)throw new IOException("This sticker’s NFC data is restricted.");
        if(write&&(access&15)!=0)throw new IOException("This sticker is locked for writing. Use an unlocked sticker.");
        int capacity=(header[14]&255)*8;
        if(capacity<8||capacity>limit)throw new IOException("This sticker’s NFC storage layout is not supported.");
        return capacity;
    }
    // Only the simple, first-position short NDEF TLV is eligible for direct access.
    static byte[] message(byte[] memory)throws IOException {
        if(memory.length<4)throw new IOException("Incomplete NFC read.");
        int len=0, end=0;
        if(memory[0]==3){
            len=memory[1]&255;end=len+2;
            if(len==255||end>=memory.length)throw other();
        }
        if(memory[end]==(byte)0xfe)end++;
        else if(len!=0)throw other();
        for(int i=end;i<memory.length;i++)if(memory[i]!=0)throw other();
        return len==0?null:Arrays.copyOfRange(memory,2,len+2);
    }
    static byte[] frame(byte[] ndef,int capacity)throws IOException{
        if(ndef.length==0||ndef.length>=255)throw other();
        int padded=(ndef.length+6)&~3;
        if(padded>capacity)throw new IOException("This sticker is too small for the Taghaven code.");
        byte[] data=new byte[padded];data[0]=3;data[1]=(byte)ndef.length;
        System.arraycopy(ndef,0,data,2,ndef.length);data[ndef.length+2]=(byte)0xfe;
        return data;
    }
    private static IOException other(){return new IOException("This sticker has an existing or unsupported data layout. Use a blank sticker to avoid erasing it.");}
}
