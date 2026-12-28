package com.mike.ring;

import java.util.*;

/** Advertisements are hints only. The GATT handshake still verifies the actual UART characteristics. */
final class RingDiscovery {
    static final UUID UART=UUID.fromString("6e40fff0-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID BIG=UUID.fromString("de5bf728-d711-4e47-af26-65e3012a5dc7");
    static final UUID FEE9=UUID.fromString("0000fee9-0000-1000-8000-00805f9b34fb");
    static boolean ringName(String name){
        if(name==null)return false;
        String s=name.trim().toUpperCase(Locale.ROOT);
        // R1 can be any device. The ring family previously observed uses two-digit model names.
        return s.matches("R(?:0[2-9]|1[0-9])(?:$|[^0-9].*)")||s.contains("QRING")||s.contains("SMART RING")||s.contains("COLMI");
    }
    static boolean protocolHint(Collection<UUID> services){return services!=null&&(services.contains(UART)||services.contains(BIG));}
    static boolean candidate(String name,Collection<UUID> services,boolean saved,boolean all){
        return all||saved||protocolHint(services)||ringName(name);
    }
    static String lastAddress(String address){return address==null?"":address.substring(Math.max(0,address.length()-5));}
    static int priority(boolean verified,boolean hint,boolean named,boolean rejected){
        return rejected?-1:verified?3:hint?2:named?1:0;
    }
}
