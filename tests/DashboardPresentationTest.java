package com.mike.ring;
import java.time.*;
import java.util.*;

public final class DashboardPresentationTest {
    static int checks=0;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static final ZoneId Z=ZoneId.of("Europe/London");
    static long time(String date,int h,int m){return LocalDate.parse(date).atTime(h,m).atZone(Z).toInstant().toEpochMilli();}
    static RingProtocol.Point p(String date,int h,double value){return new RingProtocol.Point("sleep",time(date,h,0),value,"Ring","");}
    public static void main(String[] args){
        check(DashboardPresentation.minutes(402).equals("6h 42m"),"hours and minutes");
        check(DashboardPresentation.minutes(33).equals("33m"),"minutes only");
        check(DashboardPresentation.minutes(0).equals("0m"),"real zero");
        check(DashboardPresentation.minutes(-2).equals("—"),"invalid duration");
        check(DashboardPresentation.minutes(Double.NaN).equals("—"),"invalid NaN");
        DashboardPresentation.Breakdown b=new DashboardPresentation.Breakdown(new Double[]{209.0,72.0,88.0,33.0},402.0);
        check(b.hasStages()&&!b.partial&&b.known==402,"complete stages");
        check(b.segments[0]==209&&b.segments[1]==72&&b.segments[2]==88&&b.segments[3]==33&&b.segments[4]==0,"actual stage lengths");
        b=new DashboardPresentation.Breakdown(new Double[]{209.0,null,88.0,33.0},402.0);
        check(b.partial&&b.minutes[1]==null&&b.segments[1]==0&&b.segments[4]==72,"missing stage preserved with unclassified remainder");
        check(b.caption().contains("unclassified"),"partial label");
        b=new DashboardPresentation.Breakdown(new Double[]{null,null,null,null},402.0);
        check(!b.hasStages()&&b.partial,"no stages, hidden chart");
        b=new DashboardPresentation.Breakdown(new Double[]{200.0,100.0,100.0,40.0},400.0);
        check(b.inconsistent&&b.caption().contains("exceed"),"inconsistent stages labelled");
        b=new DashboardPresentation.Breakdown(new Double[]{-1.0,0.0,100.0,Double.NaN},null);
        check(b.minutes[0]==null&&b.minutes[1]==0&&b.minutes[3]==null,"zero vs invalid");
        long anchor=time("2027-01-03",7,0);
        List<RingProtocol.Point> readings=Arrays.asList(p("2026-12-03",7,700),p("2026-12-04",7,360),p("2027-01-01",7,300),p("2027-01-02",7,420),p("2027-01-03",6,500),p("2027-01-03",7,500),p("2027-01-04",7,500));
        DashboardPresentation.SleepAverage a=DashboardPresentation.priorAverage(readings,anchor,false,Z);
        check(a.count==3&&a.average==360,"prior thirty days exclude anchor and out of window");
        check(a.shortComparison(402).contains("42m"),"personal comparison");
        a=DashboardPresentation.priorAverage(readings,anchor,true,Z);
        check(a.count==2&&a.average==330,"Friday/Saturday nights excluded by wake date");
        a=DashboardPresentation.priorAverage(Collections.emptyList(),anchor,false,Z);
        check(a.count==0&&a.comparison(400).contains("No earlier"),"no fabricated average");
        RingProtocol.Point act=new RingProtocol.Point("sleep",time("2027-01-03",6,57),402,"Ring","-12,417,stages");
        check(DashboardPresentation.bedtime(act,429.0,Z).equals("23:48"),"bedtime crosses midnight");
        act=new RingProtocol.Point("sleep",time("2027-01-03",6,57),402,"Health Connect","import");
        check(DashboardPresentation.bedtime(act,429.0,Z).equals("23:48"),"bedtime from recorded interval");
        check(DashboardPresentation.bedtime(act,null,Z).equals("—"),"missing interval");
        List<RingProtocol.Point> days=DashboardPresentation.dailyTotals(Arrays.asList(p("2026-10-24",8,15),p("2026-10-24",12,25),p("2026-10-26",3,0),p("2026-10-27",3,-1)),"steps","Ring",time("2026-10-26",4,0),Z);
        check(days.size()==2&&days.get(0).value==40&&days.get(1).value==0,"daily totals and valid zero, blank day");
        check(days.get(1).time==time("2026-10-26",4,0),"incomplete latest day capped at chart end");
        check(Instant.ofEpochMilli(days.get(0).time).atZone(Z).toLocalDate().equals(LocalDate.parse("2026-10-24")),"local date alignment across DST");
        check(DashboardPresentation.since(anchor,anchor+12*60000L).equals("12 min ago"),"recency");
        System.out.println(checks+" dashboard presentation checks passed");
    }
}
