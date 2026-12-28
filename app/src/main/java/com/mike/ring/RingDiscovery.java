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
    // Accept the MAC formats people copy from companion apps, but never an empty,
    // all-zero or broadcast address. No address is embedded in the APK.
    static String normalizeAddress(String input){
        if(input==null)return null;
        String s=input.trim().toUpperCase(Locale.ROOT);
        if(s.matches("[0-9A-F]{12}"))s=s.replaceAll("(.{2})(?!$)","$1:");
        else if(s.matches("[0-9A-F]{2}(?:-[0-9A-F]{2}){5}"))s=s.replace('-',':');
        if(!s.matches("[0-9A-F]{2}(?::[0-9A-F]{2}){5}")||s.equals("00:00:00:00:00:00")||s.equals("FF:FF:FF:FF:FF:FF"))return null;
        return s;
    }
    // -1 is Android's default cache/address resolution, 0 public, 1 random.
    static int directType(int attempt,boolean explicitTypesSupported){
        if(!explicitTypesSupported||attempt<=0)return -1;
        return attempt==1?0:1;
    }
    static String lastAddress(String address){return address==null?"":address.substring(Math.max(0,address.length()-5));}
    static int priority(boolean verified,boolean hint,boolean named,boolean rejected){
        return rejected?-1:verified?3:hint?2:named?1:0;
    }
}
