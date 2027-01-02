package com.mike.ring;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small original native line glyphs; readable at phone and tablet sizes. */
final class StudioGlyph extends View {
    private final String icon;
    private int colour;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    StudioGlyph(Context c,String icon,int colour){super(c);this.icon=icon;this.colour=colour;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void setColour(int c){colour=c;invalidate();}
    private void lines(Canvas c,float... xy){Path q=new Path();q.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)q.lineTo(xy[i],xy[i+1]);c.drawPath(q,p);}
    private void curve(Canvas c,Path q){c.drawPath(q,p);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float size=Math.min(getWidth(),getHeight())*.70f;if(size<=0)return;c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24f,size/24f);
        p.setColor(colour);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(1.8f);
        switch(icon){
            case "sleep":{Path q=new Path();q.moveTo(15,2.8f);q.cubicTo(5,1,1.9f,10.5f,5.8f,17.2f);q.cubicTo(9.4f,23,18.5f,22,21.5f,15.2f);q.cubicTo(13,17,8.7f,9.5f,15,2.8f);curve(c,q);lines(c,19,3,19,8);lines(c,16.5f,5.5f,21.5f,5.5f);break;}
            case "heart":{Path q=new Path();q.moveTo(12,21);q.cubicTo(8,17,2,13.5f,2,8.5f);q.cubicTo(2,3,8.4f,2,12,7);q.cubicTo(15.6f,2,22,3,22,8.5f);q.cubicTo(22,13.5f,16,17,12,21);curve(c,q);break;}
            case "steps":{lines(c,3,17,8,17,8,12,13,12,13,7,20,7);lines(c,3,21,21,21);break;}
            case "oxygen":{Path q=new Path();q.moveTo(12,2);q.cubicTo(8,7,4.5f,11.5f,4.5f,15);q.cubicTo(4.5f,24,19.5f,24,19.5f,15);q.cubicTo(19.5f,11.5f,16,7,12,2);curve(c,q);break;}
            case "temperature":{Path q=new Path();q.moveTo(9,15.8f);q.lineTo(9,5);q.cubicTo(9,1.3f,15,1.3f,15,5);q.lineTo(15,15.8f);q.cubicTo(21,21.8f,3,25,9,15.8f);curve(c,q);lines(c,12,8,12,18);c.drawCircle(12,18.5f,1.6f,p);break;}
            case "distance":{lines(c,3,18,8,7,15,17,21,5);c.drawCircle(3,18,2,p);c.drawCircle(21,5,2,p);break;}
            case "classes":{c.drawCircle(12,13,8,p);lines(c,12,13,15.5f,9.5f);lines(c,9,2,15,2);lines(c,12,2,12,5);break;}
            case "settings":{c.drawCircle(12,12,3.6f,p);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);lines(c,12,2.2f,12,5.2f);c.restore();}c.drawCircle(12,12,7.4f,p);break;}
            case "today":{c.drawRoundRect(3,3,10,10,1.6f,1.6f,p);c.drawRoundRect(14,3,21,10,1.6f,1.6f,p);c.drawRoundRect(3,14,10,21,1.6f,1.6f,p);c.drawRoundRect(14,14,21,21,1.6f,1.6f,p);break;}
            case "sync":{c.drawArc(3,3,21,21,215,135,false,p);lines(c,20,3,21,8,16,7);c.drawArc(3,3,21,21,35,135,false,p);lines(c,4,21,3,16,8,17);break;}
            case "stress":{c.drawArc(3,3,21,21,20,260,false,p);lines(c,12,12,17,8);c.drawCircle(12,12,1.3f,p);break;}
            default:lines(c,2,12,7,12,10,5,14,19,17,12,22,12);break;
        }
        c.restore();
    }
}
