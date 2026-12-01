package io.taghaven.protect;
import android.content.*;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AtomicFile;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

final class Store {
    static final String BUNDLED_DATE="30 Nov 2026";
    static final String URL="https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts";
    final Context ctx;final SharedPreferences p;
    Store(Context c){ctx=c.getApplicationContext();p=ctx.getSharedPreferences("taghaven",0);}
    int level(){return p.getInt("level",0);}
    String levelName(){return level()==1?"Enhanced":"Standard";}
    int hours(){return p.getInt("hours",0);}
    long activated(){return p.getLong("activated_elapsed",0);}
    int boot(){return Settings.Global.getInt(ctx.getContentResolver(),"boot_count",-1);}
    long left(){return Commitment.remaining(p.getLong("commit_duration",0),p.getLong("commit_until",0),p.getInt("commit_boot",-2),boot(),SystemClock.elapsedRealtime());}
    boolean begin(){
        long now=SystemClock.elapsedRealtime(); int b=boot(); long old=p.getLong("commit_duration",0); long end=p.getLong("commit_until",0);
        if(old>0&&left()>0){ if(p.getInt("commit_boot",-2)!=b)end=now+old; }
        else{old=hours()*3600000L;end=now+old;}
        return p.edit().putLong("activated_elapsed",now).putLong("commit_duration",old).putLong("commit_until",end).putInt("commit_boot",b).commit();
    }
    boolean end(){return p.edit().remove("activated_elapsed").remove("commit_duration").remove("commit_until").remove("commit_boot").commit();}
    void log(String text){p.edit().putString("interaction",text).putLong("interaction_time",System.currentTimeMillis()).apply();}
    static String stamp(long t){return DateFormatHolder.fmt("d MMM, HH:mm").format(new Date(t));}
    String interaction(){long t=p.getLong("interaction_time",0);return t==0?"No scans yet":p.getString("interaction","")+" · "+stamp(t);}
    String database(){long t=p.getLong("db_time",0);return t==0?BUNDLED_DATE+" · bundled":stamp(t)+" · updated";}
    static class DateFormatHolder {static SimpleDateFormat fmt(String s){return new SimpleDateFormat(s,Locale.getDefault());}}
    static String date(long t){return DateFormatHolder.fmt("yyyy-MM-dd").format(new Date(t));}
    long day(long t){return p.getLong("day_"+date(t),0);}
    synchronized void credit(long start,long ms){
        if(ms<=0||ms>120000)return;
        while(ms>0){Calendar c=Calendar.getInstance();c.setTimeInMillis(start);c.add(Calendar.DATE,1);c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
            long n=Math.min(ms,Math.max(1,c.getTimeInMillis()-start));String key="day_"+date(start);
            p.edit().putLong(key,p.getLong(key,0)+n).apply();start+=n;ms-=n;}
    }
    static final Pattern DOMAIN=Pattern.compile("[a-z0-9-]{1,63}(\\.[a-z0-9-]{1,63})+");
    static Set<String> parse(InputStream in)throws IOException{
        Set<String> list=new HashSet<>();int len=0;boolean header=false;
        try(BufferedReader br=new BufferedReader(new InputStreamReader(in,"UTF-8"))){for(String line;(line=br.readLine())!=null;){
            len+=line.length()+1;if(len>12*1024*1024||line.length()>4096)throw new IOException("Unexpected list size");
            if(line.startsWith("# Title: StevenBlack/hosts extension porn"))header=true;
            if(!line.startsWith("0.0.0.0 "))continue;
            String name=line.substring(8).trim().split("\\s+",2)[0].toLowerCase(Locale.ROOT);
            if(name.length()<=253&&DOMAIN.matcher(name).matches()&&!name.endsWith(".local"))list.add(name);
        }}
        if(!header||list.size()<10000||list.size()>300000)throw new IOException("Invalid domain database");
        return Collections.unmodifiableSet(list);
    }
    Set<String> rules()throws IOException{
        try{return parse(new AtomicFile(new File(ctx.getFilesDir(),"adult.hosts")).openRead());}
        catch(IOException ex){return parse(ctx.getAssets().open("adult.hosts"));}
    }
    int update()throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL).openConnection(Proxy.NO_PROXY);c.setConnectTimeout(6000);c.setReadTimeout(8000);c.setInstanceFollowRedirects(false);
        byte[] data;
        try{if(c.getResponseCode()!=200)throw new IOException("List unavailable");try(InputStream s=c.getInputStream();ByteArrayOutputStream o=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];for(int n;(n=s.read(buf))!=-1;){o.write(buf,0,n);if(o.size()>12*1024*1024)throw new IOException("Unexpected list size");}data=o.toByteArray();}}
        finally{c.disconnect();}
        int count=parse(new ByteArrayInputStream(data)).size();AtomicFile f=new AtomicFile(new File(ctx.getFilesDir(),"adult.hosts"));FileOutputStream out=f.startWrite();
        try{out.write(data);f.finishWrite(out);}catch(IOException ex){f.failWrite(out);throw ex;}
        p.edit().putLong("db_time",System.currentTimeMillis()).apply();return count;
    }
}
