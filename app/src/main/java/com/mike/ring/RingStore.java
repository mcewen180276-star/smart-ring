package com.mike.ring;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

public final class RingStore extends SQLiteOpenHelper {
    final Context ctx; final SharedPreferences prefs;
    public RingStore(Context c){super(c.getApplicationContext(),"ring_studio.db",null,1);ctx=c.getApplicationContext();prefs=ctx.getSharedPreferences("MainActivity",0);getWritableDatabase();migrate();}
    @Override public void onCreate(SQLiteDatabase d){
        d.execSQL("CREATE TABLE points(metric TEXT NOT NULL,ts INTEGER NOT NULL,value REAL NOT NULL,source TEXT NOT NULL,detail TEXT NOT NULL,PRIMARY KEY(metric,ts,source))");
        d.execSQL("CREATE INDEX point_time ON points(ts)");
        d.execSQL("CREATE TABLE sessions(start INTEGER PRIMARY KEY,end INTEGER NOT NULL,kind TEXT NOT NULL,mode TEXT NOT NULL,detail TEXT NOT NULL,active INTEGER NOT NULL DEFAULT 0,paused INTEGER NOT NULL DEFAULT 0,active_ms INTEGER NOT NULL DEFAULT 0,segment INTEGER NOT NULL DEFAULT 0,packets INTEGER NOT NULL DEFAULT 0)");
        d.execSQL("CREATE TABLE samples(session INTEGER NOT NULL,ts INTEGER NOT NULL,bpm INTEGER NOT NULL,PRIMARY KEY(session,ts))");
        d.execSQL("CREATE TABLE markers(session INTEGER NOT NULL,ts INTEGER NOT NULL,label TEXT NOT NULL,PRIMARY KEY(session,ts,label))");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int now){}
    void migrate(){
        if(prefs.getBoolean("v1_migrated",false))return;
        // V0.x uses Activity.getPreferences(), which is MainActivity.xml.
        SQLiteDatabase d=getWritableDatabase();d.beginTransaction();
        try{
            File hr=new File(ctx.getFilesDir(),"heart_history.csv");
            if(hr.exists())try(BufferedReader r=new BufferedReader(new FileReader(hr))){String l;while((l=r.readLine())!=null){try{String[] a=l.split(",");int v=Integer.parseInt(a[1]);if(v>=30&&v<=220)put(d,new RingProtocol.Point("heart",Long.parseLong(a[0]),v,"Ring","Imported V0.9"));}catch(RuntimeException ignored){}}}
            File sessions=new File(ctx.getFilesDir(),"sessions.csv");
            if(sessions.exists())try(BufferedReader r=new BufferedReader(new FileReader(sessions))){String l;while((l=r.readLine())!=null){try{String[] a=l.split(",",5);long start=Long.parseLong(a[0]),end=Long.parseLong(a[1]);if(end<start)continue;ContentValues v=new ContentValues();v.put("start",start);v.put("end",end);v.put("mode",a[2]);v.put("packets",Integer.parseInt(a[3]));v.put("kind",a.length>4?a[4]:"Legacy session");v.put("detail","Imported from previous version");v.put("active_ms",end-start);d.insertWithOnConflict("sessions",null,v,SQLiteDatabase.CONFLICT_IGNORE);}catch(RuntimeException ignored){}}}
            d.setTransactionSuccessful();
        }catch(IOException e){return;}finally{d.endTransaction();}
        prefs.edit().putBoolean("v1_migrated",true).apply();
    }
    static void put(SQLiteDatabase d,RingProtocol.Point p){
        if(p.time<=0||!Double.isFinite(p.value))return;ContentValues cv=new ContentValues();cv.put("metric",p.metric);cv.put("ts",p.time);cv.put("value",p.value);cv.put("source",p.source);cv.put("detail",p.detail);d.insertWithOnConflict("points",null,cv,SQLiteDatabase.CONFLICT_REPLACE);
    }
    void insert(List<RingProtocol.Point> points){
        SQLiteDatabase d=getWritableDatabase();d.beginTransaction();try{for(RingProtocol.Point p:points)put(d,p);d.setTransactionSuccessful();}finally{d.endTransaction();}
    }
    List<String> sources(){List<String> result=new ArrayList<>(Arrays.asList("Ring","Ring live"));try(Cursor c=getReadableDatabase().rawQuery("SELECT DISTINCT source FROM points WHERE source LIKE 'HC: %' ORDER BY source",null)){while(c.moveToNext())result.add(c.getString(0));}return result;}
    public List<RingProtocol.Point> list(String metric,String source,long from,long to){
        List<RingProtocol.Point> out=new ArrayList<>();String where="metric=? AND ts>=? AND ts<=?";List<String> args=new ArrayList<>(Arrays.asList(metric,""+from,""+to));if(source!=null){where+=" AND source=?";args.add(source);}
        try(Cursor c=getReadableDatabase().query("points",null,where,args.toArray(new String[0]),null,null,"ts ASC")){while(c.moveToNext())out.add(new RingProtocol.Point(c.getString(0),c.getLong(1),c.getDouble(2),c.getString(3),c.getString(4)));}
        return out;
    }
    RingProtocol.Point latest(String metric,String source){
        try(Cursor c=getReadableDatabase().query("points",null,"metric=? AND source=? AND ts<=?",new String[]{metric,source,""+System.currentTimeMillis()},null,null,"ts DESC","1")){if(c.moveToFirst())return new RingProtocol.Point(metric,c.getLong(1),c.getDouble(2),source,c.getString(4));}return null;
    }
    int count(String metric){try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*) FROM points WHERE metric=?",new String[]{metric})){return c.moveToFirst()?c.getInt(0):0;}}
    public static class Session {
        long start,end,activeMs,segment;String kind,mode,detail;boolean active,paused;int packets;
        long duration(){return activeMs+(active&&!paused?Math.max(0,System.currentTimeMillis()-segment):0);}
    }
    Session session(Cursor c){Session s=new Session();s.start=c.getLong(0);s.end=c.getLong(1);s.kind=c.getString(2);s.mode=c.getString(3);s.detail=c.getString(4);s.active=c.getInt(5)!=0;s.paused=c.getInt(6)!=0;s.activeMs=c.getLong(7);s.segment=c.getLong(8);s.packets=c.getInt(9);return s;}
    List<Session> sessions(){List<Session> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM sessions ORDER BY start DESC",null)){while(c.moveToNext())out.add(session(c));}return out;}
    List<Session> completedBetween(long from,long until){
        List<Session> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM sessions WHERE active=0 AND end>=? AND end<? ORDER BY end DESC,start DESC",new String[]{""+from,""+until})){while(c.moveToNext())out.add(session(c));}
        return out;
    }
    static final class SessionSummary {
        final int count,peak;final double average;
        SessionSummary(int n,double avg,int max){count=n;average=avg;peak=max;}
    }
    SessionSummary sampleSummary(long id){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*),AVG(bpm),MAX(bpm) FROM samples WHERE session=?",new String[]{""+id})){
            if(c.moveToFirst()&&c.getInt(0)>0)return new SessionSummary(c.getInt(0),c.getDouble(1),c.getInt(2));
        }
        return new SessionSummary(0,0,0);
    }
    Session active(){try(Cursor c=getReadableDatabase().rawQuery("SELECT * FROM sessions WHERE active=1 ORDER BY start DESC LIMIT 1",null)){return c.moveToFirst()?session(c):null;}}
    void save(Session s){ContentValues v=new ContentValues();v.put("start",s.start);v.put("end",s.end);v.put("kind",s.kind);v.put("mode",s.mode);v.put("detail",s.detail);v.put("active",s.active?1:0);v.put("paused",s.paused?1:0);v.put("active_ms",s.activeMs);v.put("segment",s.segment);v.put("packets",s.packets);getWritableDatabase().insertWithOnConflict("sessions",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    void sample(long start,long ts,int bpm){ContentValues v=new ContentValues();v.put("session",start);v.put("ts",ts);v.put("bpm",bpm);getWritableDatabase().insertWithOnConflict("samples",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    List<RingProtocol.Point> samples(long id){List<RingProtocol.Point> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT ts,bpm FROM samples WHERE session=? ORDER BY ts",new String[]{""+id})){while(c.moveToNext())out.add(new RingProtocol.Point("heart",c.getLong(0),c.getInt(1),"Class",""));}return out;}
    void marker(long id,String label){ContentValues v=new ContentValues();v.put("session",id);v.put("ts",System.currentTimeMillis());v.put("label",label);getWritableDatabase().insertWithOnConflict("markers",null,v,SQLiteDatabase.CONFLICT_IGNORE);}
    List<String> markers(long id){List<String> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT ts,label FROM markers WHERE session=? ORDER BY ts",new String[]{""+id})){while(c.moveToNext())out.add(MainActivity.date(c.getLong(0),"HH:mm:ss")+" • "+c.getString(1));}return out;}
    void deleteSession(long id){SQLiteDatabase d=getWritableDatabase();d.beginTransaction();try{for(String t:new String[]{"samples","markers"})d.delete(t,"session=?",new String[]{""+id});d.delete("sessions","start=? AND active=0",new String[]{""+id});d.setTransactionSuccessful();}finally{d.endTransaction();}}
    static final String[] TABLES={"points","sessions","samples","markers"};
    static final String[][] COLS={{"metric","ts","value","source","detail"},{"start","end","kind","mode","detail","active","paused","active_ms","segment","packets"},{"session","ts","bpm"},{"session","ts","label"}};
    JSONObject backup() throws Exception {
        JSONObject j=new JSONObject();j.put("format","smart-ring-studio-1");j.put("created",System.currentTimeMillis());
        for(int t=0;t<TABLES.length;t++){JSONArray a=new JSONArray();try(Cursor c=getReadableDatabase().query(TABLES[t],COLS[t],null,null,null,null,null)){while(c.moveToNext()){JSONObject r=new JSONObject();for(int i=0;i<COLS[t].length;i++){String key=COLS[t][i];switch(c.getType(i)){case Cursor.FIELD_TYPE_INTEGER:r.put(key,c.getLong(i));break;case Cursor.FIELD_TYPE_FLOAT:r.put(key,c.getDouble(i));break;default:r.put(key,c.getString(i));}}a.put(r);}}j.put(TABLES[t],a);}
        JSONObject settings=new JSONObject();for(String k:new String[]{"theme","ring","auto","syncMinutes","repo","sleepHistory","oxygenHistory","excludeWeekend","autoUpdate","lastClass","lastMode","lastDetail"})if(prefs.contains(k))settings.put(k,prefs.getAll().get(k));j.put("settings",settings);return j;
    }
    int restore(String raw) throws Exception {
        JSONObject j=new JSONObject(raw);if(!"smart-ring-studio-1".equals(j.getString("format")))throw new IOException("Invalid backup");
        SQLiteDatabase d=getWritableDatabase();int count=0;d.beginTransaction();try{
            for(int t=0;t<TABLES.length;t++){JSONArray rows=j.getJSONArray(TABLES[t]);if(rows.length()>500000)throw new IOException("Backup too large");
                for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);ContentValues cv=new ContentValues();for(String k:COLS[t]){Object val=r.get(k);if(val instanceof Number){if(k.equals("value"))cv.put(k,((Number)val).doubleValue());else cv.put(k,((Number)val).longValue());}else if(val instanceof String)cv.put(k,(String)val);else throw new IOException("Invalid field");}if(t==1){cv.put("active",0);cv.put("paused",0);cv.put("segment",0);if(r.optInt("active")==1)cv.put("end",Math.max(r.optLong("start"),r.optLong("end")));}d.insertWithOnConflict(TABLES[t],null,cv,SQLiteDatabase.CONFLICT_IGNORE);count++;}
            }
            d.setTransactionSuccessful();
        }finally{d.endTransaction();}
        JSONObject set=j.optJSONObject("settings");if(set!=null){SharedPreferences.Editor e=prefs.edit();for(String k:new String[]{"theme","syncMinutes"})if(set.has(k))e.putInt(k,set.optInt(k));for(String k:new String[]{"auto","excludeWeekend","autoUpdate"})if(set.has(k))e.putBoolean(k,set.optBoolean(k));for(String k:new String[]{"ring","repo","sleepHistory","oxygenHistory","lastClass","lastMode","lastDetail"})if(set.has(k))e.putString(k,set.optString(k));e.apply();}return count;
    }
    int importLegacy(String raw,boolean heart) throws IOException {
        int count=0;SQLiteDatabase d=getWritableDatabase();d.beginTransaction();try{
            for(String l:raw.split("\\R")){if(l.trim().isEmpty()||l.startsWith("timestamp")||l.startsWith("start_ms"))continue;String[] a=l.split(",",5);try{if(heart){long t=Long.parseLong(a[0]);int v=Integer.parseInt(a[1]);if(v<30||v>220)throw new IOException("Invalid HR");put(d,new RingProtocol.Point("heart",t,v,"Ring","Legacy CSV"));}else{long start=Long.parseLong(a[0]),end=Long.parseLong(a[1]);if(end<start)throw new IOException("Invalid session time");ContentValues v=new ContentValues();v.put("start",start);v.put("end",end);v.put("mode",a[2]);v.put("packets",Integer.parseInt(a[3]));v.put("kind",a.length>4?a[4]:"Legacy class");v.put("detail","Legacy CSV");v.put("active_ms",end-start);d.insertWithOnConflict("sessions",null,v,SQLiteDatabase.CONFLICT_IGNORE);}count++;}catch(RuntimeException e){throw new IOException("Invalid CSV row",e);}}
            d.setTransactionSuccessful();
        }finally{d.endTransaction();}return count;
    }
}
