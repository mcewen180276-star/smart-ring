package com.mike.ring;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Proportional bar for actual recorded stage estimates, including unclassified time. */
final class SleepStageBar extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] colours;
    private final int empty;
    private float[] data=new float[5];
    SleepStageBar(Context c,int[] colours,int empty){super(c);this.colours=colours.clone();this.empty=empty;setContentDescription("Sleep stage breakdown");}
    void update(DashboardPresentation.Breakdown b){
        data=b.segments.clone();
        StringBuilder description=new StringBuilder("Sleep stages. ");
        for(int i=0;i<4;i++)description.append(DashboardPresentation.STAGE_LABELS[i]).append(": ").append(b.minutes[i]==null?"unavailable":DashboardPresentation.minutes(b.minutes[i])).append(". ");
        description.append(b.caption());setContentDescription(description.toString());invalidate();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        RectF bounds=new RectF(0,0,w,h);p.setColor(empty);c.drawRoundRect(bounds,h/2,h/2,p);
        float total=0;for(float v:data)total+=Math.max(0,v);if(total<=0)return;
        Path clip=new Path();clip.addRoundRect(bounds,h/2,h/2,Path.Direction.CW);int save=c.save();c.clipPath(clip);
        float x=0;for(int i=0;i<data.length;i++){if(data[i]<=0)continue;float next=x+w*data[i]/total;p.setColor(colours[i]);c.drawRect(x,0,next+.5f,h,p);x=next;}c.restoreToCount(save);
    }
}
