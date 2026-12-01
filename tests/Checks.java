package io.taghaven.protect;
import java.util.*;
public class Checks {
 static void yes(boolean a,String why){if(!a)throw new AssertionError(why);}
 interface IoCheck{void run()throws java.io.IOException;}
 static void refuses(IoCheck action,String why)throws Exception{try{action.run();}catch(java.io.IOException expected){return;}throw new AssertionError(why);}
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
    byte[] shortUid={1,2,3,4},randomId={8,2,3,4};
    yes(TagIdentifier.repeats(shortUid,shortUid.clone())&&TagIdentifier.repeats(uid,uid.clone()),"two identical eligible discoveries");
    yes(!TagIdentifier.repeats(uid,other)&&!TagIdentifier.eligible(randomId)&&!TagIdentifier.eligible(null)&&!TagIdentifier.eligible(new byte[0]),"reject differing, random and absent identifiers");
    yes(TagIdentifier.eligible(new byte[10])&&!TagIdentifier.eligible(new byte[5]),"valid NFC-A identifier lengths");
    byte[] fingerprint=TagIdentifier.fingerprint(shortUid);
    yes(TagIdentifier.matches(shortUid,fingerprint)&&!TagIdentifier.matches(uid,fingerprint)&&!TagIdentifier.matches(randomId,fingerprint),"registered NFC-A identifier only");
    byte[] hdr=new byte[16];hdr[12]=(byte)0xe1;hdr[13]=0x10;hdr[14]=0x12;
    byte[] ver={0,4,4,2,1,0,0x0f,3};
    yes(Type2Layout.limit(ver)==144&&Type2Layout.capacity(hdr,144,true)==144,"verified NTAG213 bounds");
    ver[6]=0x11;yes(Type2Layout.limit(ver)==496,"NTAG215 bounds");
    ver[6]=0x13;yes(Type2Layout.limit(ver)==872,"NTAG216 bounds");
    ver[1]=5;yes(Type2Layout.limit(ver)==0,"unknown manufacturer rejected");
    byte[] layout=new byte[144];
    yes(Type2Layout.message(layout)==null,"all-zero NDEF data is blank");
    layout[0]=3;layout[2]=(byte)0xfe;
    yes(Type2Layout.message(layout)==null,"empty NDEF TLV is blank");
    byte[] ndef=new byte[82];new Random(2).nextBytes(ndef);
    byte[] framed=Type2Layout.frame(ndef,144);
    yes(framed.length%4==0&&Arrays.equals(ndef,Type2Layout.message(Arrays.copyOf(framed,144))),"NDEF page padding and readback");
    byte[] otherLayout=layout.clone();otherLayout[20]=7;
    refuses(()->Type2Layout.message(otherLayout),"unrecognized trailing data must never be overwritten");
    hdr[15]=15;
    refuses(()->Type2Layout.capacity(hdr,144,true),"read-only capability container rejects writes");
    yes(Type2Layout.capacity(hdr,144,false)==144,"read-only sticker can still be read");
    hdr[15]=0;hdr[14]=(byte)0xff;
    refuses(()->Type2Layout.capacity(hdr,144,true),"invalid capacity cannot reach lock or config memory");
    refuses(()->Type2Layout.frame(ndef,80),"insufficient memory rejects before first write");
    System.out.println("DNS, commitment, NFC-code authentication and one-tag action and compatibility ID and Type 2 layout checks passed.");
 }
}
