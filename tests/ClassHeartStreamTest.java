package com.mike.ring;
import static com.mike.ring.RingProtocol.*;
public final class ClassHeartStreamTest {
    static int count;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;}
    public static void main(String[] args){
        long t=1000;
        ClassHeartStream s=new ClassHeartStream(0,t);
        check(s.sensor()==6&&valid(s.startPacket())&&u(s.startPacket(),0)==0x69&&u(s.startPacket(),1)==6&&u(s.startPacket(),2)==1,"dedicated realtime start");
        check(u(s.stopPacket(),0)==0x6a&&u(s.stopPacket(),1)==6,"matching stop");
        check(s.decode(command(0x69,6,0,112))==112,"dedicated pulse");
        check(s.decode(command(0x1e,104))==104,"dedicated polled pulse");
        check(s.decode(command(0x69,1,0,112))==null,"unrelated selector not stored");
        check(s.decode(command(0x69,6,2,112))==null,"sensor error");
        check(s.decode(command(0x69,6,0,0,0,0,0xc5,2))==null,"auxiliary waveform not BPM");
        check(s.decode(command(0x69,6,0,255))==null,"invalid BPM not stored");
        byte[] bad=command(0x69,6,0,112);bad[3]++;check(s.decode(bad)==null,"checksum rejected");
        check(s.next(t+1000)==ClassHeartStream.Action.NONE,"warm-up");
        check(s.next(t+5000)==ClassHeartStream.Action.REALTIME_POLL,"poll");
        check(u(s.packet(ClassHeartStream.Action.REALTIME_POLL),1)==3,"documented poll type");
        check(s.next(t+25000)==ClassHeartStream.Action.CONTINUE,"continue on quiet");
        check(s.next(t+35000)==ClassHeartStream.Action.LEGACY_POLL,"compatibility poll");
        check(s.decode(s.packet(ClassHeartStream.Action.LEGACY_POLL))==null,"ambiguous legacy echo not stored");
        check(s.next(t+50000)==ClassHeartStream.Action.RESTART,"bounded restart on silence");
        check(s.nextMode()==1,"normal selector fallback");
        ClassHeartStream normal=new ClassHeartStream(1,t);
        check(normal.sensor()==1&&u(normal.startPacket(),2)==1,"ordinary start");
        check(normal.decode(command(0x69,1,0,72))==72,"ordinary pulse");
        check(normal.decode(command(0x69,1,0,0,0,0,0xc5,2))==null,"old raw fixture rejected");
        check(normal.next(t+5000)==ClassHeartStream.Action.NONE,"ordinary sensor allowed to stream");
        check(normal.nextMode()==2,"legacy fallback");
        ClassHeartStream legacy=new ClassHeartStream(2,t);
        check(u(legacy.startPacket(),2)==0&&legacy.nextMode()==0,"legacy start and wrap");
        // More than a two-hour class. Regular readings must never trigger a restart.
        for(int i=1;i<=7200;i++){
            long now=t+i*1000L;
            if(i%5==0)normal.pulse(now);
            if(normal.next(now)==ClassHeartStream.Action.RESTART)throw new AssertionError("healthy stream restarted");
        }
        count++;
        normal.pulse(t+7200000);
        check(normal.next(t+7225000)==ClassHeartStream.Action.CONTINUE,"late-session recovery");
        check(normal.next(t+7250000)==ClassHeartStream.Action.RESTART,"late-session restart");
        System.out.println("Class heart stream: "+count+" checks passed");
    }
}
