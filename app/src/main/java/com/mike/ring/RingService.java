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
    final Map<String,ScanDevice> candidates=new LinkedHashMap<>();
    final Map<String,String> capabilities=new LinkedHashMap<>();
    final Set<String> rejected=new HashSet<>();
    String pendingAddress=""; boolean scanEverything,pendingDirect; int discoveryRetries,pendingAttempts,connectionType=-1; BluetoothDevice pendingScanDevice;
    static class ScanDevice {
        String name,address; int rssi; boolean hint,named,fee9; BluetoothDevice device; String knownFrom="";
        ScanDevice(String n,String a,int r,boolean h,boolean known,boolean f){name=n;address=a;rssi=r;hint=h;named=known;fee9=f;}
        String label(boolean verified,boolean rejected){
            return name+" · "+RingDiscovery.lastAddress(address)+(rssi==-127?" · "+knownFrom:" · "+rssi+" dBm")+"\n"+
                (rejected?"Unsupported services":verified?"Previously verified ring":hint?"Ring service advertised":named?"Ring-like name — verify on connect":fee9?"Other BLE service (FEE9)":"Unverified Bluetooth device");
        }
    }
    Map<String,String> found(){
        String saved=prefs.getString("verifiedRing","");
        List<ScanDevice> sorted=new ArrayList<>(candidates.values());
        sorted.sort((a,b)->{int pa=RingDiscovery.priority(a.address.equals(saved),a.hint,a.named,rejected.contains(a.address)),pb=RingDiscovery.priority(b.address.equals(saved),b.hint,b.named,rejected.contains(b.address));return pa==pb?Integer.compare(b.rssi,a.rssi):Integer.compare(pb,pa);});
        Map<String,String> result=new LinkedHashMap<>();
        for(ScanDevice d:sorted)result.put(d.address,d.label(d.address.equals(saved)&&!rejected.contains(d.address),rejected.contains(d.address)));
        return result;
    }
    final StringBuilder log=new StringBuilder();
    RingStore.Session session; int completedRevision; ClassHeartStream classHeart; long lastPulseElapsed; boolean classStartPending; PowerManager.WakeLock wake; String bridgeId=""; boolean bridgeRegistered;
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
        if(prefs.getBoolean("auto",true)&&g==null&&!scanning&&System.currentTimeMillis()>=nextRetry)reconnect(false);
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
        if(session!=null&&!session.paused){session.end=now;store.save(session);if(wake==null||!wake.isHeld())holdWake();}
        int minutes=prefs.getInt("syncMinutes",30);
        if(ready&&session==null&&liveKind==0&&!busy()&&minutes>0&&now-lastSync>=minutes*60000L&&now-lastAttempt>60000L)syncAll();
        if(g==null&&!connecting&&!scanning&&(!pendingAddress.isEmpty()||prefs.getBoolean("auto",true))&&now>=nextRetry)reconnect(false);
        if(liveKind!=0&&liveValue>0&&lastPulseElapsed>0&&SystemClock.elapsedRealtime()-lastPulseElapsed>ClassHeartStream.STALE_MS){liveValue=-1;liveStatus="Waiting for a fresh reading";changed();}
        if(ready&&session!=null&&!session.paused){
            if(classHeart==null&&!classStartPending&&liveKind==0)startClassStream(0,0);
            else if(classHeart!=null&&liveKind==1&&!writing&&writes.isEmpty())checkClassStream();
        }
        h.postDelayed(this,1000);
    }};
    long nextRetry,lastAttempt;
    void retryLater(){
        if(!pendingAddress.isEmpty()&&++pendingAttempts>2){
            boolean direct=pendingDirect;pendingAddress="";pendingDirect=false;pendingScanDevice=null;nextRetry=Long.MAX_VALUE;
            state(direct?"Could not reach entered address — force-stop QRing, toggle Bluetooth and retry":"Could not verify device — scan again");return;
        }
        nextRetry=System.currentTimeMillis()+Math.min(60000L,2000L*(1L<<Math.min(retry++,5)));
        state("Disconnected — will retry");
    }
    public void reconnect(boolean manual){
        if(!permission()){state("Nearby devices permission needed");return;}
        if(manual){prefs.edit().putBoolean("auto",true).apply();nextRetry=0;}
        if(g!=null||connecting||scanning)return;
        String address=pendingAddress.isEmpty()?prefs.getString("ring",""):pendingAddress;
        if(address.isEmpty()){state("No saved ring — scan or enter Bluetooth address");nextRetry=Long.MAX_VALUE;return;}
        if(adapter==null||!adapter.isEnabled()){state("Bluetooth off");nextRetry=System.currentTimeMillis()+10000;return;}
        try{connectAddress(address);}catch(Exception e){line("Reconnect: "+e);retryLater();}
    }
    /** Direct address connection does not need the ring to be present in scan results. */
    private void connectAddress(String address){
        int type=pendingAddress.isEmpty()?prefs.getInt("ringAddressType",-1):pendingDirect?RingDiscovery.directType(pendingAttempts,Build.VERSION.SDK_INT>=33):-1;
        BluetoothDevice target;
        if(!pendingAddress.isEmpty()&&!pendingDirect&&pendingScanDevice!=null&&address.equals(pendingScanDevice.getAddress())){
            target=pendingScanDevice;
        }else if(Build.VERSION.SDK_INT>=33&&(type==0||type==1)){
            target=adapter.getRemoteLeDevice(address,type==0?BluetoothDevice.ADDRESS_TYPE_PUBLIC:BluetoothDevice.ADDRESS_TYPE_RANDOM);
        }else{
            type=-1;target=adapter.getRemoteDevice(address);
        }
        connectionType=type;
        line("Address mode "+(type==0?"public":type==1?"random":"Android default")+(pendingDirect?" • direct attempt "+(pendingAttempts+1)+"/3":""));
        connect(target);
    }
    public void connectDirect(String raw){
        String address=RingDiscovery.normalizeAddress(raw);
        if(address==null){state("Invalid Bluetooth address");return;}
        if(!permission()||adapter==null||!adapter.isEnabled()){state("Enable Bluetooth and grant Nearby devices");return;}
        if(session!=null){state("Finish your class before changing ring");return;}
        stopScan();closeGatt();pendingAddress=address;pendingDirect=true;pendingScanDevice=null;
        pendingAttempts=0;retry=0;nextRetry=0;rejected.remove(address);
        // Remember the user's input for convenience, not as a verified ring.
        prefs.edit().putString("lastManualAddress",address).apply();
        try{connectAddress(address);}catch(Exception e){line("Direct connection: "+e);retryLater();}
    }
    public void scan(){scan(false);}
    public void scanAll(){scan(true);}
    private void scan(boolean all){
        if(!permission()||adapter==null||!adapter.isEnabled()){state("Enable Bluetooth and grant Nearby devices");return;}
        if(session!=null){state("Finish your class before changing ring");return;}
        pendingAddress="";pendingDirect=false;pendingScanDevice=null;nextRetry=Long.MAX_VALUE;
        closeGatt();stopScan();candidates.clear();rejected.clear();scanEverything=all;scanning=true;long token=++scanToken;
        state(all?"Scanning all Bluetooth devices…":"Scanning for compatible rings…");
        // A device already connected to another app may not advertise. Also show ring-like
        // devices known to the Android Bluetooth stack, without sending any commands.
        try{
            for(BluetoothDevice d:getSystemService(BluetoothManager.class).getConnectedDevices(BluetoothProfile.GATT))addKnown(d,"Android connected");
            for(BluetoothDevice d:adapter.getBondedDevices())addKnown(d,"Android paired");
        }catch(Exception e){line("Known devices: "+e.getMessage());}
        try{
            BluetoothLeScanner scanner=adapter.getBluetoothLeScanner();
            if(scanner==null)throw new IllegalStateException("Bluetooth scanner unavailable");
            scanner.startScan(Collections.emptyList(),new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCb);
            h.postDelayed(()->{if(scanning&&scanToken==token){stopScan();state(candidates.isEmpty()?"No candidates — try Connect by Bluetooth address":"Select your ring by name and address");}},20000);
        }catch(Exception e){scanning=false;state("Scan failed: "+e.getMessage());}
    }
    void addKnown(BluetoothDevice d,String from){
        String name=d.getName(),address=d.getAddress();
        boolean named=RingDiscovery.ringName(name),saved=address.equals(prefs.getString("ring","")),entered=address.equals(prefs.getString("lastManualAddress",""));
        if(!named&&!saved&&!entered)return;
        if(candidates.containsKey(address))return;
        ScanDevice sd=new ScanDevice(name==null||name.trim().isEmpty()?"Known ring address":name,address,-127,false,named,false);
        sd.device=d;sd.knownFrom=from;candidates.put(address,sd);
        line("Known "+sd.name+" / "+RingDiscovery.lastAddress(address)+" "+from);changed();
    }
    final ScanCallback scanCb=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult result){h.post(()->{
            if(!scanning)return;
            try{
                BluetoothDevice d=result.getDevice();ScanRecord record=result.getScanRecord();
                String name=record==null?null:record.getDeviceName();
                if(name==null||name.trim().isEmpty())name=d.getName();
                String address=d.getAddress();List<UUID> services=new ArrayList<>();
                if(record!=null){
                    List<ParcelUuid> advertised=record.getServiceUuids();if(advertised!=null)for(ParcelUuid u:advertised)services.add(u.getUuid());
                    Map<ParcelUuid,byte[]> serviceData=record.getServiceData();if(serviceData!=null)for(ParcelUuid u:serviceData.keySet())services.add(u.getUuid());
                }
                boolean saved=address.equals(prefs.getString("ring","")),hint=RingDiscovery.protocolHint(services),named=RingDiscovery.ringName(name),fee9=services.contains(RingDiscovery.FEE9);
                ScanDevice previous=candidates.get(address);
                if(previous==null&&!RingDiscovery.candidate(name,services,saved||address.equals(prefs.getString("lastManualAddress","")),scanEverything))return;
                // Scan responses can arrive separately: keep already observed names and service hints.
                if(previous!=null){hint|=previous.hint;named|=previous.named;fee9|=previous.fee9;if(name==null||name.trim().isEmpty())name=previous.name;}
                if(name==null||name.trim().isEmpty())name="Unnamed device";
                if(previous==null){line("Candidate "+name+" / "+RingDiscovery.lastAddress(address)+" "+result.getRssi()+" dBm services="+services);}
                if(previous==null||!name.equals(previous.name)||hint!=previous.hint||named!=previous.named||fee9!=previous.fee9||Math.abs(result.getRssi()-previous.rssi)>=6){
                    if(candidates.size()>=100&&previous==null)return;
                    ScanDevice sd=new ScanDevice(name,address,result.getRssi(),hint,named,fee9);sd.device=d;candidates.put(address,sd);changed();
                }
            }catch(Exception e){line("Scan: "+e.getMessage());}
        });}
        @Override public void onScanFailed(int code){h.post(()->{scanning=false;state("Scan error "+code);});}
    };
    void stopScan(){scanToken++;if(scanning&&adapter!=null)try{adapter.getBluetoothLeScanner().stopScan(scanCb);}catch(Exception ignored){}scanning=false;}
    public void choose(String address){
        if(!candidates.containsKey(address))return;
        if(rejected.contains(address)){state("That device lacks the ring protocol. Choose another candidate");return;}
        if(session!=null){state("Finish your class before changing ring");return;}
        pendingAddress=address;pendingDirect=false;pendingScanDevice=candidates.get(address).device;pendingAttempts=0;retry=0;nextRetry=0;
        // Do not overwrite the saved ring until UART and notification setup have been verified.
        try{connectAddress(address);}catch(Exception e){line("Pairing: "+e.getMessage());retryLater();}
    }
    public void forget(){
        if(session!=null){state("Finish your class first");return;}
        pendingAddress="";pendingDirect=false;pendingScanDevice=null;nextRetry=Long.MAX_VALUE;
        prefs.edit().remove("ring").remove("verifiedRing").remove("ringAddressType").putBoolean("auto",false).apply();
        stopScan();closeGatt();state("Saved device forgotten — readings retained. Scan or enter its address.");
    }
    void connect(BluetoothDevice d){
        stopScan();closeGatt();connecting=true;ready=false;discoveryRetries=0;
        String name=d.getName();if(name==null)name="Device";
        line("Connect "+name+" / "+RingDiscovery.lastAddress(d.getAddress()));
        state("Connecting to "+name+" · "+RingDiscovery.lastAddress(d.getAddress())+(pendingDirect?" ("+(pendingAttempts+1)+"/3)":""));
        try{
            g=d.connectGatt(this,false,callback,BluetoothDevice.TRANSPORT_LE);
            if(g==null)throw new IllegalStateException("No GATT connection");
            BluetoothGatt target=g;h.postDelayed(()->{if(target==g&&!ready){line("Connection/notification timeout");closeGatt();retryLater();}},28000);
        }catch(Exception e){line(e.toString());closeGatt();retryLater();}
    }
    void rejectDevice(BluetoothGatt x,String reason){
        String address=x.getDevice().getAddress();rejected.add(address);
        if(address.equals(prefs.getString("ring","")))prefs.edit().remove("ring").remove("verifiedRing").remove("ringAddressType").putBoolean("auto",false).apply();
        pendingAddress="";pendingDirect=false;pendingScanDevice=null;nextRetry=Long.MAX_VALUE;
        line("Rejected "+RingDiscovery.lastAddress(address)+": "+reason);
        closeGatt();state("Device lacks ring protocol — scan again");
    }
    final BluetoothGattCallback callback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt x,int s,int n){h.post(()->{if(x!=g)return;line("Connection "+s+" / "+n);if(s==0&&n==BluetoothProfile.STATE_CONNECTED){state("Discovering ring services");if(!x.discoverServices()){closeGatt();retryLater();}}else{closeGatt();retryLater();}});}
        @Override public void onServicesDiscovered(BluetoothGatt x,int s){h.post(()->{if(x!=g)return;
            if(s!=0){closeGatt();retryLater();return;}
            for(BluetoothGattService z:x.getServices()){
                line("Service "+z.getUuid());
                for(BluetoothGattCharacteristic c:z.getCharacteristics())line("  "+c.getUuid()+" properties="+c.getProperties());
            }
            BluetoothGattService uart=x.getService(UART),big=x.getService(BIG);
            if(uart==null){
                if(discoveryRetries++==0){
                    state("Checking device services again…");
                    h.postDelayed(()->{if(x==g&&!ready&&!x.discoverServices())rejectDevice(x,"UART service missing");},800);
                }else rejectDevice(x,"UART service missing");
                return;
            }
            tx=uart.getCharacteristic(TX);BluetoothGattCharacteristic rx=uart.getCharacteristic(RX);
            btx=big==null?null:big.getCharacteristic(BTX);
            if(tx==null||rx==null||(tx.getProperties()&(BluetoothGattCharacteristic.PROPERTY_WRITE|BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE))==0||(rx.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0){
                rejectDevice(x,"Required UART characteristics missing or not writable/notifiable");return;
            }
            if(!subscribe(rx)){line("Primary subscription failed");closeGatt();retryLater();}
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
    void online(){ready=true;connecting=false;retry=0;nextRetry=0;
        if(Build.VERSION.SDK_INT>=35){int detected=g.getDevice().getAddressType();if(detected==BluetoothDevice.ADDRESS_TYPE_PUBLIC)connectionType=0;else if(detected==BluetoothDevice.ADDRESS_TYPE_RANDOM)connectionType=1;}
        String name=g.getDevice().getName();if(name==null||name.trim().isEmpty())name="Ring";prefs.edit().putString("ring",g.getDevice().getAddress()).putString("verifiedRing",g.getDevice().getAddress()).putInt("ringAddressType",connectionType).putBoolean("auto",true).apply();pendingAddress="";pendingDirect=false;pendingScanDevice=null;pendingAttempts=0;state(name+" connected");queue(tx,command(3));if(session==null)queue(tx,command(0x16,1));if(session!=null&&!session.paused){startClassStream(0,0);}else if(prefs.getInt("syncMinutes",30)>0){h.postDelayed(()->{if(ready&&session==null&&!busy()&&liveKind==0)syncAll();},1200);}}
    void queue(BluetoothGattCharacteristic c,byte[] p){if(!ready||g==null||c==null)return;writes.add(new Write(c,p));pump();}
    void pump(){
        if(writing||writes.isEmpty()||!ready||g==null)return;
        Write w=writes.remove();writing=true;long token=++writeToken;
        try{int props=w.c.getProperties();w.c.setWriteType((props&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);w.c.setValue(w.bytes);line("TX "+hex(w.bytes));if(!g.writeCharacteristic(w.c)){writing=false;line("Write rejected");closeGatt();retryLater();return;}}catch(Exception e){writing=false;line(e.toString());closeGatt();retryLater();return;}
        h.postDelayed(()->{if(writing&&token==writeToken){line("Write timeout");closeGatt();retryLater();}},5000);
    }
    void closeGatt(){
        ready=false;connecting=false;secondary=false;tx=null;btx=null;writing=false;writeToken++;writes.clear();liveToken++;classHeart=null;classStartPending=false;liveKind=0;liveValue=-1;lastLive=0;lastPulseElapsed=0;job=null;jobs.clear();syncRunning=false;operationToken++;if(g!=null){BluetoothGatt old=g;g=null;try{old.disconnect();old.close();}catch(Exception ignored){}}if(session!=null)liveStatus="Connection lost — class timer continuing";changed();
    }
    public void disconnect(){pendingAddress="";pendingDirect=false;pendingScanDevice=null;nextRetry=Long.MAX_VALUE;prefs.edit().putBoolean("auto",false).apply();stopScan();closeGatt();state("Disconnected manually");}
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
        if(channel.equals(RX)&&liveKind!=0){
            Integer v=classHeart==null?RingProtocol.live(p,liveKind):classHeart.decode(p);
            if(v!=null)recordValue(v);
            else if(c==0x69&&u(p,1)==(classHeart==null?liveKind:classHeart.sensor())&&u(p,2)!=0){liveStatus="Sensor waiting / error "+u(p,2);changed();}
        }
    }
    public void battery(){queue(tx,command(3));}
    public void readSettings(){if(ready&&!busy()&&liveKind==0&&session==null){monitorStatus="Reading heart logging settings…";queue(tx,command(0x16,1));changed();}else{monitorStatus="Connect ring and finish current operation";changed();}}
    public void monitor(int interval){if(!ready||busy()||liveKind!=0||session!=null){monitorStatus="Connect ring and finish current operation";changed();return;}monitorStatus="Awaiting ring confirmation";changed();queue(tx,command(0x16,2,interval==0?2:1,interval==0?5:interval));h.postDelayed(()->readSettings(),800);}

    public void measure(int kind){if(!ready||busy()||session!=null||liveKind!=0){liveStatus="Connect ring and finish current operation";changed();return;}beginLive(kind);}
    void beginLive(int kind){
        if(!ready||session!=null)return;
        liveKind=kind;liveValue=-1;lastLive=0;lastPulseElapsed=0;liveStatus="Measuring • wear ring snugly";
        long token=++liveToken;queue(tx,command(0x69,kind,1));schedulePoll(token);
        // Only the standalone measurement has a 90-second limit.
        h.postDelayed(()->{if(liveToken==token&&session==null&&liveKind!=0){
            boolean hadReading=lastLive!=0;stopLive();if(!hadReading)liveStatus="No valid reading returned";changed();
        }},90000);changed();
    }
    void schedulePoll(long token){
        h.postDelayed(()->{if(token!=liveToken||liveKind==0||!ready||session!=null)return;
            if(!writing&&writes.isEmpty()){
                if(liveKind==1)queue(tx,command(0x1e,0x33));else queue(tx,command(0x69,liveKind,3));
            }
            schedulePoll(token);
        },5000);
    }
    void startClassStream(int mode,long delay){
        if(!ready||session==null||session.paused||classStartPending||classHeart!=null)return;
        final RingStore.Session owner=session;final long token=++liveToken;classStartPending=true;
        liveStatus=mode==0?"Starting continuous HR • waiting for pulse":"Retrying continuous HR • waiting for pulse";changed();
        h.postDelayed(()->{
            if(token!=liveToken)return;
            classStartPending=false;
            if(!ready||session!=owner||owner.paused)return;
            liveKind=1;liveValue=-1;lastLive=0;lastPulseElapsed=0;
            classHeart=new ClassHeartStream(mode,SystemClock.elapsedRealtime());
            line("CLASS HR start selector="+classHeart.sensor()+" variant="+mode);
            queue(tx,classHeart.startPacket());changed();
        },delay);
    }
    void checkClassStream(){
        ClassHeartStream stream=classHeart;
        if(stream==null||session==null||session.paused||!ready)return;
        ClassHeartStream.Action action=stream.next(SystemClock.elapsedRealtime());
        if(action==ClassHeartStream.Action.NONE)return;
        if(action==ClassHeartStream.Action.RESTART){
            int mode=stream.nextMode();line("CLASS HR no valid samples — switching variant");
            stopLive();
            if(ready)startClassStream(mode,1500);
        }else{
            queue(tx,stream.packet(action));
            if(action!=ClassHeartStream.Action.REALTIME_POLL){liveStatus="Refreshing HR stream • waiting for pulse";changed();}
        }
    }
    void recordValue(int v){
        long now=System.currentTimeMillis(),elapsed=SystemClock.elapsedRealtime();
        if(lastPulseElapsed>0&&elapsed-lastPulseElapsed<800)return;
        if(session!=null&&(session.paused||classHeart==null||liveKind!=1))return;
        lastLive=now;lastPulseElapsed=elapsed;liveValue=v;liveStatus="Live reading • "+v+(liveKind==1?" bpm":"%");String k=liveKind==1?"heart":"oxygen";
        capabilities.put(liveKind==1?"Live heart rate":"Live oxygen","Valid response received");
        if(classHeart!=null)classHeart.pulse(elapsed);
        store.insert(Collections.singletonList(new Point(k,now,v,"Ring live",session==null?"On-demand reading":"Class recording")));
        if(session!=null&&!session.paused&&classHeart!=null){store.sample(session.start,now,v);session.packets++;session.end=now;store.save(session);}changed();
    }
    public void stopLive(){
        // Cancel scheduled starts and polls before queuing stop. Discard pending
        // measurement commands, but preserve unrelated battery/history writes.
        int kind=liveKind;ClassHeartStream stream=classHeart;
        liveKind=0;liveToken++;classHeart=null;classStartPending=false;liveValue=-1;lastLive=0;lastPulseElapsed=0;
        writes.removeIf(w->w.c==tx&&w.bytes.length==16&&(u(w.bytes,0)==0x69||u(w.bytes,0)==0x1e));
        if(kind!=0&&ready)queue(tx,stream==null?command(0x6a,kind,0,0):stream.stopPacket());
        liveStatus="Measurement stopped";changed();
    }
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
        boolean stoppingSpot=liveKind!=0;
        if(stoppingSpot)stopLive();
        if(busy()){operationToken++;job=null;jobs.clear();syncRunning=false;syncStatus="Sync paused for class";writes.clear();}
        session=new RingStore.Session();session.start=session.end=session.segment=System.currentTimeMillis();session.kind=kind;session.mode=mode;session.detail=detail;session.active=true;store.save(session);holdWake();
        if(ready)startClassStream(0,stoppingSpot?1500:0);else{liveStatus="Class timer running • waiting for ring";reconnect(true);}changed();
    }
    void holdWake(){try{if(wake==null){wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"ringstudio:class");wake.setReferenceCounted(false);}if(!wake.isHeld())wake.acquire(4*60*60*1000L);}catch(Exception e){line(e.toString());}}
    void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();}
    public void pauseClass(){if(session==null||session.paused)return;session.activeMs=session.duration();session.end=System.currentTimeMillis();session.paused=true;store.save(session);stopLive();releaseWake();changed();}
    public void resumeClass(){if(session==null||!session.paused)return;session.paused=false;session.segment=System.currentTimeMillis();session.end=session.segment;store.save(session);holdWake();if(ready)startClassStream(0,1500);else{liveStatus="Class timer running • waiting for ring";reconnect(true);}changed();}
    public void finishClass(){if(session==null)return;session.activeMs=session.duration();session.end=System.currentTimeMillis();session.active=false;session.paused=false;store.save(session);completedRevision++;session=null;bridgeId="";prefs.edit().remove("activeBridgeId").apply();stopLive();releaseWake();changed();}
    public void track(String label){if(session!=null){store.marker(session.start,label);changed();}}
    @Override public void onDestroy(){stopped=true;if(bridgeRegistered)unregisterReceiver(bridge);if(session!=null)pauseClass();releaseWake();stopScan();closeGatt();h.removeCallbacksAndMessages(null);store.close();super.onDestroy();}
}
