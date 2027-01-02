package com.mike.ring;

/**
 * A class owns a live measurement until stopped. QRing-family devices advertise
 * both a realtime HR selector (6) and an ordinary HR selector (1). Different
 * firmware supports different commands; retry only after a bounded quiet period.
 * The transport and scheduling are provided by RingService.
 */
final class ClassHeartStream {
    static final long POLL_MS=5000, CONTINUE_MS=25000, SECOND_POLL_MS=35000, RESTART_MS=50000, STALE_MS=20000;
    enum Action { NONE, REALTIME_POLL, CONTINUE, LEGACY_POLL, RESTART }
    final int mode; // 0 = realtime HR, 1 = ordinary HR, 2 = older start variant
    private long lastProgress,nextPoll;
    private boolean continued,legacyPolled;
    ClassHeartStream(int mode,long now){
        this.mode=mode;lastProgress=now;nextPoll=now+POLL_MS;
    }
    int sensor(){return mode==0?6:1;}
    int nextMode(){return (mode+1)%3;}
    byte[] startPacket(){return RingProtocol.command(0x69,sensor(),mode==2?0:1);}
    byte[] stopPacket(){return RingProtocol.command(0x6a,sensor(),0,0);}
    byte[] packet(Action action){
        switch(action){
            case REALTIME_POLL:return RingProtocol.command(0x1e,3);
            case CONTINUE:return RingProtocol.command(0x69,sensor(),3);
            case LEGACY_POLL:return RingProtocol.command(0x1e,0x33);
            default:throw new IllegalArgumentException("No packet for "+action);
        }
    }
    Integer decode(byte[] p){
        if(!RingProtocol.valid(p))return null;
        if(RingProtocol.u(p,0)==0x1e){
            int bpm=RingProtocol.u(p,1);
            // A byte-for-byte legacy poll echo is ambiguous (0x33 = 51).
            if(legacyPolled && java.util.Arrays.equals(p,packet(Action.LEGACY_POLL)))return null;
            return bpm>=30&&bpm<=220?bpm:null;
        }
        if(RingProtocol.u(p,0)!=0x69||RingProtocol.u(p,1)!=sensor()||RingProtocol.u(p,2)!=0)return null;
        int bpm=RingProtocol.u(p,3);
        return bpm>=30&&bpm<=220?bpm:null;
    }
    void pulse(long now){lastProgress=now;continued=false;legacyPolled=false;}
    Action next(long now){
        long quiet=now-lastProgress;
        if(quiet>=RESTART_MS)return Action.RESTART;
        if(quiet>=SECOND_POLL_MS&&!legacyPolled){legacyPolled=true;return Action.LEGACY_POLL;}
        if(quiet>=CONTINUE_MS&&!continued){continued=true;return Action.CONTINUE;}
        if(mode==0&&now>=nextPoll){nextPoll=now+POLL_MS;return Action.REALTIME_POLL;}
        return Action.NONE;
    }
}
