package com.mike.ring;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** Time-based chart: missing intervals are not interpolated; touch reveals the nearest observation. */
public final class ChartView extends View {
    List<RingProtocol.Point> data=Collections.emptyList();long from,to,gap;int accent,muted,grid;String unit="";boolean bar=false;
    Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float density;RingProtocol.Point selected;
    public ChartView(Context c,int a,int m,int gr){super(c);accent=a;muted=m;grid=gr;density=getResources().getDisplayMetrics().density;setContentDescription("Historical graph. Tap for a reading.");}
    public void update(List<RingProtocol.Point> d,long f,long t,String u,long gapMs,boolean bars){data=d;from=f;to=Math.max(f+1,t);unit=u;gap=gapMs;bar=bars;selected=null;invalidate();}
    float dp(float x){return x*density;}
    float left(){return dp(42);}float right(){return getWidth()-dp(12);}float top(){return dp(15);}float bottom(){return getHeight()-dp(32);}
    float x(long t){return left()+(right()-left())*(t-from)/(float)(to-from);}
    double min,max;
    float y(double v){return bottom()-(float)((v-min)/(max-min))*(bottom()-top());}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);p.setTextSize(dp(10));p.setColor(muted);
        if(data.isEmpty()){p.setTextAlign(Paint.Align.CENTER);c.drawText("No readings for this period",getWidth()/2f,getHeight()/2f,p);p.setTextAlign(Paint.Align.LEFT);return;}
        min=Double.POSITIVE_INFINITY;max=Double.NEGATIVE_INFINITY;for(RingProtocol.Point v:data){min=Math.min(min,v.value);max=Math.max(max,v.value);}
        if(bar)min=0;double step=Math.pow(10,Math.floor(Math.log10(Math.max(0.1,(max-min)/4.0))));double span=Math.max(0.1,max-min);if(span/step>8)step*=2;if(span/step>8)step*=2.5;
        min=Math.floor(min/step)*step;max=Math.ceil(max/step)*step;if(max<=min)max=min+step;
        float top=top(),bottom=bottom();
        for(int i=0;i<5;i++){double v=min+(max-min)*i/4;float y=y(v);p.setColor(grid);p.setStrokeWidth(dp(1));c.drawLine(left(),y,right(),y,p);p.setColor(muted);p.setTextAlign(Paint.Align.RIGHT);c.drawText(String.format(Locale.UK,Math.abs(max-min)<8?"%.1f":"%.0f",v),left()-dp(5),y+dp(3),p);}
        p.setTextAlign(Paint.Align.LEFT);String pattern=to-from<=86400000L?"HH:mm":to-from<=32*86400000L?"dd MMM":"MMM yy";SimpleDateFormat fmt=new SimpleDateFormat(pattern,Locale.UK);
        for(int i=0;i<4;i++){long t=from+(to-from)*i/3;String label=fmt.format(new Date(t));p.setColor(muted);c.drawText(label,Math.min(Math.max(left(),x(t)-p.measureText(label)/2),getWidth()-p.measureText(label)-dp(2)),getHeight()-dp(9),p);}
        c.save();c.clipRect(left(),top-2,right()+2,bottom+2);p.setColor(accent);p.setStrokeWidth(dp(1.8f));RingProtocol.Point prev=null;
        float bw=Math.max(dp(2),Math.min(dp(18),(right()-left())/Math.max(1,data.size())*.7f));
        for(RingProtocol.Point v:data){if(bar)c.drawRoundRect(x(v.time)-bw/2,y(v.value),x(v.time)+bw/2,bottom,dp(2),dp(2),p);else{if(prev!=null&&v.time-prev.time<=gap)c.drawLine(x(prev.time),y(prev.value),x(v.time),y(v.value),p);c.drawCircle(x(v.time),y(v.value),dp(data.size()>300?1.2f:2.2f),p);}prev=v;}
        if(selected!=null){p.setColor(muted);c.drawLine(x(selected.time),top,x(selected.time),bottom,p);p.setColor(accent);c.drawCircle(x(selected.time),y(selected.value),dp(5),p);}c.restore();
        if(selected!=null){String label=MainActivity.date(selected.time,"dd MMM HH:mm")+"  "+MainActivity.number(selected.value)+" "+unit;p.setColor(muted);p.setTextAlign(Paint.Align.CENTER);c.drawText(label,getWidth()/2f,dp(10),p);p.setTextAlign(Paint.Align.LEFT);}
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()==MotionEvent.ACTION_DOWN)return true;if(e.getAction()==MotionEvent.ACTION_UP){float d=Float.MAX_VALUE;for(RingProtocol.Point pt:data){float v=Math.abs(x(pt.time)-e.getX());if(v<d){selected=pt;d=v;}}invalidate();performClick();return true;}return true;}
    @Override public boolean performClick(){super.performClick();return true;}
}
