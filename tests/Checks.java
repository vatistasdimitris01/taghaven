package io.taghaven.protect;
import java.util.*;
public class Checks {
 static void yes(boolean a,String why){if(!a)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
    byte[] q=DnsWire.query("test.example",0x2e20);DnsWire.Q z=DnsWire.question(q);
    yes(z!=null&&z.host.equals("test.example")&&z.type==1&&z.cls==1,"parse query");
    yes(DnsWire.in(Collections.singleton("example"),z.host),"suffix filtering");
    yes(!DnsWire.in(Collections.singleton("example"),"notexample"),"label boundaries");
    byte[] a=DnsWire.reply(q,z,3,false);
    yes(DnsWire.matches(q,z,a)&&(a[3]&15)==3,"valid NXDOMAIN reply");
    a[1]++;yes(!DnsWire.matches(q,z,a),"mismatched transaction rejected");a[1]--;
    yes(DnsWire.question(Arrays.copyOf(q,q.length-1))==null,"truncated request rejected");
    byte[] from={(byte)192,0,2,1},to={(byte)192,0,2,2};
    DnsWire.Packet p=new DnsWire.Packet(from,to,49380,q);byte[] packet=DnsWire.encode(p,a);
    yes(DnsWire.u16(packet,20)==53&&DnsWire.u16(packet,22)==49380,"reversed UDP ports");
    yes(DnsWire.finish(DnsWire.sum(0,packet,0,20))==0,"IPv4 header checksum");
    int ul=packet.length-20;
    yes(DnsWire.finish(DnsWire.sum(DnsWire.sum(17+ul,packet,12,8),packet,20,ul))==0,"UDP checksum");
    byte[] inbound=DnsWire.encode(new DnsWire.Packet(to,from,53,q),q);
    DnsWire.w(inbound,20,49380);
    DnsWire.Packet d=DnsWire.decode(inbound,inbound.length,to);
    yes(d!=null&&d.srcPort==49380&&Arrays.equals(d.dns,q),"incoming VPN packet");
    inbound[6]=0x20;yes(DnsWire.decode(inbound,inbound.length,to)==null,"fragment rejected");
    yes(Commitment.remaining(3600000,3700000,5,5,100000)==3600000,"initial commitment");
    yes(Commitment.remaining(3600000,3700000,5,5,3700001)==0,"expired commitment");
    yes(Commitment.remaining(3600000,3700000,5,6,100)==3600000,"reboot does not expire commitment");
    yes(Commitment.cell(59*60000)==1&&Commitment.cell(60*60000)==2&&Commitment.cell(300*60000)==4,"calendar buckets");
    byte[] uid={4,1,2,3,4,5,6},other={4,2,2,3,4,5,6},token=new byte[16];
    new java.security.SecureRandom().nextBytes(token);
    javax.crypto.KeyGenerator g=javax.crypto.KeyGenerator.getInstance("AES");g.init(256);
    javax.crypto.SecretKey key=g.generateKey();byte[] hash=TagCode.hash(token),code=TagCode.seal(key,uid,TagCode.TOGGLE,token);
    yes(code.length==46&&TagCode.matches(key,uid,TagCode.TOGGLE,code,hash),"real crypto round trip");
    yes(!TagCode.matches(key,other,TagCode.TOGGLE,code,hash),"tag UID binding");
    yes(!TagCode.matches(g.generateKey(),uid,TagCode.TOGGLE,code,hash),"device key binding");
    yes(!TagCode.matches(key,uid,TagCode.LEGACY_ON,code,hash),"legacy role separation");
    yes(!TagCode.matches(key,uid,TagCode.TOGGLE,code,new byte[32]),"registration hash binding");
    code[20]^=1;yes(!TagCode.matches(key,uid,TagCode.TOGGLE,code,hash),"tampered code rejected");
    byte[] legacy=TagCode.seal(key,uid,TagCode.LEGACY_ON,token);
    yes(TagCode.matches(key,uid,TagCode.LEGACY_ON,legacy,hash),"existing ON tag upgrade");
    yes(TagCode.action(false,false,false,5000)==TagCode.START,"tag starts or restores even while strict");
    yes(TagCode.action(true,false,true,5000)==TagCode.LOCKED,"strict blocks stop");
    yes(TagCode.action(true,false,true,0)==TagCode.STOP,"same tag stops after expiry");
    yes(TagCode.action(true,true,true,0)==TagCode.WAIT&&TagCode.action(true,false,false,0)==TagCode.WAIT,"no toggle during transition or without proof");
    System.out.println("DNS, commitment, NFC-code authentication and one-tag action checks passed.");
 }
}
