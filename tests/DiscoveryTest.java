package com.mike.ring;

import java.util.*;

public final class DiscoveryTest {
    static int pass;
    static void check(boolean v,String what){if(!v)throw new AssertionError(what);pass++;}
    public static void main(String[] args){
        List<UUID> unknown=Collections.emptyList();
        List<UUID> fee9=Collections.singletonList(RingDiscovery.FEE9);
        List<UUID> uart=Collections.singletonList(RingDiscovery.UART);
        List<UUID> big=Collections.singletonList(RingDiscovery.BIG);
        check(!RingDiscovery.candidate("R1",fee9,false,false),"R1 with only FEE9 must not be a default ring");
        check(!RingDiscovery.protocolHint(fee9),"FEE9 alone is not known ring protocol");
        check(RingDiscovery.candidate("R10",unknown,false,false),"R10 by model name, needs verification");
        check(RingDiscovery.candidate("R10_7A3B",unknown,false,false),"R10 named suffix");
        check(RingDiscovery.candidate("R09_1234",unknown,false,false),"R09");
        check(RingDiscovery.candidate("QRing",unknown,false,false),"QRing");
        check(RingDiscovery.candidate(null,uart,false,false),"unnamed UART device");
        check(RingDiscovery.candidate("R1",uart,false,false),"R1 with known service still selectable");
        check(RingDiscovery.candidate(null,big,false,false),"history service is a discovery hint");
        check(RingDiscovery.candidate("R1",fee9,false,true),"other devices opt-in");
        check(RingDiscovery.candidate(null,unknown,true,false),"saved ring visible even if not advertising familiar name");
        check(RingDiscovery.priority(true,false,false,false)>RingDiscovery.priority(false,true,true,false),"verified first");
        check(RingDiscovery.priority(false,true,false,false)>RingDiscovery.priority(false,false,true,false),"advertised protocol above name");
        check(RingDiscovery.priority(true,true,true,true)<0,"rejected device last");
        check(RingDiscovery.lastAddress("01:23:45:67:89:AB").equals("89:AB"),"address suffix");
        check("A1:B2:C3:D4:E5:F6".equals(RingDiscovery.normalizeAddress("a1:b2:c3:d4:e5:f6")),"lowercase MAC");
        check("A1:B2:C3:D4:E5:F6".equals(RingDiscovery.normalizeAddress(" a1b2c3d4e5f6 ")),"compact copy");
        check("A1:B2:C3:D4:E5:F6".equals(RingDiscovery.normalizeAddress("A1-B2-C3-D4-E5-F6")),"hyphenated copy");
        check(RingDiscovery.normalizeAddress(null)==null,"null");
        check(RingDiscovery.normalizeAddress("R10_AABB")==null,"not an address");
        check(RingDiscovery.normalizeAddress("AA:BB:CC:DD:EE")==null,"too short");
        check(RingDiscovery.normalizeAddress("AA:BB:CC:DD:EE:GG")==null,"not hex");
        check(RingDiscovery.normalizeAddress("00:00:00:00:00:00")==null,"zero address");
        check(RingDiscovery.normalizeAddress("FF:FF:FF:FF:FF:FF")==null,"broadcast address");
        check(RingDiscovery.directType(0,true)==-1,"auto first");
        check(RingDiscovery.directType(1,true)==0,"public fallback");
        check(RingDiscovery.directType(2,true)==1,"random fallback");
        check(RingDiscovery.directType(2,false)==-1,"Android 12 compatible");
        System.out.println("PASS: "+pass+" discovery and direct address checks");
    }
}
