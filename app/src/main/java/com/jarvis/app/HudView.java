package com.jarvis.app;
import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import android.os.SystemClock;

public class HudView extends View {
    private final Paint p = new Paint(1);
    private final int cyan=0xff50eaff, blue=0xff237cff, dim=0xff164966;
    private boolean speaking=false;
    private boolean standby=true;
    public void setStandby(boolean value) { standby=value; invalidate(); }
    private float voiceLevel=0;
    private long voiceLevelAt=0;
    public void setVoiceLevel(float level) {
        voiceLevel=Math.max(0,Math.min(1,level)); voiceLevelAt=SystemClock.uptimeMillis(); postInvalidateOnAnimation();
    }
    private boolean thinking=false;
    private String reportStep="";
    private int stepIndex=0, stepCount=0;
    private long stepStarted=0;
    private String visualType="flow", visualTitle="";
    private org.json.JSONArray nodes;
    public void setVisual(String type, String title, org.json.JSONArray items) {
        visualType=type; visualTitle=title; nodes=items; postInvalidateOnAnimation();
    }
    private void diagram(Canvas c,float w,float h,float t) {
        if(nodes==null || nodes.length()==0) return;
        int n=Math.min(nodes.length(),5);
        float left=w*.07f,right=w*.93f,top=h*.18f,bottom=h*.78f;
        p.setStyle(Paint.Style.FILL); p.setColor(0xff081b30);
        c.drawRoundRect(left,top,right,bottom,14,14,p);
        p.setColor(cyan); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(Math.min(22,w*.045f));
        String title=visualTitle;
        if(p.measureText(title)>right-left-16) p.setTextSize(p.getTextSize()*(right-left-16)/p.measureText(title));
        c.drawText(title,w/2,top+26,p);
        float cy=(top+bottom)/2+10, spacing=(right-left-24)/n;
        float rad=Math.min(spacing*.36f,(bottom-top)*.20f);
        for(int i=0;i<n;i++) {
            float cx=left+12+spacing*(i+.5f);
            if(i>0) line(c,cx-spacing+rad,cy,cx-rad,cy,dim,3);
            boolean active=i==Math.min(n-1,stepIndex);
            int col=active?cyan:blue;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(col);
            float wobble=active?(float)Math.sin(t*5)*Math.min(4,rad*.08f):0;
            if(active) { p.setStyle(Paint.Style.STROKE); p.setColor(cyan); p.setStrokeWidth(2); c.drawCircle(cx,cy,rad*1.25f+wobble,p); }
            if("wave".equals(visualType)) {
                Path wave=new Path();
                for(int j=0;j<=40;j++) {
                    float xx=cx-rad+2*rad*j/40f;
                    float yy=cy+(float)Math.sin(j*.35-t*3)*rad*.6f;
                    if(j==0) wave.moveTo(xx,yy); else wave.lineTo(xx,yy);
                }
                c.drawPath(wave,p);
            } else if("timeline".equals(visualType)) {
                c.drawCircle(cx,cy,rad*.45f+wobble,p);
            } else if("geometry".equals(visualType)) {
                Path shape=new Path(); shape.moveTo(cx,cy-rad); shape.lineTo(cx+rad,cy+rad*.7f); shape.lineTo(cx-rad,cy+rad*.7f); shape.close(); c.drawPath(shape,p);
            } else if("molecule".equals(visualType) || "cell".equals(visualType)) {
                c.drawCircle(cx,cy,rad+wobble,p); c.drawCircle(cx,cy,rad*.36f,p);
                for(int j=0;j<4;j++) { double ang=j*Math.PI/2+t*.4; c.drawCircle(cx+(float)Math.cos(ang)*rad*.65f,cy+(float)Math.sin(ang)*rad*.65f,rad*.12f,p); }
            } else if("orbit".equals(visualType)) {
                c.drawCircle(cx,cy,rad,p); c.drawCircle(cx+(float)Math.cos(t)*rad*.7f,cy+(float)Math.sin(t)*rad*.7f,rad*.18f,p);
            } else {
                c.drawRoundRect(cx-rad,cy-rad*.7f,cx+rad,cy+rad*.7f,8,8,p);
            }
            p.setStyle(Paint.Style.FILL); p.setColor(col); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(18,spacing*.18f));
            String label=nodes.optString(i,"");
            if(p.measureText(label)>spacing-4) p.setTextSize(p.getTextSize()*(spacing-4)/p.measureText(label));
            c.drawText(label,cx,cy+rad+22,p);
        }
        p.setStyle(Paint.Style.FILL);
    }
    public void setReport(String text, int index, int count) {
        reportStep=text; stepIndex=index; stepCount=count; stepStarted=SystemClock.uptimeMillis(); postInvalidateOnAnimation();
    }
    public void setThinking(boolean value) { thinking=value; postInvalidateOnAnimation(); }
    public HudView(Context c, AttributeSet a) { super(c,a); }
    public void setSpeaking(boolean value) { speaking=value; if(!value) voiceLevel=0; postInvalidateOnAnimation(); }
    private void line(Canvas c,float x,float y,float X,float Y,int color,float w) {
        p.setColor(color); p.setStrokeWidth(w); c.drawLine(x,y,X,Y,p);
    }
    private android.graphics.Bitmap reference;
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if(reference==null) reference=BitmapFactory.decodeResource(getResources(),R.drawable.jarvis_hud);
        float w=getWidth(), h=getHeight();
        if(w<=0 || h<=0 || reference==null) return;
        float scale=Math.min(w/reference.getWidth(),h/reference.getHeight());
        float iw=reference.getWidth()*scale, ih=reference.getHeight()*scale;
        float left=(w-iw)/2, top=(h-ih)/2;
        RectF dst=new RectF(left,top,left+iw,top+ih);
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(0xff061323);
        c.drawRect(0,0,w,h,p);
        p.setColor(0xffffffff);
        if(standby) {
            ColorMatrix cm=new ColorMatrix(); cm.setSaturation(0);
            p.setColorFilter(new ColorMatrixColorFilter(cm));
        } else p.setColorFilter(null);
        c.drawBitmap(reference,null,dst,p);
        p.setColorFilter(null);
        if(standby) return;
        float t=(SystemClock.uptimeMillis()%100000)/1000f;
        float x=left+iw*.507f, y=top+ih*.49f, r=ih*.205f;
        float pulse=speaking?voiceLevel*Math.max(0,1-(SystemClock.uptimeMillis()-voiceLevelAt)/250f):0;
        // Subtle overlays preserve the original artwork and its proportions.
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1,ih*.002f));
        p.setColor(0x8050eaff);
        c.drawArc(x-r,y-r,x+r,y+r,t*18,48,false,p);
        c.drawArc(x-r,y-r,x+r,y+r,t*18+180,48,false,p);
        float r2=r*.62f;
        p.setColor(0x7045bfff);
        c.drawArc(x-r2,y-r2,x+r2,y+r2,-t*25,95,false,p);
        p.setStyle(Paint.Style.FILL); p.setColor(0x6050eaff);
        c.drawCircle(x,y,r*(.065f+.025f*pulse),p);
        // Show the subject-specific diagram only while a report is active.
        if(nodes!=null && nodes.length()>0) diagram(c,w,h,t);
        if(!standby && stepCount>0) {
            p.setColor(0xe0081d32);
            c.drawRoundRect(w*.04f,h*.88f,w*.96f,h*.98f,8,8,p);
            p.setColor(cyan); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(Math.min(18,w*.035f));
            String label=(stepIndex+1)+"/"+stepCount+" "+reportStep;
            if(p.measureText(label)>w*.88f) p.setTextSize(p.getTextSize()*w*.88f/p.measureText(label));
            c.drawText(label,w/2,h*.945f,p);
        }
        if(!standby) postInvalidateOnAnimation();
    }

}
