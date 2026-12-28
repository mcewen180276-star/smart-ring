package com.mike.ring;
import java.util.*;
public class ReadingGuideTest {
    static int n=0;
    static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);n++;}
    static RingProtocol.Point p(double x){return new RingProtocol.Point("heart",1,x,"Ring","");}
    public static void main(String[] args){
        for(String key:new String[]{"heart","oxygen","oxygen_max","hrv","stress","temperature","steps","distance","sleep","recorded","light","deep","rem","awake","class"}){
            ReadingGuide.Entry e=ReadingGuide.get(key);
            check(e!=null&&Arrays.asList(e.title,e.meaning,e.reference,e.trend,e.action,e.limit,e.source,e.link).stream().allMatch(x->x!=null&&!x.isEmpty())&&e.link.startsWith("https://"),"complete guide: "+key);
        }
        check(ReadingGuide.context("heart","Ring",0).contains("not zero"),"empty data");
        check(ReadingGuide.context("heart","Ring",3).contains("not a measured resting"),"mixed pulse");
        check(ReadingGuide.context("oxygen","Ring",3).contains("hourly low"),"stored oxygen");
        check(ReadingGuide.context("oxygen","Ring live",3).contains("selected source"),"spot oxygen");
        check(ReadingGuide.context("hrv","Ring",3).contains("no validated"),"HRV caution");
        check(ReadingGuide.context("stress","Ring",3).contains("no validated"),"stress caution");
        check(ReadingGuide.observed("heart",Collections.emptyList())==null,"no data");
        check(ReadingGuide.observed("heart",Arrays.asList(p(60),p(80),p(100)))==80,"observed mean");
        check(ReadingGuide.observed("sleep",Arrays.asList(p(300),p(360)))==330,"sleep mean");
        check(ReadingGuide.observed("steps",Arrays.asList(p(100),p(200)))==300,"steps total");
        check(ReadingGuide.observed("distance",Arrays.asList(p(100),p(200)))==300,"distance total");
        check(ReadingGuide.observed("heart",Arrays.asList(p(Double.NaN),p(70)))==70,"nonfinite sample");
        check(ReadingGuide.observed("heart",Arrays.asList(p(Double.NaN)))==null,"no finite sample");
        check(ReadingGuide.observed("steps",Arrays.asList(p(0)))==0,"recorded zero not missing");
        check(ReadingGuide.SAFETY.contains("999")&&ReadingGuide.SAFETY.contains("111"),"UK safety guidance");
        System.out.println("Reading guide: "+n+" checks passed");
    }
}
