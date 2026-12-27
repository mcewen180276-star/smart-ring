package com.mike.ring;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import java.time.*;
import java.util.*;
import static com.mike.ring.RingProtocol.*;

public final class RingService extends Service {
    static final UUID UART=UUID.fromString("6e40fff0-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID TX=UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID RX=UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID BIG=UUID.fromString("de5bf728-d711-4e47-af26-65e3012a5dc7");
    static final UUID BTX=UUID.fromString("de5bf72a-d711-4e47-af26-65e3012a5dc7");
    static final UUID BRX=UUID.fromString("de5bf729-d711-4e47-af26-65e3012a5dc7");
    static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    public final Handler h=new Handler(Looper.getMainLooper());
    RingStore store; SharedPreferences prefs; BluetoothAdapter adapter; BluetoothGatt g;
    BluetoothGattCharacteristic tx,btx; boolean ready,secondary,scanning,connecting,stopped,syncRunning;
    String status="Not connected",syncStatus="Not synced",liveStatus="Ready",monitorStatus="Not read";
    int battery=-1,liveKind,liveValue=-1,retry,version;long lastLive,operationToken,lastSync,scanToken,writeToken,liveToken;
    final Map<String,String> found=new LinkedHashMap<>(),capabilities=new LinkedHashMap<>();
    final StringBuilder log=new StringBuilder();
    RingStore.Session session; PowerManager.WakeLock wake; String bridgeId=""; boolean bridgeRegistered;
    final ArrayDeque<Job> jobs=new ArrayDeque<>();Job job;int successes,failures,readCount;
    final ArrayDeque<Write> writes=new ArrayDeque<>();boolean writing;
    static class Job {
        final int cmd,offset;final LocalDate date;boolean alternate;
        Heart heart; ActivityLog activity; IndexLog index; Big big;
        Job(int c,int o,LocalDate d){cmd=c;offset=o;date=d;reset();}
        boolean secondary(){return cmd==0x27||cmd==0x2a||cmd==0x25;}
        String name(){switch(cmd){case 0x15:return "Heart rate";case 0x43:return "Activity";case 0x37:return "Stress";case 0x39:return "HRV proxy";case 0x27:return "Sleep";case 0x2a:return "Oxygen";default:return "Skin temperature";}}
        void reset(){if(cmd==0x15)heart=new Heart(date);else if(cmd==0x43)activity=new ActivityLog(date);else if(secondary())big=new Big(cmd,date);else index=new IndexLog(date,cmd);}
        byte[] request(){if(cmd==0x15)return heartRequest(date);if(cmd==0x43)return command(cmd,offset,15,0,95,1);if(secondary())return bigRequest(cmd,alternate);return command(cmd,offset);}
        Batch feed(byte[] p){if(heart!=null)return heart.feed(p);if(activity!=null)return activity.feed(p);if(big!=null)return big.feed(p);return index.feed(p);}
    }
    static class Write {final BluetoothGattCharacteristic c;final byte[] bytes;Write(BluetoothGattCharacteristic c,byte[] b){this.c=c;bytes=b;}}
    public final class LocalBinder extends Binder { public RingService get(){return RingService.this;} }
    @Override public IBinder onBind(Intent i){return new LocalBinder();}
    @Override public void onCreate(){
        super.onCreate();store=new RingStore(this);prefs=store.prefs;adapter=getSystemService(BluetoothManager.class).getAdapter();lastSync=prefs.getLong("lastSync",0);
        session=store.active();if(session!=null)bridgeId=prefs.getString("activeBridgeId","");if(session!=null){ // previous process interruption: preserve saved samples; require an explicit resume
            if(!session.paused){session.activeMs+=Math.max(0,session.end-session.segment);session.paused=true;store.save(session);}liveStatus="Previous class recovered — resume when ready";
        }
        NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("ring_connection","Smart Ring connection",NotificationManager.IMPORTANCE_LOW));
        for(String k:new String[]{"Heart rate","Activity","Sleep","Oxygen","HRV proxy","Stress","Skin temperature","Live heart rate","Live oxygen"})capabilities.put(k,"Not tested");
        IntentFilter bridgeFilter=new IntentFilter("com.mike.ring.CLASS_EVENT");if(Build.VERSION.SDK_INT>=33)registerReceiver(bridge,bridgeFilter,Context.RECEIVER_EXPORTED);else registerReceiver(bridge,bridgeFilter);bridgeRegistered=true;
        h.postDelayed(tick,1000);
    }
    boolean permission(){return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(!permission()){stopSelf();return START_NOT_STICKY;}
        if(i!=null&&"STOP_SERVICE".equals(i.getAction())){finishClass();disconnect();stopSelf();return START_NOT_STICKY;}
        startForeground(42,notification());
        if(prefs.getBoolean("auto",true)&&g==null&&!scanning)reconnect(false);
        return START_STICKY;
    }
    Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,RingService.class).setAction("STOP_SERVICE"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        String title=session!=null?"Recording "+session.kind:"Smart Ring Studio";String msg=session!=null?(session.paused?"Paused":(ready?"Recording • "+(liveValue>0?liveValue+" bpm":"waiting for pulse"):"Ring reconnecting")):status+(battery>=0&&ready?" • "+battery+"%":"");
        return new Notification.Builder(this,"ring_connection").setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle(title).setContentText(msg).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Stop service",stop).build();
    }
    void changed(){version++;try{getSystemService(NotificationManager.class).notify(42,notification());}catch(Exception ignored){}}
    void state(String s){status=s;changed();}
    void line(String s){log.append(java.time.LocalTime.now().withNano(0)).append(" ").append(s).append('\n');if(log.length()>100000)log.delete(0,log.length()-80000);}
    final Runnable tick=new Runnable(){public void run(){
        if(stopped)return;
        long now=System.currentTimeMillis();
        if(session!=null&&!session.paused){session.end=now;store.save(session);}
        int minutes=prefs.getInt("syncMinutes",30);
        if(ready&&session==null&&liveKind==0&&!busy()&&minutes>0&&now-lastSync>=minutes*60000L&&now-lastAttempt>60000L)syncAll();
        if(g==null&&!connecting&&!scanning&&prefs.getBoolean("auto",true)&&now>=nextRetry)reconnect(false);
        if(liveKind!=0&&liveValue>0&&lastLive>0&&now-lastLive>20000){liveValue=-1;liveStatus="Waiting for a fresh reading";changed();}
        h.postDelayed(this,1000);
    }};
    long nextRetry,lastAttempt;
    void retryLater(){nextRetry=System.currentTimeMillis()+Math.min(60000L,2000L*(1L<<Math.min(retry++,5)));state("Disconnected — will retry");}
    public void reconnect(boolean manual){
        if(!permission()){state("Nearby devices permission needed");return;}
        if(manual)prefs.edit().putBoolean("auto",true).apply();
        if(g!=null||connecting)return;
        String address=prefs.getString("ring","");
        if(address.isEmpty()){state("No saved ring — scan to connect");nextRetry=Long.MAX_VALUE;return;}
        if(adapter==null||!adapter.isEnabled()){state("Bluetooth off");nextRetry=System.currentTimeMillis()+10000;return;}
        try{connect(adapter.getRemoteDevice(address));}catch(Exception e){line("Reconnect: "+e);retryLater();}
    }
    public void scan(){
        if(!permission()||adapter==null||!adapter.isEnabled()){state("Enable Bluetooth and grant Nearby devices");return;}
        if(session!=null){state("Finish your class before changing ring");return;}
        closeGatt();stopScan();found.clear();scanning=true;long token=++scanToken;state("Scanning near you…");
        try{adapter.getBluetoothLeScanner().startScan(scanCb);h.postDelayed(()->{if(scanning&&scanToken==token){stopScan();nextRetry=System.currentTimeMillis()+60000;state(found.isEmpty()?"No R-series rings found — force stop QRing, wake ring":"Select your ring");}},15000);}catch(Exception e){scanning=false;state("Scan failed: "+e.getMessage());}
    }
    final ScanCallback scanCb=new ScanCallback(){@Override public void onScanResult(int type,ScanResult result){h.post(()->{if(!scanning)return;try{BluetoothDevice d=result.getDevice();String name=d.getName();if(name==null&&result.getScanRecord()!=null)name=result.getScanRecord().getDeviceName();if(name==null||!name.toUpperCase(Locale.ROOT).matches("R[0-9].*"))return;String key=d.getAddress();if(!found.containsKey(key)){found.put(key,name+" · "+result.getRssi()+" dBm");changed();}}catch(Exception e){line(e.toString());}});}@Override public void onScanFailed(int code){h.post(()->{scanning=false;state("Scan error "+code);});}};
    void stopScan(){scanToken++;if(scanning&&adapter!=null)try{adapter.getBluetoothLeScanner().stopScan(scanCb);}catch(Exception ignored){}scanning=false;}
    public void choose(String address){if(!found.containsKey(address))return;prefs.edit().putBoolean("auto",true).putString("ring",address).apply();nextRetry=0;connect(adapter.getRemoteDevice(address));}
    void connect(BluetoothDevice d){
        stopScan();closeGatt();connecting=true;ready=false;state("Connecting to "+d.getAddress());
        try{g=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);BluetoothGatt target=g;h.postDelayed(()->{if(target==g&&!ready){line("Connection/notification timeout");closeGatt();retryLater();}},22000);}catch(Exception e){line(e.toString());closeGatt();retryLater();}
    }
    final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt x,int s,int n){h.post(()->{if(x!=g)return;line("Connection "+s+" / "+n);if(s==0&&n==BluetoothProfile.STATE_CONNECTED){state("Discovering ring services");if(!x.discoverServices()){closeGatt();retryLater();}}else{closeGatt();retryLater();}});}
        @Override public void onServicesDiscovered(BluetoothGatt x,int s){h.post(()->{if(x!=g)return;
            if(s!=0){closeGatt();retryLater();return;}for(BluetoothGattService z:x.getServices())line("Service "+z.getUuid());
            BluetoothGattService uart=x.getService(UART),big=x.getService(BIG);
            if(uart==null){closeGatt();nextRetry=Long.MAX_VALUE;state("Unsupported ring protocol");return;}
            tx=uart.getCharacteristic(TX);BluetoothGattCharacteristic rx=uart.getCharacteristic(RX);
            btx=big==null?null:big.getCharacteristic(BTX);
            if(tx==null||!subscribe(rx)){line("Primary subscription failed");closeGatt();retryLater();}
        });}
        @Override public void onDescriptorWrite(BluetoothGatt x,BluetoothGattDescriptor d,int s){h.post(()->{
            if(x!=g)return;UUID id=d.getCharacteristic().getUuid();
            if(id.equals(RX)){if(s!=0){closeGatt();retryLater();return;}BluetoothGattService big=x.getService(BIG);if(btx!=null&&big!=null&&subscribe(big.getCharacteristic(BRX)))return;online();}
            else if(id.equals(BRX)){secondary=s==0;online();}
        });}
        @Override public void onCharacteristicChanged(BluetoothGatt x,BluetoothGattCharacteristic c,byte[] value){byte[] p=value.clone();h.post(()->{if(x==g)handle(c.getUuid(),p);});}
        @Override public void onCharacteristicChanged(BluetoothGatt x,BluetoothGattCharacteristic c){byte[] v=c.getValue();if(v!=null){byte[] p=v.clone();h.post(()->{if(x==g)handle(c.getUuid(),p);});}}
        @Override public void onCharacteristicWrite(BluetoothGatt x,BluetoothGattCharacteristic c,int s){h.post(()->{if(x!=g||!writing)return;writeToken++;writing=false;line("Write status "+s);if(s!=0){line("GATT write failed");closeGatt();retryLater();return;}h.postDelayed(()->pump(),80);});}
    };
    boolean subscribe(BluetoothGattCharacteristic c){try{if(c==null||!g.setCharacteristicNotification(c,true))return false;BluetoothGattDescriptor d=c.getDescriptor(CCCD);if(d==null)return false;d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);return g.writeDescriptor(d);}catch(Exception e){line(e.toString());return false;}}
    void online(){ready=true;connecting=false;retry=0;nextRetry=0;state("R10 connected");prefs.edit().putString("ring",g.getDevice().getAddress()).apply();queue(tx,command(3));if(session==null)queue(tx,command(0x16,1));if(session!=null&&!session.paused){beginLive(1);}else if(prefs.getInt("syncMinutes",30)>0){h.postDelayed(()->{if(ready&&session==null&&!busy()&&liveKind==0)syncAll();},1200);}}
    void queue(BluetoothGattCharacteristic c,byte[] p){if(!ready||g==null||c==null)return;writes.add(new Write(c,p));pump();}
    void pump(){
        if(writing||writes.isEmpty()||!ready||g==null)return;
        Write w=writes.remove();writing=true;long token=++writeToken;
        try{int props=w.c.getProperties();w.c.setWriteType((props&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);w.c.setValue(w.bytes);line("TX "+hex(w.bytes));if(!g.writeCharacteristic(w.c)){writing=false;line("Write rejected");closeGatt();retryLater();return;}}catch(Exception e){writing=false;line(e.toString());closeGatt();retryLater();return;}
        h.postDelayed(()->{if(writing&&token==writeToken){line("Write timeout");closeGatt();retryLater();}},5000);
    }
    void closeGatt(){
        ready=false;connecting=false;secondary=false;tx=null;btx=null;writing=false;writeToken++;writes.clear();liveToken++;liveKind=0;liveValue=-1;lastLive=0;job=null;jobs.clear();syncRunning=false;operationToken++;if(g!=null){BluetoothGatt old=g;g=null;try{old.disconnect();old.close();}catch(Exception ignored){}}if(session!=null)liveStatus="Connection lost — class timer continuing";changed();
    }
    public void disconnect(){prefs.edit().putBoolean("auto",false).apply();stopScan();closeGatt();state("Disconnected manually");}
    public boolean busy(){return syncRunning;}
    public void syncAll(){sync(0);}
    public void sync(int only){
        if(!ready){syncStatus="Connect ring first";changed();return;}
        if(busy()||session!=null||liveKind!=0){syncStatus="Finish current recording or measurement first";changed();return;}
        syncRunning=true;lastAttempt=System.currentTimeMillis();successes=failures=readCount=0;LocalDate today=LocalDate.now();
        for(int c:new int[]{0x15,0x43,0x37,0x39})if(only==0||only==c)for(int i=0;i<7;i++)jobs.add(new Job(c,i,today.minusDays(i)));
        for(int c:new int[]{0x27,0x2a,0x25})if(only==0||only==c)jobs.add(new Job(c,0,today));
        syncStatus="Sync queued";nextJob();
    }
    void nextJob(){
        if(!ready)return;
        if(!syncRunning)return;if(jobs.isEmpty()){job=null;syncRunning=false;lastSync=System.currentTimeMillis();if(successes>0)prefs.edit().putLong("lastSync",lastSync).apply();syncStatus="Finished • "+readCount+" readings • "+successes+" replies • "+failures+" failed";changed();return;}
        job=jobs.remove();startJob();
    }
    void startJob(){
        Job j=job;if(j==null)return;syncStatus="Syncing "+j.name()+" • "+(j.secondary()?"retained history":j.date)+" • "+jobs.size()+" left";changed();
        if(j.secondary()&&!secondary){finishJob(null,"Channel unavailable");return;}
        long token=++operationToken;queue(j.secondary()?btx:tx,j.request());
        h.postDelayed(()->{if(job==j&&token==operationToken){if(j.secondary()&&!j.alternate){j.alternate=true;j.reset();startJob();}else finishJob(null,"Timed out");}},j.secondary()?12000:8000);
    }
    void finishJob(List<Point> data,String error){
        Job j=job;if(j==null)return;operationToken++;
        if(error==null){successes++;readCount+=data.size();store.insert(data);String prior=capabilities.get(j.name());if(!data.isEmpty())capabilities.put(j.name(),"Imported • "+store.count(metricFor(j.cmd))+" stored");else if(prior==null||!prior.startsWith("Imported"))capabilities.put(j.name(),"Reply received • no readings");}
        else{failures++;String prior=capabilities.get(j.name());if(prior==null||!prior.startsWith("Imported"))capabilities.put(j.name(),error);line(j.name()+": "+error);}
        job=null;changed();h.postDelayed(()->{if(syncRunning&&job==null&&ready)nextJob();},500);
    }
    String metricFor(int c){switch(c){case 0x15:return "heart";case 0x43:return "steps";case 0x37:return "stress";case 0x39:return "hrv";case 0x27:return "sleep";case 0x2a:return "oxygen";default:return "temperature";}}
    void handle(UUID channel,byte[] p){
        line((channel.equals(BRX)?"BIG RX ":"RX ")+hex(p));
        if(job!=null&&((channel.equals(BRX)&&job.secondary())||(!channel.equals(BRX)&&!job.secondary()&&p.length>0&&u(p,0)==job.cmd))){
            try{Batch batch=job.feed(p);if(batch.complete)finishJob(batch.points,null);}catch(Exception e){finishJob(null,"Unrecognised reply: "+e.getMessage());}return;
        }
        if(!valid(p))return;int c=u(p,0);
        if(c==3&&u(p,1)<=100){battery=u(p,1);changed();}
        if(c==0x73&&u(p,1)==12&&u(p,2)<=100){battery=u(p,2);changed();}
        if(c==0x16&&(u(p,1)==1||u(p,1)==2)){monitorStatus="Heart logging "+(u(p,2)==1?"on • "+u(p,3)+" min":u(p,2)==2?"off":"unknown");changed();}
        if(liveKind!=0){Integer v=RingProtocol.live(p,liveKind);if(v!=null)recordValue(v);else if(c==0x69&&u(p,1)==liveKind&&u(p,2)!=0){liveStatus="Sensor waiting / error "+u(p,2);changed();}}
    }
    public void battery(){queue(tx,command(3));}
    public void readSettings(){if(ready&&!busy()&&liveKind==0){monitorStatus="Reading heart logging settings…";queue(tx,command(0x16,1));changed();}else{monitorStatus="Connect ring and finish current operation";changed();}}
    public void monitor(int interval){if(!ready||busy()||liveKind!=0||session!=null){monitorStatus="Connect ring and finish current operation";changed();return;}monitorStatus="Awaiting ring confirmation";changed();queue(tx,command(0x16,2,interval==0?2:1,interval==0?5:interval));h.postDelayed(()->readSettings(),800);}

    public void measure(int kind){if(!ready||busy()||session!=null||liveKind!=0){liveStatus="Connect ring and finish current operation";changed();return;}beginLive(kind);}
    void beginLive(int kind){if(!ready)return;liveKind=kind;liveValue=-1;lastLive=0;liveStatus="Measuring • wear ring snugly";long token=++liveToken;queue(tx,command(0x69,kind,1));schedulePoll(token);
        // Single measurements end after 90 seconds if no class is active.
        h.postDelayed(()->{if(liveToken==token&&session==null&&liveKind!=0){stopLive();if(lastLive==0)liveStatus="No valid reading returned";changed();}},90000);
    }
    void schedulePoll(long token){h.postDelayed(()->{if(token!=liveToken||liveKind==0||!ready)return;if(liveKind==1)queue(tx,command(0x1e,0x33));else queue(tx,command(0x69,liveKind,3));schedulePoll(token);},5000);}
    void recordValue(int v){long now=System.currentTimeMillis();if(now-lastLive<800)return;lastLive=now;liveValue=v;liveStatus="Live reading • "+v+(liveKind==1?" bpm":"%");String k=liveKind==1?"heart":"oxygen";capabilities.put(liveKind==1?"Live heart rate":"Live oxygen","Valid response received");
        store.insert(Collections.singletonList(new Point(k,now,v,"Ring live","On-demand reading")));
        if(session!=null&&!session.paused&&liveKind==1){store.sample(session.start,now,v);session.packets++;session.end=now;store.save(session);}changed();
    }
    public void stopLive(){if(liveKind!=0&&ready)queue(tx,command(0x6a,liveKind,0,0));liveKind=0;liveToken++;liveStatus="Measurement stopped";changed();}
    final BroadcastReceiver bridge=new BroadcastReceiver(){
        @Override public void onReceive(Context ctx,Intent i){
            if(!"com.mike.ring.CLASS_EVENT".equals(i.getAction())||!prefs.getBoolean("bridgeEnabled",false))return;
            String expected=prefs.getString("bridgeToken",""),supplied=i.getStringExtra("token");
            if(expected.isEmpty()||supplied==null||supplied.length()>128||!java.security.MessageDigest.isEqual(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8)))return;
            String event=i.getStringExtra("event"),id=i.getStringExtra("sessionId");
            if(event==null||id==null||id.isEmpty()||id.length()>100)return;
            if(event.equals("start")){
                if(session!=null)return;
                String kind=i.getStringExtra("kind"),mode=i.getStringExtra("mode"),detail=i.getStringExtra("detail");
                if(kind==null||kind.trim().isEmpty()||kind.length()>100||!Arrays.asList("Teaching","Practice","Participating").contains(mode))return;
                startClass(kind,mode,detail==null?"":detail.substring(0,Math.min(200,detail.length())));
                if(session!=null){bridgeId=id;prefs.edit().putString("activeBridgeId",id).apply();}
            }else if(session!=null&&id.equals(bridgeId)){
                switch(event){case "pause":pauseClass();break;case "resume":resumeClass();break;case "finish":finishClass();break;case "track":String label=i.getStringExtra("track");if(label!=null&&!label.trim().isEmpty())track(label.substring(0,Math.min(200,label.length())));break;}
            }
        }
    };
    public void startClass(String kind,String mode,String detail){
        if(session!=null||mode.equals("Off")){liveStatus="Choose Teaching, Practice or Participating first";changed();return;}
        if(liveKind!=0)stopLive();
        if(busy()){operationToken++;job=null;jobs.clear();syncRunning=false;syncStatus="Sync paused for class";writes.clear();}
        if(!ready)reconnect(false);
        session=new RingStore.Session();session.start=session.end=session.segment=System.currentTimeMillis();session.kind=kind;session.mode=mode;session.detail=detail;session.active=true;store.save(session);holdWake();if(ready)beginLive(1);else liveStatus="Class timer running • waiting for ring";changed();
    }
    void holdWake(){try{if(wake==null){wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"ringstudio:class");wake.setReferenceCounted(false);}if(!wake.isHeld())wake.acquire(4*60*60*1000L);}catch(Exception e){line(e.toString());}}
    void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();}
    public void pauseClass(){if(session==null||session.paused)return;session.activeMs=session.duration();session.end=System.currentTimeMillis();session.paused=true;store.save(session);stopLive();releaseWake();changed();}
    public void resumeClass(){if(session==null||!session.paused)return;session.paused=false;session.segment=System.currentTimeMillis();session.end=session.segment;store.save(session);holdWake();if(ready)beginLive(1);else liveStatus="Class timer running • waiting for ring";changed();}
    public void finishClass(){if(session==null)return;session.activeMs=session.duration();session.end=System.currentTimeMillis();session.active=false;session.paused=false;store.save(session);session=null;bridgeId="";prefs.edit().remove("activeBridgeId").apply();stopLive();releaseWake();changed();}
    public void track(String label){if(session!=null){store.marker(session.start,label);changed();}}
    @Override public void onDestroy(){stopped=true;if(bridgeRegistered)unregisterReceiver(bridge);if(session!=null)pauseClass();releaseWake();stopScan();closeGatt();h.removeCallbacksAndMessages(null);store.close();super.onDestroy();}
}
