package io.taghaven.protect;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

final class DnsWire {
    static int u(byte[] b,int p){return b[p]&255;}
    static int u16(byte[] b,int p){return (u(b,p)<<8)|u(b,p+1);}
    static void w(byte[] b,int p,int v){b[p]=(byte)(v>>>8); b[p+1]=(byte)v;}
    static final class Q {
        final String host; final int end,type,cls;
        Q(String h,int e,int t,int c){host=h;end=e;type=t;cls=c;}
    }
    static Q question(byte[] b){
        if(b.length<17 || u16(b,4)!=1 || (u(b,2)&0x78)!=0) return null;
        StringBuilder host=new StringBuilder(); int p=12;
        while(p<b.length){
            int len=u(b,p++); if(len==0){return p+4>b.length||host.length()==0?null:new Q(host.toString(),p+4,u16(b,p),u16(b,p+2));}
            if(len>63||p+len>=b.length||host.length()+len>253)return null;
            if(host.length()>0) host.append('.');
            for(int i=0;i<len;i++){
                int ch=u(b,p++); if(ch<33||ch>126||ch=='.')return null;
                host.append((char)(ch>=65&&ch<=90?ch+32:ch));
            }
        } return null;
    }
    static boolean in(Set<String> rules,String host){
        for(;;){if(rules.contains(host))return true; int i=host.indexOf('.');if(i<0)return false;host=host.substring(i+1);}
    }
    static byte[] reply(byte[] req,Q q,int rcode,boolean trunc){
        byte[] b=Arrays.copyOf(req,q.end); b[2]=(byte)(0x80|(trunc?0x02:0)|(req[2]&1));b[3]=(byte)(0x80|rcode);
        Arrays.fill(b,6,12,(byte)0);return b;
    }
    static int sum(int s,byte[] b,int pos,int n){
        for(int i=0;i+1<n;i+=2)s+=u16(b,pos+i); if((n&1)!=0)s+=u(b,pos+n-1)<<8;return s;
    }
    static int finish(int s){while((s>>>16)!=0)s=(s&65535)+(s>>>16);return ~s&65535;}
    static final class Packet {
        final byte[] src,dst,dns; final int srcPort;
        Packet(byte[] s,byte[] d,int p,byte[] q){src=s;dst=d;srcPort=p;dns=q;}
    }
    static Packet decode(byte[] b,int n,byte[] dest){
        if(n<28||(u(b,0)>>>4)!=4||u(b,9)!=17||(u16(b,6)&0x3fff)!=0)return null;
        int h=(u(b,0)&15)*4,total=u16(b,2);if(h<20||total>n||h+8>total||u16(b,h+2)!=53)return null;
        for(int i=0;i<4;i++)if(b[16+i]!=dest[i])return null;
        int length=u16(b,h+4);if(length<25||h+length>total)return null;
        return new Packet(Arrays.copyOfRange(b,12,16),Arrays.copyOfRange(b,16,20),u16(b,h),Arrays.copyOfRange(b,h+8,h+length));
    }
    static byte[] encode(Packet req,byte[] dns){
        byte[] b=new byte[28+dns.length]; b[0]=0x45;w(b,2,b.length);b[6]=0x40;b[8]=64;b[9]=17;
        System.arraycopy(req.dst,0,b,12,4);System.arraycopy(req.src,0,b,16,4);w(b,10,finish(sum(0,b,0,20)));
        int len=8+dns.length;w(b,20,53);w(b,22,req.srcPort);w(b,24,len);System.arraycopy(dns,0,b,28,dns.length);
        int check=finish(sum(sum(17+len,b,12,8),b,20,len));w(b,26,check==0?65535:check);return b;
    }
    static byte[] query(String name,int id){
        byte[] b=new byte[17+name.length()+1];w(b,0,id);b[2]=1;b[5]=1;int p=12;
        for(String part:name.split("\\.")){byte[] a=part.getBytes(StandardCharsets.US_ASCII);b[p++]=(byte)a.length;System.arraycopy(a,0,b,p,a.length);p+=a.length;}
        b[p++]=0;w(b,p,1);w(b,p+2,1);return Arrays.copyOf(b,p+4);
    }
    static boolean matches(byte[] req,Q q,byte[] out){
        if(out.length<17||u16(req,0)!=u16(out,0)||(out[2]&128)==0)return false;
        Q z=question(out);return z!=null&&q.type==z.type&&q.cls==z.cls&&q.host.equals(z.host);
    }
}
