package com.mike.ring;
import java.time.*;
import java.util.*;
import static com.mike.ring.RingProtocol.*;

public class ProtocolTest {
    static int passed;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);passed++;}
    static byte[] hexBytes(String s){String[] a=s.split(" ");byte[] out=new byte[a.length];for(int i=0;i<a.length;i++)out[i]=(byte)Integer.parseInt(a[i],16);return out;}
    static byte[] packet(int c,int idx,int[] values){int[] payload=new int[values.length+1];payload[0]=idx;System.arraycopy(values,0,payload,1,values.length);return command(c,payload);}
    static byte[] frame(int c,byte[] payload){byte[] a=new byte[6+payload.length];a[0]=(byte)188;a[1]=(byte)c;a[2]=(byte)payload.length;a[3]=(byte)(payload.length>>8);System.arraycopy(payload,0,a,6,payload.length);int sum=crc(a,6,a.length);a[4]=(byte)sum;a[5]=(byte)(sum>>8);return a;}
    static void rejects(Runnable r,String label){try{r.run();throw new AssertionError("Accepted "+label);}catch(IllegalArgumentException expected){passed++;}}
    public static void main(String[] args){
        LocalDate capture=Instant.ofEpochSecond(0x6b208300L).atOffset(ZoneOffset.UTC).toLocalDate();
        // The actual R10 header and first response Mike supplied.
        byte[] header=hexBytes("15 00 18 05 00 00 00 00 00 00 00 00 00 00 00 32");
        byte[] first=hexBytes("15 01 00 83 20 6B 39 3B 3B 3D 3A 3C 3E 3C 3B 3B");
        check(valid(header)&&valid(first),"R10 fixture checksums");
        check(le32(heartRequest(capture),1)==wallEpoch(capture),"date request");
        Heart h=new Heart(capture);check(!h.feed(header).complete,"HR header");check(!h.feed(first).complete,"HR start");Batch end=null;
        for(int i=2;i<24;i++){int[] v=new int[13];Arrays.fill(v,65);if(i==2)v[0]=0;end=h.feed(packet(0x15,i,v));}
        check(end.complete&&end.points.size()==287,"288 slots minus missing slot");
        check(end.points.get(0).value==57&&end.points.get(0).time==time(capture,0),"first R10 sample");
        Heart bad=new Heart(capture);bad.feed(header);rejects(()->bad.feed(packet(0x15,2,new int[13])),"missing HR packet");
        Heart wrong=new Heart(capture.minusDays(1));wrong.feed(header);rejects(()->wrong.feed(first),"wrong HR day");
        check(new Heart(capture).feed(command(0x15,255)).points.isEmpty(),"no-data marker");
        check(live(command(0x69,1,0,72),1)==72,"valid live HR");
        check(live(hexBytes("69 01 00 00 00 00 C5 02 00 00 00 00 00 00 00 31"),1)==null,"raw auxiliary sample is not BPM");
        check(live(command(0x69,1,2,80),1)==null,"error rejected");
        check(live(command(0x1e,91),1)==91,"polled HR");
        check(live(command(0x69,3,0,96),3)==96,"spot oxygen");
        byte[] corrupt=command(0x69,1,0,72);corrupt[3]++;check(live(corrupt,1)==null,"bad checksum");
        LocalDate old=LocalDate.of(2025,12,10);
        ActivityLog activity=new ActivityLog(old);activity.feed(command(0x43,240));Batch act=activity.feed(command(0x43,0x25,0x12,0x10,1,0,1,0,0,50,0,30,0));check(act.complete&&act.points.get(0).value==50&&act.points.get(1).value==30,"activity");
        IndexLog hrv=new IndexLog(old,0x39);hrv.feed(command(0x39,0,2,5));Batch index=hrv.feed(command(0x39,1,0,45,0,55));check(index.complete&&index.points.size()==2,"index gaps");
        // Sleep fixture: 60 light, 60 deep, 30 REM, 30 awake, 180 minutes recorded.
        byte[] sleep={1,0,12,0,0,(byte)180,0,2,60,3,60,4,30,5,30};
        byte[] f=frame(0x27,sleep);Big big=new Big(0x27,old);
        check(!big.feed(Arrays.copyOf(f,8)).complete,"fragmented frame");
        Batch bs=big.feed(Arrays.copyOfRange(f,8,f.length));check(bs.complete&&bs.points.get(0).value==150&&bs.points.get(1).value==180,"actual vs recorded sleep");
        f[7]++;rejects(()->new Big(0x27,old).feed(f),"big data checksum");
        byte[] o=new byte[49];o[1]=96;o[2]=98;List<Point> oxygen=oxygen(o,old);check(oxygen.size()==2&&oxygen.get(0).value==96&&oxygen.get(1).value==98,"oxygen range");
        byte[] temp=new byte[97];temp[1]=(byte)0x20;temp[2]=0x0d;check(Math.abs(temperature(temp,old).get(0).value-33.6)<0.001,"temperature scale");
        System.out.println("PASS: "+passed+" protocol checks");
    }
}
