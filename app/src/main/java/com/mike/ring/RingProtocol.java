package com.mike.ring;

import java.time.*;
import java.util.*;
import java.io.ByteArrayOutputStream;

/** Wire-level parser. No Android dependencies. Uses the date-based HR request
 * confirmed by Mike's R10 V0.6 captures. Reject incomplete or malformed data. */
public final class RingProtocol {
    public static int u(byte[] b,int i){return b[i]&255;}
    public static int le(byte[] b,int i){return u(b,i)|(u(b,i+1)<<8);}
    public static long le32(byte[] b,int i){long n=0;for(int k=0;k<4;k++)n|=(long)u(b,i+k)<<(8*k);return n;}
    public static byte[] command(int cmd,int... payload){
        if(payload.length>14)throw new IllegalArgumentException("Payload too long");
        byte[] p=new byte[16];p[0]=(byte)cmd;int sum=cmd;
        for(int i=0;i<payload.length;i++){p[i+1]=(byte)payload[i];sum+=payload[i]&255;}
        p[15]=(byte)sum;return p;
    }
    public static boolean valid(byte[] p){if(p.length!=16)return false;int sum=0;for(int i=0;i<15;i++)sum+=u(p,i);return (sum&255)==u(p,15);}
    public static long wallEpoch(LocalDate d){return d.atStartOfDay(ZoneOffset.UTC).toEpochSecond();}
    public static long time(LocalDate d,int minute){return d.atStartOfDay().plusMinutes(minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
    public static byte[] heartRequest(LocalDate d){long t=wallEpoch(d);return command(0x15,(int)t,(int)(t>>8),(int)(t>>16),(int)(t>>24));}
    public static byte[] bigRequest(int type,boolean alternate){
        // First try the all-days request already used by V0.8, then the empty request variant.
        if(!alternate)return new byte[]{(byte)0xbc,(byte)type,1,0,(byte)255,0,(byte)255};
        return new byte[]{(byte)0xbc,(byte)type,0,0,(byte)255,(byte)255};
    }
    public static int crc(byte[] a,int off,int end){int c=65535;for(int i=off;i<end;i++){c^=u(a,i);for(int j=0;j<8;j++)c=(c&1)!=0?(c>>>1)^0xa001:c>>>1;}return c;}
    public static String hex(byte[] a){StringBuilder s=new StringBuilder();for(byte b:a)s.append(String.format(Locale.ROOT,"%02X ",b&255));return s.toString().trim();}
    public static class Point {
        public final String metric,source,detail; public final long time; public final double value;
        public Point(String m,long t,double v,String src,String d){metric=m;time=t;value=v;source=src;detail=d;}
    }
    static Point p(String m,long t,double v){return new Point(m,t,v,"Ring","");}
    public static class Batch {
        public final boolean complete;public final List<Point> points;
        Batch(boolean c,List<Point> p){complete=c;points=p;}
        static Batch waiting(){return new Batch(false,Collections.emptyList());}
        static Batch done(List<Point> p){return new Batch(true,p);}
    }
    public static class Heart {
        final LocalDate day;int total,next,interval; ArrayList<Integer> values=new ArrayList<>();
        public Heart(LocalDate d){day=d;}
        public Batch feed(byte[] a){
            if(!valid(a)||u(a,0)!=0x15)throw new IllegalArgumentException("Bad HR packet");
            int idx=u(a,1);
            if(idx==255)return Batch.done(Collections.emptyList());
            if(idx==0){total=u(a,2);interval=u(a,3);next=1;values.clear();if(total<2||total>100||interval<1||interval>60||1440%interval!=0)throw new IllegalArgumentException("Invalid HR header");return Batch.waiting();}
            if(total==0||idx!=next++)throw new IllegalArgumentException("Missing/out-of-order HR packet");
            if(idx==1&&le32(a,2)!=wallEpoch(day))throw new IllegalArgumentException("HR date mismatch");
            for(int i=idx==1?6:2;i<15;i++)values.add(u(a,i));
            if(idx!=total-1)return Batch.waiting();
            int slots=1440/interval;if(values.size()<slots||values.size()>slots+12)throw new IllegalArgumentException("Incomplete HR day");
            List<Point> out=new ArrayList<>();for(int i=0;i<slots;i++){int v=values.get(i);long t=time(day,i*interval);if(v>=30&&v<=220&&t<=System.currentTimeMillis())out.add(p("heart",t,v));}
            return Batch.done(out);
        }
    }
    public static class ActivityLog {
        final LocalDate day;int total=-1,next=0;boolean header; final List<Point> out=new ArrayList<>();Set<Integer> slots=new HashSet<>();
        public ActivityLog(LocalDate d){day=d;}
        static int bcd(int b){if((b&15)>9||(b>>4)>9)throw new IllegalArgumentException("Bad BCD");return (b>>4)*10+(b&15);}
        public Batch feed(byte[] a){
            if(!valid(a)||u(a,0)!=0x43)throw new IllegalArgumentException("Bad activity packet");
            if(u(a,1)==255&&!header)return Batch.done(Collections.emptyList());
            if(u(a,1)==240&&!header){header=true;return Batch.waiting();}
            if(!header)throw new IllegalArgumentException("Activity header missing");
            LocalDate got=LocalDate.of(2000+bcd(u(a,1)),bcd(u(a,2)),bcd(u(a,3)));
            int slot=u(a,4),index=u(a,5),count=u(a,6);
            if(!got.equals(day)||slot>95||count<1||count>96||index!=next||!slots.add(slot)||(total!=-1&&total!=count))throw new IllegalArgumentException("Invalid activity index/date");
            total=count;next++;long t=time(day,slot*15);int steps=le(a,9),dist=le(a,11);
            if(t<=System.currentTimeMillis()){out.add(p("steps",t,steps));out.add(p("distance",t,dist));}
            // Calorie encoding differs among firmware versions. Preserve raw value for diagnostics only.
            return next==total?Batch.done(out):Batch.waiting();
        }
    }
    public static class IndexLog {
        final LocalDate day;final int cmd;int total,next,interval,firstOffset; final List<Point> out=new ArrayList<>();
        public IndexLog(LocalDate d,int c){day=d;cmd=c;}
        public Batch feed(byte[] a){
            if(!valid(a)||u(a,0)!=cmd)throw new IllegalArgumentException("Bad index packet");
            int idx=u(a,1); if(idx==255)return Batch.done(Collections.emptyList());
            if(idx==0){total=u(a,2);interval=u(a,3);next=1;out.clear();if(total<2||total>100||interval<1||interval>120||1440%interval!=0)throw new IllegalArgumentException("Unknown index log header");return Batch.waiting();}
            if(total==0||idx!=next++)throw new IllegalArgumentException("Index packet missing");
            // Protocol describes a slot offset in the first packet, and for stress in every packet.
            if(idx==1)firstOffset=u(a,2);int offset=idx==1||cmd==0x37?u(a,2):firstOffset+(idx-1)*13-1;
            int start=idx==1||cmd==0x37?3:2;
            for(int i=start;i<15;i++){int slot=offset+i-start,v=u(a,i);if(slot*interval>=1440){if(v!=0&&v!=255)throw new IllegalArgumentException("Index slot outside day");continue;}long ts=time(day,slot*interval);if(v!=0&&v!=255&&v<=100&&ts<=System.currentTimeMillis())out.add(p(cmd==0x39?"hrv":"stress",ts,v));}
            return idx==total-1?Batch.done(out):Batch.waiting();
        }
    }
    public static class Big {
        final int kind; final LocalDate today;ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        public Big(int k,LocalDate d){kind=k;today=d;}
        public Batch feed(byte[] part){
            buffer.write(part,0,part.length);byte[] a=buffer.toByteArray();if(a.length<6)return Batch.waiting();
            if(u(a,0)!=188||u(a,1)!=kind)throw new IllegalArgumentException("Unexpected big-data header");
            int n=le(a,2);if(n>24000)throw new IllegalArgumentException("Oversize frame");if(a.length<6+n)return Batch.waiting();
            if(a.length!=6+n||crc(a,6,6+n)!=le(a,4))throw new IllegalArgumentException("Big data checksum/length mismatch");
            byte[] payload=Arrays.copyOfRange(a,6,6+n);
            return Batch.done(kind==0x27?sleep(payload,today):kind==0x2a?oxygen(payload,today):temperature(payload,today));
        }
    }
    public static List<Point> sleep(byte[] a,LocalDate today){
        List<Point> out=new ArrayList<>();if(a.length==0)return out;int count=u(a,0),p=1;if(count>14)throw new IllegalArgumentException("Unknown sleep header");
        for(int d=0;d<count;d++){
            if(p+6>a.length)throw new IllegalArgumentException("Short sleep record");
            int offset=u(a,p),n=u(a,p+1),end=p+2+n;if(offset>14||n<4||end>a.length||(n-4)%2!=0)throw new IllegalArgumentException("Bad sleep length");
            LocalDate date=today.minusDays(offset);int start=(short)le(a,p+2),finish=(short)le(a,p+4);
            if(start>=0&&finish>=0&&start>finish)start-=1440;
            if(start< -1440||start>=1440||finish<0||finish>2880||finish<=start||finish-start>1440)throw new IllegalArgumentException("Bad sleep clock");
            int[] total=new int[6];StringBuilder timeline=new StringBuilder();int elapsed=0;
            for(int j=p+6;j<end;j+=2){int stage=u(a,j),minutes=u(a,j+1);if(stage>5)throw new IllegalArgumentException("Unknown stage");total[stage]+=minutes;elapsed+=minutes;timeline.append(stage).append(':').append(minutes).append(';');}
            if(elapsed>1440||Math.abs(elapsed-(finish-start))>120)throw new IllegalArgumentException("Inconsistent sleep duration");
            long ts=time(date,finish);if(ts<=System.currentTimeMillis()+300000L&&elapsed>0){int actual=total[2]+total[3]+total[4];out.add(new Point("sleep",ts,actual,"Ring",start+","+finish+","+timeline));out.add(p("recorded",ts,finish-start));out.add(p("light",ts,total[2]));out.add(p("deep",ts,total[3]));out.add(p("rem",ts,total[4]));out.add(p("awake",ts,total[5]));}
            p=end;
        }
        if(p!=a.length)throw new IllegalArgumentException("Trailing sleep bytes");return out;
    }
    public static List<Point> oxygen(byte[] a,LocalDate today){
        List<Point> out=new ArrayList<>();if(a.length==0)return out;
        int stride,slots,start=0;if(a.length%49==0){stride=49;slots=24;}else if(a.length%97==0){stride=97;slots=48;}else if((a.length-1)%49==0){stride=49;slots=24;start=1;}else throw new IllegalArgumentException("Unknown oxygen layout");
        for(int p=start;p<a.length;p+=stride){int d=u(a,p);if(d>14)throw new IllegalArgumentException("Invalid oxygen day");for(int i=0;i<slots;i++){int x=u(a,p+1+i*2),y=u(a,p+2+i*2);if(x==0&&y==0)continue;int lo=Math.min(x,y),hi=Math.max(x,y);if(lo<50||hi>100)throw new IllegalArgumentException("Invalid oxygen range");long ts=time(today.minusDays(d),i*(1440/slots));if(ts<=System.currentTimeMillis()){out.add(p("oxygen",ts,lo));out.add(p("oxygen_max",ts,hi));}}}
        return out;
    }
    public static List<Point> temperature(byte[] a,LocalDate today){
        List<Point> out=new ArrayList<>();if(a.length==0)return out;if(a.length%97!=0)throw new IllegalArgumentException("Unknown temperature layout");
        for(int p=0;p<a.length;p+=97){int d=u(a,p);if(d>14)throw new IllegalArgumentException("Invalid temperature day");for(int i=0;i<48;i++){int raw=le(a,p+1+i*2);if(raw==0||raw==65535)continue;double temp=raw/100.0;if(temp<15||temp>45)throw new IllegalArgumentException("Temperature scale unrecognised");long ts=time(today.minusDays(d),i*30);if(ts<=System.currentTimeMillis())out.add(p("temperature",ts,temp));}}return out;
    }
    public static Integer live(byte[] a,int kind){
        if(!valid(a))return null;int value;if(u(a,0)==0x69&&u(a,1)==kind&&u(a,2)==0)value=u(a,3);else if(u(a,0)==0x1e&&kind==1)value=u(a,1);else return null;
        if(kind==1&&value>=30&&value<=220)return value;if(kind==3&&value>=50&&value<=100)return value;return null;
    }
}
