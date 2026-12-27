package com.mike.ring;

import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import android.os.OutcomeReceiver;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Read-only Health Connect import. Each contributing app is kept separate. */
final class HealthBridge {
    static String[] permissions(){return new String[]{"android.permission.health.READ_HEART_RATE","android.permission.health.READ_SLEEP","android.permission.health.READ_STEPS","android.permission.health.READ_OXYGEN_SATURATION"};}
    static boolean running;
    static void importRecent(MainActivity a,RingStore ignored,Consumer<String> done){
        if(running){done.accept("Health Connect import already running");return;}
        HealthConnectManager manager=a.getSystemService(HealthConnectManager.class);
        if(manager==null){done.accept("Health Connect unavailable on this device");return;}
        running=true;Context ctx=a.getApplicationContext();
        new Thread(()->{
            ExecutorService executor=Executors.newSingleThreadExecutor();int count=0,fail=0,allowed=0;
            try(RingStore db=new RingStore(ctx)){
                TimeInstantRangeFilter range=new TimeInstantRangeFilter.Builder().setStartTime(Instant.now().minus(Duration.ofDays(29))).setEndTime(Instant.now()).build();
                Class<?>[] types={HeartRateRecord.class,SleepSessionRecord.class,StepsRecord.class,OxygenSaturationRecord.class};
                for(int i=0;i<types.length;i++){
                    if(ctx.checkSelfPermission(permissions()[i])!=PackageManager.PERMISSION_GRANTED)continue;
                    allowed++;
                    try {
                        if(i==0)count+=read(manager,executor,range,HeartRateRecord.class,db);
                        else if(i==1)count+=read(manager,executor,range,SleepSessionRecord.class,db);
                        else if(i==2)count+=read(manager,executor,range,StepsRecord.class,db);
                        else count+=read(manager,executor,range,OxygenSaturationRecord.class,db);
                    }catch(Exception e){fail++;}
                }
            }catch(Exception e){fail++;}
            finally{executor.shutdownNow();}
            final String msg=allowed==0?"No Health Connect permissions granted":"Health Connect: "+count+" readings imported"+(fail>0?" • "+fail+" types unavailable":"");
            a.runOnUiThread(()->{running=false;if(!a.isDestroyed())done.accept(msg);});
        },"health-import").start();
    }
    static <T extends android.health.connect.datatypes.Record> int read(HealthConnectManager m,Executor ex,TimeInstantRangeFilter range,Class<T> type,RingStore db)throws Exception{
        long token=-1;int count=0,pages=0;
        do{
            ReadRecordsRequestUsingFilters.Builder<T> builder=new ReadRecordsRequestUsingFilters.Builder<>(type).setTimeRangeFilter(range).setPageSize(500);
            if(token!=-1)builder.setPageToken(token);
            CompletableFuture<ReadRecordsResponse<T>> future=new CompletableFuture<>();
            m.readRecords(builder.build(),ex,new OutcomeReceiver<ReadRecordsResponse<T>,HealthConnectException>(){
                public void onResult(ReadRecordsResponse<T> r){future.complete(r);}
                public void onError(HealthConnectException e){future.completeExceptionally(e);}
            });
            ReadRecordsResponse<T> response=future.get(40,TimeUnit.SECONDS);
            List<RingProtocol.Point> records=new ArrayList<>();
            for(T r:response.getRecords())convert(r,records);
            db.insert(records);count+=records.size();token=response.getNextPageToken();
            if(++pages>200)throw new IllegalStateException("Import page limit");
        }while(token!=-1);
        return count;
    }
    static void add(List<RingProtocol.Point> p,String m,long t,double v,String src){p.add(new RingProtocol.Point(m,t,v,src,"Health Connect import"));}
    static void convert(android.health.connect.datatypes.Record r,List<RingProtocol.Point> p){
        String src="HC: "+r.getMetadata().getDataOrigin().getPackageName();
        if(r instanceof HeartRateRecord){for(HeartRateRecord.HeartRateSample s:((HeartRateRecord)r).getSamples())if(s.getBeatsPerMinute()>=30&&s.getBeatsPerMinute()<=220)add(p,"heart",s.getTime().toEpochMilli(),s.getBeatsPerMinute(),src);}
        else if(r instanceof StepsRecord){StepsRecord s=(StepsRecord)r;add(p,"steps",s.getStartTime().toEpochMilli(),s.getCount(),src);}
        else if(r instanceof OxygenSaturationRecord){OxygenSaturationRecord s=(OxygenSaturationRecord)r;double v=s.getPercentage().getValue();if(v>=50&&v<=100)add(p,"oxygen",s.getTime().toEpochMilli(),v,src);}
        else if(r instanceof SleepSessionRecord){
            SleepSessionRecord s=(SleepSessionRecord)r;long ts=s.getEndTime().toEpochMilli();double recorded=Duration.between(s.getStartTime(),s.getEndTime()).toMillis()/60000.0;double actual=0,light=0,deep=0,rem=0,awake=0;boolean known=false;
            for(SleepSessionRecord.Stage stage:s.getStages()){
                double d=Duration.between(stage.getStartTime(),stage.getEndTime()).toMillis()/60000.0;
                switch(stage.getType()){
                    case 2:actual+=d;known=true;break;
                    case 4:light+=d;actual+=d;known=true;break;
                    case 5:deep+=d;actual+=d;known=true;break;
                    case 6:rem+=d;actual+=d;known=true;break;
                    case 1:case 3:case 7:awake+=d;known=true;break;
                }
            }
            add(p,"recorded",ts,recorded,src);
            if(known&&actual+awake<=recorded+1){add(p,"sleep",ts,actual,src);add(p,"light",ts,light,src);add(p,"deep",ts,deep,src);add(p,"rem",ts,rem,src);add(p,"awake",ts,awake,src);}
        }
    }
}
