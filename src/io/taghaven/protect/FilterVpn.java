package io.taghaven.protect;
import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.system.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

public final class FilterVpn extends VpnService {
    static final String UP="io.taghaven.start",DOWN="io.taghaven.stop";
    static final String OFF="INACTIVE",STARTING="STARTING",ON="ACTIVE",STOPPING="STOPPING",ISSUE="CHECK CONNECTION";
    static final String DNS="192.0.2.2",TEST="blocked-check.taghaven.invalid";
    static final byte[] DNS_BYTES={(byte)192,0,2,2};
    static volatile String state=OFF,detail="Scan the ON tag to start DNS filtering.";
    static volatile boolean running=false;
    static volatile long lastProof=0;
    static final String CHANNEL="protection";
    static final int NOTICE=13;
    volatile ParcelFileDescriptor tun;
    volatile boolean stopping;
    volatile Set<String> rules;
    String testDomain;
    Store store;
    ConnectivityManager cm;
    Thread router,health;
    long lastTick,lastWall;
    int level;
    final Object wire=new Object();
    ThreadPoolExecutor lookups;
    final Set<HttpsURLConnection> open=Collections.newSetFromMap(new ConcurrentHashMap<>());
    static boolean currentOn(){return ON.equals(state)&&running&&SystemClock.elapsedRealtime()-lastProof<100000;}
    static boolean busy(){return STARTING.equals(state)||STOPPING.equals(state);}
    @Override public void onCreate(){super.onCreate(); store=new Store(this);cm=getSystemService(ConnectivityManager.class);}
    void publish(String status,String note){state=status;detail=note;
        if(running)try{getSystemService(NotificationManager.class).notify(NOTICE,notification(note));}catch(Exception ignored){}
    }
    Notification notification(String text){
        NotificationManager m=getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL,"DNS protection",NotificationManager.IMPORTANCE_LOW));
        PendingIntent launch=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setContentTitle("Taghaven · "+state).setContentText(text).setSmallIcon(R.drawable.shield).setContentIntent(launch).setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&DOWN.equals(i.getAction())){
            if(store.left()>0){detail="Strict Mode blocked the stop request.";if(!running)stopSelf();return START_NOT_STICKY;}
            if(running)shutdown(true,"DNS filtering stopped.");else stopSelf();return START_NOT_STICKY;
        }
        if(i==null||!UP.equals(i.getAction())){if(!running)stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        state=STARTING;detail="Checking Android VPN and DNS…";
        try{startForeground(NOTICE,notification(detail));}catch(Exception e){publish(OFF,"Android couldn’t start the VPN service.");stopSelf();return START_NOT_STICKY;}
        running=true;stopping=false;level=store.level();
        lookups=new ThreadPoolExecutor(2,4,15,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24),new ThreadPoolExecutor.AbortPolicy());
        router=new Thread(this::startRoute,"taghaven-tun");router.start();return START_NOT_STICKY;
    }
    void startRoute(){
        try{
            rules=store.rules();
            testDomain=rules.contains("pornhub.com")?"pornhub.com":rules.iterator().next();
            if(stopping)return;
            ParcelFileDescriptor fd=new Builder().setSession("Taghaven DNS").setMtu(1500).addAddress("192.0.2.1",32).addRoute(DNS,32).addDnsServer(DNS).allowFamily(OsConstants.AF_INET6).setBlocking(false).establish();
            if(fd==null)throw new IOException("Android VPN permission was not granted");
            synchronized(wire){if(stopping){fd.close();return;}tun=fd;}
            health=new Thread(this::watch,"taghaven-probe");health.start();
            byte[] buf=new byte[2048];StructPollfd p=new StructPollfd();p.fd=fd.getFileDescriptor();p.events=(short)OsConstants.POLLIN;
            while(!stopping){
                if(Os.poll(new StructPollfd[]{p},900)<=0)continue;
                if((p.revents&(OsConstants.POLLHUP|OsConstants.POLLERR|OsConstants.POLLNVAL))!=0)throw new IOException("VPN packet pipe closed");
                if((p.revents&OsConstants.POLLIN)==0)continue;
                int n;try{n=Os.read(p.fd,buf,0,buf.length);}catch(ErrnoException ex){if(ex.errno==OsConstants.EAGAIN||ex.errno==OsConstants.EINTR)continue;throw ex;}
                if(n<=0)continue;
                DnsWire.Packet pkt=DnsWire.decode(buf,n,DNS_BYTES);if(pkt==null)continue;
                DnsWire.Q q=DnsWire.question(pkt.dns);if(q==null||(pkt.dns[2]&128)!=0)continue;
                if(q.cls!=1){write(pkt,DnsWire.reply(pkt.dns,q,5,false));continue;}
                if(TEST.equals(q.host)||DnsWire.in(rules,q.host)){write(pkt,DnsWire.reply(pkt.dns,q,3,false));continue;}
                try{lookups.execute(()->forward(pkt,q));}
                catch(RejectedExecutionException ex){write(pkt,DnsWire.reply(pkt.dns,q,2,false));}
            }
        }catch(Exception e){if(!stopping)new Handler(getMainLooper()).post(()->shutdown(false,"VPN stopped before filtering could be verified."));}
    }
    void write(DnsWire.Packet p,byte[] answer){
        byte[] data=DnsWire.encode(p,answer);
        synchronized(wire){ParcelFileDescriptor fd=tun;if(stopping||fd==null)return;try{Os.write(fd.getFileDescriptor(),data,0,data.length);}catch(Exception ignored){}}
    }
    void forward(DnsWire.Packet pkt,DnsWire.Q q){
        byte[] result=null;
        try{result=resolve(pkt.dns,q);}catch(Exception ex){/* No unfiltered fallback. */}
        write(pkt,result==null?DnsWire.reply(pkt.dns,q,2,false):result.length>1232?DnsWire.reply(pkt.dns,q,0,true):result);
    }
    Network underlay(){
        Network candidate=null,fallback=null;Network current=cm.getActiveNetwork();
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities c=cm.getNetworkCapabilities(n);
            if(c==null||c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))continue;
            if(n.equals(current))return n;
            if(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))candidate=n;
            if(fallback==null)fallback=n;
        }return candidate!=null?candidate:fallback;
    }
    byte[] resolve(byte[] request,DnsWire.Q q)throws IOException{
        Network n=underlay();if(n==null||stopping)throw new IOException("No underlying network");
        String url=level==1?"https://family.adguard-dns.com/dns-query":"https://family.cloudflare-dns.com/dns-query";
        HttpsURLConnection http=(HttpsURLConnection)n.openConnection(new URL(url),java.net.Proxy.NO_PROXY);
        open.add(http);
        try{
            if(stopping)throw new IOException("VPN stopped");
            http.setConnectTimeout(2200);http.setReadTimeout(2500);http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");http.setDoOutput(true);http.setRequestProperty("Content-Type","application/dns-message");http.setRequestProperty("Accept","application/dns-message");http.setFixedLengthStreamingMode(request.length);
            try(OutputStream out=http.getOutputStream()){out.write(request);}
            if(http.getResponseCode()!=200)throw new IOException("DNS provider is unavailable");
            try(InputStream in=http.getInputStream();ByteArrayOutputStream os=new ByteArrayOutputStream()){
                byte[] b=new byte[2048];for(int k;(k=in.read(b))!=-1;){os.write(b,0,k);if(os.size()>32768)throw new IOException("DNS response too large");}
                byte[] data=os.toByteArray();if(!DnsWire.matches(request,q,data))throw new IOException("Unexpected DNS response");return data;
            }
        }finally{open.remove(http);http.disconnect();}
    }
    boolean vpnDnsPresent(){
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities c=cm.getNetworkCapabilities(n);LinkProperties lp=cm.getLinkProperties(n);
            if(c==null||lp==null||!c.hasTransport(NetworkCapabilities.TRANSPORT_VPN))continue;
            for(InetAddress a:lp.getDnsServers())if(DNS.equals(a.getHostAddress()))return true;
        }return false;
    }
    byte[] askTun(String name,int timeout)throws IOException{
        byte[] q=DnsWire.query(name,TagKeys.RNG.nextInt(65536));
        try(DatagramSocket s=new DatagramSocket()){
            s.setSoTimeout(timeout);s.connect(InetAddress.getByAddress(DNS_BYTES),53);s.send(new DatagramPacket(q,q.length));
            byte[] b=new byte[1500];DatagramPacket r=new DatagramPacket(b,b.length);s.receive(r);byte[] answer=Arrays.copyOf(b,r.getLength());
            if(!DnsWire.matches(q,DnsWire.question(q),answer))throw new IOException("Wrong DNS answer");return answer;
        }
    }
    synchronized void tick(boolean active){
        long now=SystemClock.elapsedRealtime(),wall=System.currentTimeMillis();
        if(lastTick!=0){long span=now-lastTick;if(Math.abs(wall-lastWall-span)<60000)store.credit(lastWall,span);}
        lastTick=active?now:0;lastWall=wall;
    }
    void watch(){
        boolean session=false;int attempt=0;
        while(!stopping){
            String issue=null;
            try{
                if(!vpnDnsPresent())throw new IOException("Android has not installed the DNS route.");
                byte[] local=askTun(testDomain,850);if((local[3]&15)!=3)throw new IOException("Local DNS block test failed.");
                // This checks the entire DNS path, from the VPN's virtual address to the chosen HTTPS resolver.
                byte[] good=askTun("example.com",6000);if((good[3]&15)!=0||DnsWire.u16(good,6)==0)throw new IOException("The encrypted DNS provider isn’t reachable.");
            }catch(Exception e){issue=e.getMessage()==null||e instanceof SocketTimeoutException?"DNS isn’t responding yet.":e.getMessage();}
            synchronized(this){if(stopping)return;
            if(issue==null){
                if(!session){if(!store.begin()){new Handler(getMainLooper()).post(()->shutdown(false,"Couldn’t save protection settings."));return;}session=true;}
                lastProof=SystemClock.elapsedRealtime();tick(true);publish(ON,"DNS route and filtering verified.");
            }else if(++attempt>1||session){tick(false);publish(ISSUE,issue+" Filtering isn’t fully verified.");}}
            try{Thread.sleep(issue==null?30000:1800);}catch(InterruptedException e){return;}
        }
    }
    synchronized void shutdown(boolean requested,String note){
        if(stopping)return;stopping=true;publish(STOPPING,"Checking that Android released the DNS filter…");tick(false);
        synchronized(wire){if(tun!=null){try{tun.close();}catch(IOException ignored){}tun=null;}}
        if(health!=null)health.interrupt();if(lookups!=null)lookups.shutdownNow();
        new Thread(()->{
            for(HttpsURLConnection c:open)try{c.disconnect();}catch(Exception ignored){}
            boolean released=false;
            try{
                if(router!=null)router.join(1500);if(health!=null)health.join(6400);
                for(int i=0;i<24&&vpnDnsPresent();i++)Thread.sleep(125);
                released=!vpnDnsPresent()&&(router==null||!router.isAlive());
            }catch(Exception ignored){}
            final boolean confirmed=released;
            new Handler(getMainLooper()).post(()->{
                running=false;lastProof=0;
                if(confirmed){
                    if(requested&&!store.end())noteOverride("VPN stopped, but the app couldn’t clear its saved session.");else publish(OFF,note);
                }else noteOverride("Android hasn’t confirmed that filtering stopped.");
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
            });
        },"taghaven-stop").start();
    }
    void noteOverride(String s){publish(ISSUE,s);}
    @Override public void onRevoke(){shutdown(false,"Android disconnected the VPN. Protection is inactive.");}
    @Override public void onDestroy(){if(running&&!stopping)shutdown(false,"Android ended the VPN service.");super.onDestroy();}
}
