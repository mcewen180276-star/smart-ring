package com.mike.ring;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Presentation-only calculations; no synthetic sensor readings. */
final class DashboardPresentation {
    static final String[] STAGES={"light","deep","rem","awake"};
    static final String[] STAGE_LABELS={"Light","Deep","REM","Awake"};
    static String minutes(double value){
        if(!Double.isFinite(value)||value<0)return "—";
        long m=Math.round(value);
        return m>=60?(m/60)+"h "+String.format(Locale.UK,"%02d",m%60)+"m":m+"m";
    }
    static String since(long timestamp,long now){
        long mins=Math.max(0,(now-timestamp)/60000);
        if(mins==0)return "Just now";
        if(mins<60)return mins+" min ago";
        if(mins<1440)return (mins/60)+"h "+(mins%60)+"m ago";
        return DateTimeFormatter.ofPattern("d MMM, HH:mm",Locale.UK).format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()));
    }
    static final class SleepAverage {
        final int count;final double average;
        SleepAverage(int count,double average){this.count=count;this.average=average;}
        String comparison(double actual){
            if(count==0)return "No earlier sleep records to compare";
            long delta=Math.round(actual-average);
            return delta==0?"Matches the previous 30-day average":(delta>0?"↑ ":"↓ ")+minutes(Math.abs(delta))+(delta>0?" longer":" shorter")+" than your previous 30-day average";
        }
        String shortComparison(double actual){
            if(count==0)return "No earlier sleep comparison";
            long delta=Math.round(actual-average);
            return delta==0?"Matches recent average":(delta>0?"↑ ":"↓ ")+minutes(Math.abs(delta))+" vs recent average";
        }
    }
    static SleepAverage priorAverage(List<RingProtocol.Point> readings,long anchor,boolean excludeWeekend,ZoneId zone){
        LocalDate day=Instant.ofEpochMilli(anchor).atZone(zone).toLocalDate(),from=day.minusDays(30);
        double sum=0;int n=0;
        for(RingProtocol.Point p:readings){
            if(!Double.isFinite(p.value)||p.value<0)continue;
            LocalDate d=Instant.ofEpochMilli(p.time).atZone(zone).toLocalDate();
            if(!d.isBefore(day)||d.isBefore(from))continue;
            if(excludeWeekend&&(d.getDayOfWeek()==DayOfWeek.SATURDAY||d.getDayOfWeek()==DayOfWeek.SUNDAY))continue;
            sum+=p.value;n++;
        }
        return new SleepAverage(n,n==0?0:sum/n);
    }
    static Double validMinutes(Double v){return v!=null&&Double.isFinite(v)&&v>=0&&v<=1440?v:null;}
    static final class Breakdown {
        final Double[] minutes;
        final float[] segments;
        final double known;
        final Double recorded;
        final boolean partial,inconsistent;
        Breakdown(Double[] input,Double recorded){
            this.recorded=validMinutes(recorded);minutes=new Double[4];segments=new float[5];double sum=0;boolean missing=false;
            for(int i=0;i<4;i++){minutes[i]=validMinutes(input[i]);if(minutes[i]==null)missing=true;else sum+=minutes[i];}
            known=sum;
            double remainder=this.recorded==null?0:Math.max(0,this.recorded-sum);
            inconsistent=this.recorded!=null&&sum>this.recorded+1;
            partial=missing||remainder>1||inconsistent;
            // Known-stage estimates only, plus any unmatched recorded duration. Never fabricate missing stages.
            for(int i=0;i<4;i++)segments[i]=minutes[i]==null?0:minutes[i].floatValue();
            segments[4]=(float)remainder;
        }
        boolean hasStages(){return known>0;}
        String caption(){
            if(!hasStages())return "No sleep stage readings available";
            if(inconsistent)return "Stage estimates exceed the recorded interval";
            if(segments[4]>1)return minutes(segments[4])+" of the recorded interval is unclassified";
            if(partial)return "Some stage readings are unavailable";
            if(recorded==null)return "Known stages only • recorded duration unavailable";
            return "Sleep stages are ring estimates";
        }
    }
    static String bedtime(RingProtocol.Point actual,Double recorded,ZoneId zone){
        if(actual==null)return "—";
        if("Ring".equals(actual.source)){
            try{
                String[] x=actual.detail.split(",",3);
                int start=Integer.parseInt(x[0]),end=Integer.parseInt(x[1]);
                if(start>=-1440&&start<1440&&end>=0&&end<=2880&&end>start&&end-start<=1440){
                    return LocalTime.ofSecondOfDay(Math.floorMod(start,1440)*60L).format(DateTimeFormatter.ofPattern("HH:mm",Locale.UK));
                }
            }catch(Exception ignored){}
        }
        Double r=validMinutes(recorded);if(r==null)return "—";
        return DateTimeFormatter.ofPattern("HH:mm",Locale.UK).format(Instant.ofEpochMilli(actual.time-Math.round(r*60000)).atZone(zone));
    }
    static List<RingProtocol.Point> dailyTotals(List<RingProtocol.Point> data,String metric,String source,long end,ZoneId zone){
        Map<LocalDate,Double> totals=new TreeMap<>();
        for(RingProtocol.Point v:data){
            if(!Double.isFinite(v.value)||v.value<0)continue;
            LocalDate day=Instant.ofEpochMilli(v.time).atZone(zone).toLocalDate();
            totals.merge(day,v.value,Double::sum);
        }
        List<RingProtocol.Point> result=new ArrayList<>();
        for(Map.Entry<LocalDate,Double> entry:totals.entrySet()){
            long noon=entry.getKey().atTime(12,0).atZone(zone).toInstant().toEpochMilli();
            result.add(new RingProtocol.Point(metric,Math.min(end,noon),entry.getValue(),source,"Daily total"));
        }
        return result;
    }
}
