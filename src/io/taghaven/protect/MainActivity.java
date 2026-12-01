package io.taghaven.protect;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.nfc.*;
import android.net.VpnService;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    static final int BG=0xff000000,CARD=0xff1c1c1e,ROW=0xff2b2b2d,EDGE=0xff29292c,FG=0xfff5f5f7,MUTED=0xffa1a1a9,BLUE=0xff077ff6,PALE=0xff7ac1ff;
    final Handler ui=new Handler(Looper.getMainLooper());
    final AtomicBoolean reading=new AtomicBoolean(false);
    Store store;TagKeys keys;NfcAdapter nfc;
    LinearLayout root,content; TextView status,sub,bar,seen,level,clock; CalendarView calendar; Glyph badge;
    Dialog sheet; TextView scanTitle,scanBody;
    volatile boolean foreground;
    volatile int pauseGeneration;
    boolean reader,updating,vpnConsent,stopConsent,manage=false;
    volatile Scan scan;
    static volatile long lastAccepted=-1200;
    Intent pendingNfc;

    static final class Scan {
        final boolean pairing,compatibility;
        volatile byte[] firstId;
        volatile long firstTap;
        volatile TagKeys.Pairing pending;
        volatile boolean detected;
        Scan(boolean pairing,boolean compatibility){this.pairing=pairing;this.compatibility=compatibility;}
    }

    @Override public void onCreate(Bundle b){super.onCreate(b);store=new Store(this);keys=new TagKeys(store);nfc=NfcAdapter.getDefaultAdapter(this);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(0);
        home();syncTagIdDispatch();
        if(b==null)receiveNfc(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);receiveNfc(intent);}
    @Override protected void onResume(){super.onResume();foreground=true;consumeNfc();listen();ui.removeCallbacks(refresh);ui.post(refresh);}
    @Override protected void onPause(){foreground=false;pauseGeneration++;pendingNfc=null;stopReader();ui.removeCallbacks(refresh);super.onPause();}
    void syncTagIdDispatch(){
        ComponentName alias=new ComponentName(this,getPackageName()+".TagIdDispatch");
        PackageManager pm=getPackageManager();
        int wanted=keys.compatibility()?PackageManager.COMPONENT_ENABLED_STATE_ENABLED:PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
        if(pm.getComponentEnabledSetting(alias)!=wanted)pm.setComponentEnabledSetting(alias,wanted,PackageManager.DONT_KILL_APP);
    }
    void receiveNfc(Intent intent){
        if(intent==null)return;
        boolean compat=keys.compatibility();
        String action=intent.getAction();
        boolean match=compat?NfcAdapter.ACTION_TECH_DISCOVERED.equals(action):
            NfcAdapter.ACTION_NDEF_DISCOVERED.equals(action)&&TagKeys.MIME_TYPE.equals(intent.getType());
        if(!match||!keys.has())return;
        pendingNfc=intent;
        if(foreground)consumeNfc();
    }
    @SuppressWarnings("deprecation")
    void consumeNfc(){
        Intent intent=pendingNfc;pendingNfc=null;
        if(intent==null||scan!=null||screenLock().isKeyguardLocked())return;
        final Tag tag;
        try{tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);}
        catch(RuntimeException malformed){return;}
        if(tag==null)return;
        if(!keys.matchesRegisteredId(tag)){toast("This isn’t the tag registered on this phone.");return;}
        new Thread(()->scanTag(tag,true),"taghaven-nfc-dispatch").start();
    }
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);super.onDestroy();}
    int d(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    GradientDrawable shape(int color,float radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));if(stroke!=0)g.setStroke(d(1),stroke);return g;}
    Drawable press(int color,float r){return new RippleDrawable(ColorStateList.valueOf(0x33ffffff),shape(color,r,0),shape(0xffffffff,r,0));}
    TextView txt(String s,float size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setFontFeatureSettings("tnum");v.setIncludeFontPadding(false);v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return v;}
    TextView action(String s,boolean primary){TextView v=txt(s,15,FG,true);v.setGravity(Gravity.CENTER);v.setMinHeight(d(primary?56:42));v.setPadding(d(16),d(8),d(16),d(8));v.setBackground(press(primary?BLUE:ROW,primary?24:24));return v;}
    void add(LinearLayout p,View c,int h){p.addView(c,new LinearLayout.LayoutParams(-1,h<0?h:d(h)));}
    void weight(LinearLayout p,View c){p.addView(c,new LinearLayout.LayoutParams(0,-2,1));}
    void gap(LinearLayout p,int h){add(p,new Space(this),h);}
    void rule(LinearLayout p){View v=new View(this);v.setBackgroundColor(EDGE);p.addView(v,new LinearLayout.LayoutParams(-1,d(1)));}
    void pad(View v,int a,int b,int c,int e){v.setPadding(d(a),d(b),d(c),d(e));}
    void label(String s){TextView v=txt(s,16,MUTED,true);pad(v,2,0,0,10);add(content,v,-2);}
    void home(){
        manage=false;root=col();root.setBackgroundColor(BG);pad(root,16,2,16,10);setContentView(root);
        LinearLayout nav=row();nav.setMinimumHeight(d(58));TextView title=txt("Taghaven",27,FG,true);title.setLetterSpacing(-.045f);weight(nav,title);
        TextView settings=action("Settings",false);settings.setTextColor(MUTED);nav.addView(settings);settings.setOnClickListener(v->settings());add(root,nav,58);
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content=col();pad(content,0,5,0,12);scroll.addView(content);
        LinearLayout hero=row();hero.setBackground(shape(0xff07101b,25,0xff13283f));pad(hero,16,18,16,18);badge=new Glyph(false);hero.addView(badge,new LinearLayout.LayoutParams(d(64),d(64)));
        LinearLayout headlines=col();pad(headlines,14,0,0,0);weight(hero,headlines);TextView over=txt("ADULT PROTECTION",11,PALE,true);over.setLetterSpacing(.17f);add(headlines,over,-2);gap(headlines,6);
        status=txt("",32,FG,true);status.setLetterSpacing(-.03f);add(headlines,status,-2);gap(headlines,6);sub=txt("",12,0xffa7bad0,false);add(headlines,sub,-2);add(content,hero,-2);
        gap(content,23);
        LinearLayout activity=row();weight(activity,txt("Activity",17,MUTED,true));TextView days=txt("Last 28 days",12,MUTED,false);pad(days,10,5,10,5);days.setBackground(shape(CARD,12,EDGE));activity.addView(days);add(content,activity,-2);gap(content,10);
        LinearLayout chart=col();chart.setBackground(shape(BG,24,EDGE));pad(chart,14,13,14,13);LinearLayout topline=row();clock=txt("",15,FG,true);weight(topline,clock);
        int[] legendC={0xff0a2543,0xff0a3d72,0xff0c56a6,0xff0872dc};String[] legend={"<1h","1–3h","3–5h","5h+"};
        for(int i=0;i<4;i++){View dot=new View(this);dot.setBackground(shape(legendC[i],3,0));LinearLayout.LayoutParams z=new LinearLayout.LayoutParams(d(7),d(7));z.leftMargin=d(6);z.rightMargin=d(3);topline.addView(dot,z);topline.addView(txt(legend[i],9,MUTED,false));}
        add(chart,topline,-2);gap(chart,7);
        calendar=new CalendarView();add(chart,calendar,-2);add(content,chart,-2);gap(content,22);
        label("Physical key");LinearLayout tags=col();tags.setBackground(shape(BG,24,EDGE));
        keyRow(tags);add(content,tags,-2);
        gap(content,20);label("Protection details");LinearLayout details=col();details.setBackground(shape(BG,24,EDGE));pad(details,14,3,14,3);
        level=detailRow(details,"Protection level","");rule(details);seen=detailRow(details,"Last NFC interaction","");rule(details);detailRow(details,"Filter database",store.database());add(content,details,-2);
        gap(root,4);
        LinearLayout launcher=row();launcher.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff0756c6,0xff0788ff}),shape(0xffffffff,23,0)));
        ((GradientDrawable)((RippleDrawable)launcher.getBackground()).getDrawable(0)).setCornerRadius(d(23));pad(launcher,15,5,15,5);Glyph mini=new Glyph(true);launcher.addView(mini,new LinearLayout.LayoutParams(d(32),d(36)));
        bar=txt("Scan NFC tag",16,FG,true);pad(bar,10,0,4,0);weight(launcher,bar);launcher.addView(txt("›",26,FG,false));launcher.setContentDescription("Scan NFC tag");launcher.setOnClickListener(v->scanOrPair());add(root,launcher,59);
        updateHome();
    }
    TextView detailRow(LinearLayout p,String l,String v){LinearLayout r=row();pad(r,0,12,0,12);TextView a=txt(l,13,MUTED,false);weight(r,a);TextView b=txt(v,13,FG,false);b.setMaxWidth(d(205));b.setGravity(Gravity.END);r.addView(b);add(p,r,-2);return b;}
    void keyRow(LinearLayout p){LinearLayout line=row();pad(line,12,11,12,11);Glyph g=new Glyph(true);line.addView(g,new LinearLayout.LayoutParams(d(34),d(34)));LinearLayout labels=col();pad(labels,9,0,3,0);weight(line,labels);
        add(labels,txt("Protection tag",15,FG,true),-2);gap(labels,4);add(labels,txt(keys.label(),12,MUTED,false),-2);
        TextView pill=txt(keys.has()?"ON & OFF":"Set up",11,PALE,true);pad(pill,9,6,9,6);pill.setBackground(shape(0xff0e243a,13,0));line.addView(pill);line.setOnClickListener(v->scanOrPair());add(p,line,-2);
    }
    void stopReader(){if(reader&&nfc!=null)try{nfc.disableReaderMode(this);}catch(Exception ignored){}reader=false;}
    void listen(){if(nfc==null||!foreground)return;if(scan==null){stopReader();return;}try{if(!nfc.isEnabled()){reader=false;return;}if(reader)return;
        Bundle b=new Bundle();b.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY,200);
        nfc.enableReaderMode(this,this::tag,NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,b);reader=true;
    }catch(Exception e){reader=false;}}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    String runtime(){if(FilterVpn.ON.equals(FilterVpn.state)&&!FilterVpn.currentOn())return FilterVpn.ISSUE;return FilterVpn.state;}
    void updateHome(){if(manage||status==null)return;
        String s=runtime();status.setText(s);status.setTextSize(FilterVpn.ISSUE.equals(s)?22:32);sub.setText(FilterVpn.detail);badge.invalidate();
        long left=store.left();bar.setText(FilterVpn.ON.equals(s)?"Protection active  ·  Scan tag":FilterVpn.busy()?"Checking protection…":"Scan NFC tag");
        long day=System.currentTimeMillis();int streak=0;Calendar c=Calendar.getInstance();c.setTimeInMillis(day);if(store.day(day)<60000)c.add(Calendar.DAY_OF_YEAR,-1);
        for(int a=0;a<366&&store.day(c.getTimeInMillis())>=60000;a++,c.add(Calendar.DAY_OF_YEAR,-1))streak++;
        clock.setText(streak+" day"+(streak==1?"":"s")+" streak");
        seen.setText(store.interaction());level.setText(store.levelName()+(left>0?" · Strict":""));calendar.refreshCells();
    }
    final Runnable refresh=new Runnable(){public void run(){if(!foreground)return;listen();updateHome();ui.postDelayed(this,1000);}};
    boolean locked(){return store.left()>0||FilterVpn.running||FilterVpn.busy()||vpnConsent||stopConsent;}
    void scanOrPair(){if(keys.has())openScan(false,keys.compatibility());else confirmPair();}
    void confirmPair(){
        if(locked()){toast("Stop protection before changing the tag.");return;}
        new AlertDialog.Builder(this).setTitle("Register protection tag?").setMessage("Taghaven can write an encrypted code to a compatible blank tag. If your sticker can’t be written to, you can pair its ID instead. The same tag starts and stops protection."+(keys.has()?" This replaces your current tag.":""))
            .setNegativeButton("Cancel",null).setPositiveButton("Write app code",(dia,w)->openScan(true,false))
            .setNeutralButton("Use tag ID",(dia,w)->confirmCompatibility()).show();
    }
    KeyguardManager screenLock(){return (KeyguardManager)getSystemService(KEYGUARD_SERVICE);}
    void confirmCompatibility(){
        if(locked()){toast("Stop protection before changing the tag.");return;}
        if(!screenLock().isDeviceSecure()){toast("Set a screen lock in Android Settings before using tag ID pairing.");return;}
        new AlertDialog.Builder(this).setTitle("Pair without writing?")
            .setMessage("This won’t change the sticker. Tag IDs can be copied, so you’ll also confirm your Android screen lock when turning protection off.")
            .setNegativeButton("Cancel",null).setPositiveButton("Pair tag ID",(a,b)->openScan(true,true)).show();
    }
    void openScan(boolean pairing,boolean compatibility){
        if(nfc==null){toast("This Android device has no NFC reader.");return;}
        if(!nfc.isEnabled()){new AlertDialog.Builder(this).setTitle("Turn on NFC").setMessage("Enable NFC in Android Settings, then reopen the scanner.").setPositiveButton("NFC settings",(a,b)->startActivity(new Intent(android.provider.Settings.ACTION_NFC_SETTINGS))).setNegativeButton("Cancel",null).show();return;}
        if(sheet!=null)sheet.dismiss();
        final Scan session=new Scan(pairing,compatibility);final Dialog q=new Dialog(this);sheet=q;scan=session;
        LinearLayout panel=col();panel.setBackground(shape(CARD,32,0));pad(panel,22,15,22,21);LinearLayout head=row();TextView x=action("×",false);x.setContentDescription("Close scanner");head.addView(x,new LinearLayout.LayoutParams(d(44),d(44)));TextView cap=txt("NFC scanner",16,FG,true);cap.setGravity(Gravity.CENTER);weight(head,cap);head.addView(new Space(this),new LinearLayout.LayoutParams(d(44),d(44)));add(panel,head,46);x.setOnClickListener(v->{scan=null;q.dismiss();});
        gap(panel,24);Glyph g=new Glyph(true);LinearLayout.LayoutParams gl=new LinearLayout.LayoutParams(d(115),d(115));gl.gravity=Gravity.CENTER;panel.addView(g,gl);gap(panel,17);
        scanTitle=txt(pairing?"Register your tag":"Ready to scan",29,FG,true);scanTitle.setGravity(Gravity.CENTER);add(panel,scanTitle,-2);gap(panel,9);
        scanBody=txt(pairing?(compatibility?"Hold one sticker against the back of your phone. You’ll scan it twice; nothing is written.":"Hold a blank writable NFC tag against the back of your phone."):"Lift your tag if it’s already touching, then hold it against the back of your phone.",15,MUTED,false);scanBody.setGravity(Gravity.CENTER);scanBody.setLineSpacing(d(3),1);add(panel,scanBody,-2);gap(panel,23);
        TextView wait=txt("●   Waiting for NFC",13,PALE,true);wait.setGravity(Gravity.CENTER);add(panel,wait,27);gap(panel,7);
        q.setContentView(panel);Window w=q.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setGravity(Gravity.BOTTOM);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.68f);}
        q.setOnDismissListener(z->{if(sheet==q){sheet=null;if(scan==session)scan=null;listen();}});q.show();if(w!=null){w.setLayout(-1,-2);w.setNavigationBarColor(BG);}
        listen();if(!reader)scanError("Could not start the NFC reader. Check that NFC is on, then reopen the scanner.");
        else ui.postDelayed(()->{if(scan==session&&!session.detected&&sheet==q)scanBody.setText("No tag detected yet. Hold one sticker at the NFC spot on the back of your phone. Keep other tags and metal away.");},5000);
    }
    void scanError(String msg){if(sheet!=null){scanBody.setText(msg+"\nLift the tag and try again.");}else toast(msg);}
    void tag(Tag t){scanTag(t,false);}
    void scanTag(Tag t,boolean dispatched){
        int generation=pauseGeneration;
        Scan open=scan;
        if(!foreground||screenLock().isKeyguardLocked()||(dispatched?open!=null:open==null))return;
        if(open==null&&!keys.matchesRegisteredId(t))return;
        Scan session=open==null?new Scan(false,keys.compatibility()):open;
        if((!session.pairing&&SystemClock.elapsedRealtime()<lastAccepted+1200)||!reading.compareAndSet(false,true))return;
        session.detected=true;
        // Android invokes the reader callback off the UI thread. Read/write the discovered tag
        // now; avoid handing the tag through the UI queue and reconnecting with another tech.
        ui.post(()->{if(scan==session&&sheet!=null)scanBody.setText(session.pairing&&!session.compatibility?"Checking and writing the app code…":"Checking your tag…");});
        String error=null;boolean again=false;TagKeys.Pairing pair=null;
        try{
            if(session.compatibility){
                if(session.pairing){
                    byte[] id=TagKeys.compatibilityId(t);
                    if(session.firstId==null){session.firstId=id;session.firstTap=SystemClock.elapsedRealtime();again=true;}
                    else if(SystemClock.elapsedRealtime()-session.firstTap<750){again=true;}
                    else if(!TagIdentifier.repeats(session.firstId,id))throw new java.io.IOException("The two scans didn’t match. Tap the first sticker again, or cancel and restart pairing.");
                }else if(dispatched)keys.checkLiveCompatibility(t);
                else keys.checkCompatibility(t);
            }else if(session.pairing){
                if(session.pending==null){pair=keys.write(t);again=pair.rescan;if(again)session.pending=pair;}
                else{pair=session.pending;keys.verify(t,pair);}
            }else keys.check(t);
        }catch(TagLostException e){error="The tag moved out of range. Hold it steady for longer.";}
        catch(Exception e){error=e instanceof java.io.IOException&&e.getMessage()!=null?e.getMessage():"Could not read or verify the Taghaven code.";}
        // Avoid a held tag being redispatched when the scanner closes or Android switches modes.
        if(error==null&&!again&&nfc!=null)try{nfc.ignore(t,700,null,null);}catch(RuntimeException ignored){}
        final String failure=error;final boolean rescan=again;final TagKeys.Pairing verified=pair;
        ui.post(()->{try{
            if(scan!=open||generation!=pauseGeneration||!foreground||screenLock().isKeyguardLocked())return;
            if(failure!=null){
                store.log(session.pairing?"Registration incomplete":"Tag rejected");
                scanError(dispatched?"Couldn’t verify this tap. Tap Scan NFC tag, then lift and tap your registered tag again.":failure);return;
            }
            if(rescan){scanBody.setText(session.compatibility?"Lift the sticker, wait a moment, then tap it again to confirm its ID.":"Code written. Lift the same tag and tap it again to verify registration.");return;}
            if(session.pairing){
                if(locked()){scanError("Stop protection before changing the tag.");return;}
                try{if(session.compatibility)keys.saveCompatibility(session.firstId);else keys.save(verified);}catch(java.io.IOException e){scanError(e.getMessage());return;}
                syncTagIdDispatch();store.log("Protection tag registered");
            }
            lastAccepted=SystemClock.elapsedRealtime();scan=null;if(sheet!=null)sheet.dismiss();
            if(session.pairing){toast("One tag registered for ON and OFF.");if(manage)settings();else home();}
            else {if(dispatched&&manage)home();toggleProtection(session.compatibility);}
        }finally{reading.set(false);}});
    }
    void toggleProtection(boolean compatibility){
        if(stopConsent)return;
        if(vpnConsent){toast("Finish the Android VPN prompt first.");return;}
        switch(TagCode.action(FilterVpn.running,FilterVpn.busy(),FilterVpn.currentOn(),store.left())){
            case TagCode.WAIT:toast("Wait for the VPN to finish checking protection.");return;
            case TagCode.LOCKED:store.log("Stop declined · Strict Mode");toast("Strict Mode is locked for "+remaining()+".");updateHome();return;
            case TagCode.STOP:
                if(compatibility){confirmStopWithScreenLock();return;}
                requestFilterStop();return;
            default:store.log("Protection tag · start requested");
        }
        try{
            Intent permission=VpnService.prepare(this);
            if(permission!=null){vpnConsent=true;startActivityForResult(permission,42);}else startFilter();
        }catch(Exception e){vpnConsent=false;toast("Android could not request VPN access.");}
    }
    void confirmStopWithScreenLock(){
        try{
            KeyguardManager lock=screenLock();
            Intent i=lock.isDeviceSecure()?lock.createConfirmDeviceCredentialIntent("Stop protection?","Confirm your Android screen lock to turn protection off."):null;
            if(i==null){toast("A screen lock is required to stop protection with this tag.");return;}
            stopConsent=true;startActivityForResult(i,43);
        }catch(Exception e){stopConsent=false;toast("Android could not open screen-lock confirmation.");}
    }
    void requestFilterStop(){
        if(TagCode.action(FilterVpn.running,FilterVpn.busy(),FilterVpn.currentOn(),store.left())!=TagCode.STOP){
            toast(store.left()>0?"Strict Mode is locked for "+remaining()+".":"Protection is no longer ready to stop.");return;
        }
        store.log("Protection tag · stop requested");
        try{startService(new Intent(this,FilterVpn.class).setAction(FilterVpn.DOWN));}catch(Exception e){toast("Android could not request a VPN stop.");}
        updateHome();
    }
    void startFilter(){try{startForegroundService(new Intent(this,FilterVpn.class).setAction(FilterVpn.UP));}catch(Exception ex){toast("Android blocked the VPN start.");}}
    @Override protected void onActivityResult(int request,int result,Intent i){
        super.onActivityResult(request,result,i);
        if(request==42){vpnConsent=false;if(result==RESULT_OK)startFilter();else toast("VPN permission denied. Protection is off.");}
        if(request==43){boolean confirmed=stopConsent&&result==RESULT_OK;stopConsent=false;if(confirmed&&keys.compatibility())requestFilterStop();}
    }
    String remaining(){long m=(store.left()+59999)/60000;return m/60>0?(m/60)+"h "+(m%60)+"m":m+"m";}
    void settings(){
        manage=true;root=col();root.setBackgroundColor(CARD);pad(root,16,4,16,0);setContentView(root);
        LinearLayout nav=row();TextView close=action("×",false);close.setContentDescription("Close settings");nav.addView(close,new LinearLayout.LayoutParams(d(44),d(44)));close.setOnClickListener(v->home());weight(nav,new Space(this));add(root,nav,55);
        ScrollView sv=new ScrollView(this);sv.setVerticalScrollBarEnabled(false);root.addView(sv,new LinearLayout.LayoutParams(-1,0,1));content=col();pad(content,0,8,0,15);sv.addView(content);
        TextView title=txt("Settings",34,FG,true);title.setLetterSpacing(-.04f);add(content,title,-2);gap(content,15);
        if(locked()){TextView lock=txt(store.left()>0?"Strict Mode is locked for "+remaining()+". If the VPN disconnects, scan your tag to restore it.":"Stop protection before editing tags or the protection level.",14,0xffffb478,false);pad(lock,16,13,16,13);lock.setBackground(shape(ROW,20,0));add(content,lock,-2);gap(content,18);}
        label("Physical key");LinearLayout tags=group();setting(tags,keys.has()?"Change protection tag":"Register protection tag",keys.label(),this::confirmPair);gap(content,20);
        label("Protection");LinearLayout modes=group();setting(modes,"Protection level",store.levelName(),this::levels);rule(modes);setting(modes,"Strict Mode",store.hours()==0?"Off":store.hours()+" h",this::strict);gap(content,20);
        label("Support");LinearLayout help=group();setting(help,"Filter database",updating?"Updating…":"Update",this::database);rule(help);setting(help,"Emergency recovery",null,this::emergency);
        gap(content,17);TextView hint=txt("Taghaven filters system DNS. It cannot inspect encrypted page content or control apps using their own DNS.",12,MUTED,false);pad(hint,3,0,3,0);add(content,hint,-2);
    }
    LinearLayout group(){LinearLayout a=col();a.setBackground(shape(ROW,22,0));pad(a,14,0,14,0);add(content,a,-2);return a;}
    void setting(LinearLayout p,String title,String value,Runnable cb){LinearLayout r=row();pad(r,3,15,1,15);r.setMinimumHeight(d(54));weight(r,txt(title,16,FG,false));if(value!=null){TextView v=txt(value,13,MUTED,false);pad(v,6,0,8,0);r.addView(v);}r.addView(txt("›",22,0xff9c9ca4,false));r.setOnClickListener(x->cb.run());add(p,r,-2);}
    void levels(){if(locked()){toast("Stop protection before changing its level.");return;}
        new AlertDialog.Builder(this).setTitle("Protection level").setSingleChoiceItems(new String[]{"Standard · adult sites","Enhanced · family filter"},store.level(),(q,i)->{
            if(!locked()){store.p.edit().putInt("level",i).apply();settings();}q.dismiss();}).setNegativeButton("Cancel",null).show();}
    void strict(){if(locked()){toast(store.left()>0?"Strict Mode is locked for "+remaining()+".":"Stop protection before editing Strict Mode.");return;}
        int[] hours={0,1,4,12,24,72};String[] labels={"Off","1 hour","4 hours","12 hours","24 hours","72 hours"};
        new AlertDialog.Builder(this).setTitle("Strict Mode commitment").setItems(labels,(q,i)->{
            if(hours[i]==0){if(!locked()){store.p.edit().putInt("hours",0).apply();settings();}return;}
            new AlertDialog.Builder(this).setTitle("Commit for "+labels[i]+"?").setMessage("The timer starts when filtering is verified. Your tag can’t stop protection until the timer ends. The timer does not stop filtering by itself. Android still lets the device owner disconnect the VPN in an emergency.")
                .setNegativeButton("Cancel",null).setPositiveButton("Confirm",(a,b)->{if(!locked()){store.p.edit().putInt("hours",hours[i]).apply();settings();}}).show();
        }).setNegativeButton("Cancel",null).show();
    }
    void database(){if(updating)return;
        new AlertDialog.Builder(this).setTitle("Filter database").setMessage("Last successful update: "+store.database()+". Download the latest adult-domain list? If protection is running, the new list takes effect next time the filter starts.")
            .setNegativeButton("Cancel",null).setPositiveButton("Update",(a,b)->{
                updating=true;settings();new Thread(()->{String msg;try{int n=store.update();msg="Database updated · "+n+" domains.";}catch(Exception e){msg="Update failed. The previous database is still available.";}String out=msg;ui.post(()->{updating=false;if(!isDestroyed()){toast(out);if(manage)settings();else home();}});},"taghaven-database").start();}).show();
    }
    void emergency(){new AlertDialog.Builder(this).setTitle("Emergency recovery")
        .setMessage("If the filter interrupts essential access or your protection tag is lost, open Android Settings → Network & internet → VPN → Taghaven, then disconnect the VPN. This stops filtering at the operating-system level. The commitment remains in the app: scan your tag to restore protection. If the phone restarts during Strict Mode, scan your tag; the full commitment restarts because elapsed time across a reboot cannot be trusted. Use this feature only on a device you control.")
        .setNegativeButton("Close",null).setPositiveButton("Open VPN settings",(a,b)->{try{startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));}catch(Exception e){toast("Open VPN from Android Settings.");}}).show();}
    @Override public void onBackPressed(){if(manage)home();else super.onBackPressed();}
    final class Glyph extends View {
        final boolean fob;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Glyph(boolean f){super(MainActivity.this);fob=f;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){c.save();float u=Math.min(getWidth(),getHeight());c.translate((getWidth()-u)*.5f,(getHeight()-u)*.5f);c.scale(u/100,u/100);
            if(fob){
                Path s=new Path();s.moveTo(50,9);s.cubicTo(60,8,68,18,78,32);s.cubicTo(88,47,95,67,83,80);s.cubicTo(69,101,35,101,19,83);s.cubicTo(3,65,13,45,25,27);s.cubicTo(32,17,40,10,50,9);s.close();
                p.setStyle(Paint.Style.FILL);p.setColor(0xffd4e9fd);c.drawPath(s,p);c.save();c.scale(.91f,.91f,50,52);p.setShader(new LinearGradient(22,17,86,92,0xff599afb,0xff1358b9,Shader.TileMode.CLAMP));c.drawPath(s,p);p.setShader(null);c.restore();
                p.setColor(0xffd9edff);c.drawOval(44,17,57,23,p);p.setColor(0xff132d56);c.drawCircle(40,59,3.7f,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3.7f);p.setStrokeCap(Paint.Cap.ROUND);for(int j=0;j<3;j++){int r=11+j*7;c.drawArc(39-r,59-r,39+r,59+r,-55,110,false,p);}p.setStyle(Paint.Style.FILL);
            }else{
                boolean active=FilterVpn.currentOn();p.setColor(active?0xff0f4275:0xff102843);c.drawCircle(50,50,48,p);p.setColor(active?0xff075aad:0xff173656);c.drawCircle(50,50,37,p);
                Path s=new Path();s.moveTo(50,24);s.lineTo(70,33);s.lineTo(70,48);s.cubicTo(70,61,62,70,50,76);s.cubicTo(38,70,30,61,30,48);s.lineTo(30,33);s.close();p.setColor(PALE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3.5f);c.drawPath(s,p);
                if(active){Path tick=new Path();tick.moveTo(41,50);tick.lineTo(47,57);tick.lineTo(60,44);c.drawPath(tick,p);}else{c.drawLine(43,50,57,50,p);}p.setStyle(Paint.Style.FILL);
            }c.restore();
        }
    }
    final class CalendarView extends LinearLayout {
        final int[] fills={0xff161618,0xff0a2543,0xff0a3d72,0xff0c56a6,0xff0872dc};final TextView[] numbers=new TextView[28],tiles=new TextView[28];long before=0;
        CalendarView(){super(MainActivity.this);setOrientation(VERTICAL);for(int y=0;y<4;y++){LinearLayout row=row();for(int x=0;x<7;x++){int index=y*7+x;LinearLayout v=col();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(d(2),d(2),d(2),d(3));row.addView(v,lp);TextView n=txt("",11,MUTED,false);n.setGravity(Gravity.CENTER);add(v,n,17);numbers[index]=n;
            TextView chip=txt("",12,FG,false);chip.setBackground(shape(fills[0],4,0));add(v,chip,Math.max(25,Math.min(44,(getResources().getConfiguration().screenWidthDp-96)/7)));tiles[index]=chip;}add(this,row,-2);}}
        void refreshCells(){long t=System.currentTimeMillis();if(t-before>1000){before=t;Calendar day=Calendar.getInstance();day.add(Calendar.DAY_OF_YEAR,-27);for(int i=0;i<28;i++,day.add(Calendar.DAY_OF_YEAR,1)){long when=day.getTimeInMillis(),ms=store.day(when);int heat=Commitment.cell(ms);int index=i;numbers[i].setText(Integer.toString(day.get(Calendar.DAY_OF_MONTH)));tiles[i].setBackground(shape(fills[heat],5,i==27?0xff476581:0));String line=Store.DateFormatHolder.fmt("EEE, d MMM").format(new Date(when))+" · "+(ms/60000)+" min verified";tiles[i].setContentDescription(line);tiles[i].setOnClickListener(v->toast(line));}}}
    }
}
