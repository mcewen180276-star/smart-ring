package com.mike.ring;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.text.SimpleDateFormat;

/** Native gradient charts. Missing days are blank and missing intervals are never joined. */
public final class ChartView extends View {
    List<RingProtocol.Point> data=Collections.emptyList();
    long from,to,gap;int accent,muted,grid,highlight;
    String unit="";boolean bar=false,daily=false;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final float density;
    RingProtocol.Point selected;LocalDate firstDay,lastDay;int days=1;
    double min,max;
    public ChartView(Context c,int a,int m,int gr){super(c);accent=a;highlight=a;muted=m;grid=gr;density=getResources().getDisplayMetrics().density;setContentDescription("Historical graph. Tap for a reading.");}
    public void style(int colour,int lastColour,boolean dailyBars){accent=colour;highlight=lastColour;daily=dailyBars;invalidate();}
    public void update(List<RingProtocol.Point> d,long f,long t,String u,long gapMs,boolean bars){
        RingProtocol.Point keep=selected;selected=null;data=d;from=f;to=Math.max(f+1,t);unit=u;gap=gapMs;bar=bars;
        ZoneId z=ZoneId.systemDefault();firstDay=Instant.ofEpochMilli(from).atZone(z).toLocalDate();lastDay=Instant.ofEpochMilli(to).atZone(z).toLocalDate();days=(int)Math.max(1,ChronoUnit.DAYS.between(firstDay,lastDay)+1);
        if(keep!=null)for(RingProtocol.Point v:d)if(v.time==keep.time&&v.metric.equals(keep.metric)&&v.source.equals(keep.source)){selected=v;break;}
        setContentDescription(d.isEmpty()?"No readings for this period":"Historical graph, "+d.size()+" recorded "+(daily?"days":"readings")+". Tap for details.");invalidate();
    }
    float dp(float n){return n*density;}
    float left(){return dp(43);}float right(){return Math.max(left()+1,getWidth()-dp(12));}
    float top(){return dp(30);}float bottom(){return Math.max(top()+1,getHeight()-dp(28));}
    float x(long t){
        if(bar&&daily){
            LocalDate d=Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate();
            return left()+(right()-left())*(ChronoUnit.DAYS.between(firstDay,d)+.5f)/days;
        }
        return left()+(right()-left())*(t-from)/(float)(to-from);
    }
    float y(double v){return bottom()-(float)((v-min)/(max-min))*(bottom()-top());}
    int alpha(int colour,int a){return (colour&0x00ffffff)|(a<<24);}
    int blend(int a,int b,float f){return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),Math.round(Color.green(a)*(1-f)+Color.green(b)*f),Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));}
    String axis(double v){if(unit.equals("min"))return v>=60?String.format(Locale.UK,"%.1fh",v/60):Math.round(v)+"m";if(Math.abs(v)>=1000)return String.format(Locale.UK,"%.1fk",v/1000);return String.format(Locale.UK,Math.abs(max-min)<8?"%.1f":"%.0f",v);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(dp(10));p.setColor(muted);
        if(data.isEmpty()){p.setTextAlign(Paint.Align.CENTER);c.drawText("No readings for this period",getWidth()/2f,getHeight()/2f,p);p.setTextAlign(Paint.Align.LEFT);return;}
        min=Double.POSITIVE_INFINITY;max=Double.NEGATIVE_INFINITY;for(RingProtocol.Point v:data){min=Math.min(min,v.value);max=Math.max(max,v.value);}
        if(bar)min=0;
        double span=Math.max(.1,max-min),step=Math.pow(10,Math.floor(Math.log10(Math.max(.1,span/4))));
        if(span/step>8)step*=2;if(span/step>8)step*=2.5;
        min=Math.floor(min/step)*step;max=Math.ceil(max/step)*step;if(max<=min)max=min+step;
        p.setStrokeWidth(dp(1));
        for(int i=0;i<5;i++){double v=min+(max-min)*i/4;float yy=y(v);p.setColor(alpha(grid,145));c.drawLine(left(),yy,right(),yy,p);p.setColor(muted);p.setTextAlign(Paint.Align.RIGHT);c.drawText(axis(v),left()-dp(5),yy+dp(3),p);}
        p.setTextAlign(Paint.Align.CENTER);
        if(bar&&daily){
            int stride=Math.max(1,(int)Math.ceil(days/(days<=7?7.0:5.0)));
            java.time.format.DateTimeFormatter f=java.time.format.DateTimeFormatter.ofPattern(days<=7?"EEE":days<=31?"d MMM":"MMM",Locale.UK);
            for(int i=0;i<days;i+=stride){float xx=left()+(right()-left())*(i+.5f)/days;String t=firstDay.plusDays(i).format(f);p.setColor(muted);c.drawText(t,Math.max(p.measureText(t)/2+dp(2),Math.min(getWidth()-p.measureText(t)/2-dp(2),xx)),getHeight()-dp(8),p);}
        }else{
            String pattern=to-from<=86400000L?"HH:mm":to-from<=32*86400000L?"dd MMM":"MMM yy";SimpleDateFormat fmt=new SimpleDateFormat(pattern,Locale.UK);
            for(int i=0;i<4;i++){long t=from+(to-from)*i/3;String label=fmt.format(new Date(t));float half=p.measureText(label)/2;p.setColor(muted);c.drawText(label,Math.min(Math.max(half+dp(2),x(t)),getWidth()-half-dp(2)),getHeight()-dp(8),p);}
        }
        c.save();c.clipRect(left(),top()-1,right()+1,bottom()+2);
        if(bar){
            float bw=Math.max(dp(1),Math.min(dp(daily?30:22),(right()-left())/Math.max(1,daily?days:data.size())*.70f));
            for(int i=0;i<data.size();i++){
                RingProtocol.Point v=data.get(i);float xx=x(v.time),yy=y(v.value);int col=daily&&i==data.size()-1?highlight:accent;
                p.setStyle(Paint.Style.FILL);
                if(v.value==0){p.setColor(col);c.drawCircle(xx,bottom()-dp(1),dp(1.5f),p);continue;}
                p.setShader(new LinearGradient(0,yy,0,Math.max(yy+1,bottom()),blend(col,Color.WHITE,.18f),blend(col,0xff482080,.23f),Shader.TileMode.CLAMP));
                float radius=Math.min(dp(7),bw/2);c.drawRoundRect(xx-bw/2,yy,xx+bw/2,bottom(),radius,radius,p);p.setShader(null);
            }
        }else{
            // Independent segments: each fill ends at the last real sample.
            int start=0;
            for(int i=1;i<=data.size();i++){
                if(i==data.size()||data.get(i).time-data.get(i-1).time>gap){
                    drawSegment(c,start,i);start=i;
                }
            }
        }
        if(selected!=null){
            p.setShader(null);p.setColor(alpha(muted,155));p.setStrokeWidth(dp(1));c.drawLine(x(selected.time),top(),x(selected.time),bottom(),p);
            p.setColor(highlight);p.setStyle(Paint.Style.FILL);c.drawCircle(x(selected.time),y(selected.value),dp(4),p);
        }
        c.restore();p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(11));p.setColor(muted);
        if(selected!=null){String value=unit.equals("min")?DashboardPresentation.minutes(selected.value):MainActivity.number(selected.value)+" "+unit;String label=MainActivity.date(selected.time,daily?"EEE d MMM":"dd MMM HH:mm")+"  ·  "+value;c.drawText(label,getWidth()/2f,dp(17),p);}
        p.setTextAlign(Paint.Align.LEFT);
    }
    void drawSegment(Canvas c,int start,int end){
        if(end<=start)return;
        RingProtocol.Point first=data.get(start),last=data.get(end-1);
        if(end-start>1){
            Path path=new Path();path.moveTo(x(first.time),y(first.value));
            for(int i=start+1;i<end;i++){RingProtocol.Point v=data.get(i);path.lineTo(x(v.time),y(v.value));}
            Path fill=new Path(path);fill.lineTo(x(last.time),bottom());fill.lineTo(x(first.time),bottom());fill.close();
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,top(),0,bottom(),alpha(accent,70),alpha(accent,0),Shader.TileMode.CLAMP));c.drawPath(fill,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(dp(2));p.setColor(accent);c.drawPath(path,p);
        }
        p.setStyle(Paint.Style.FILL);p.setColor(accent);float r=dp(data.size()>200?1:2.4f);
        for(int i=start;i<end;i++){RingProtocol.Point v=data.get(i);c.drawCircle(x(v.time),y(v.value),r,p);}
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(data.isEmpty())return false;
        if(e.getAction()==MotionEvent.ACTION_DOWN)return true;
        if(e.getAction()==MotionEvent.ACTION_UP){
            float best=Float.MAX_VALUE;RingProtocol.Point nearest=null;
            for(RingProtocol.Point pt:data){float v=Math.abs(x(pt.time)-e.getX());if(v<best){nearest=pt;best=v;}}
            // Blank daily slots must not show a nearby day's result.
            if(bar&&daily&&best>(right()-left())/days/2)nearest=null;
            selected=nearest;invalidate();performClick();
            if(selected!=null)announceForAccessibility(MainActivity.date(selected.time,daily?"EEE d MMM":"dd MMM HH:mm")+", "+(unit.equals("min")?DashboardPresentation.minutes(selected.value):MainActivity.number(selected.value)+" "+unit));
            return true;
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
