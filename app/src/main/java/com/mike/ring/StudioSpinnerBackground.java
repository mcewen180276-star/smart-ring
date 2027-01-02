package com.mike.ring;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Native dropdown affordance that remains visible with the themed field background. */
final class StudioSpinnerBackground extends Drawable {
    private final int fill,line,ink;private final float density;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    StudioSpinnerBackground(Context c,int fill,int line,int ink){this.fill=fill;this.line=line;this.ink=ink;density=c.getResources().getDisplayMetrics().density;}
    @Override public void draw(Canvas c){
        RectF r=new RectF(getBounds());r.inset(.5f*density,.5f*density);p.setStyle(Paint.Style.FILL);p.setColor(fill);c.drawRoundRect(r,13*density,13*density,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(density);p.setColor(line);c.drawRoundRect(r,13*density,13*density,p);
        float x=r.right-14*density,y=r.centerY();p.setStrokeWidth(1.7f*density);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setColor(ink);
        Path arrow=new Path();arrow.moveTo(x-4*density,y-2*density);arrow.lineTo(x,y+2*density);arrow.lineTo(x+4*density,y-2*density);c.drawPath(arrow,p);
    }
    @Override public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
