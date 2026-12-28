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
    private boolean thinking=false;
    private String reportStep="";
    private int stepIndex=0, stepCount=0;
    private long stepStarted=0;
    public void setReport(String text, int index, int count) {
        reportStep=text; stepIndex=index; stepCount=count; stepStarted=SystemClock.uptimeMillis(); postInvalidateOnAnimation();
    }
    public void setThinking(boolean value) { thinking=value; postInvalidateOnAnimation(); }
    public HudView(Context c, AttributeSet a) { super(c,a); }
    public void setSpeaking(boolean value) { speaking=value; postInvalidateOnAnimation(); }
    private void line(Canvas c,float x,float y,float X,float Y,int color,float w) {
        p.setColor(color); p.setStrokeWidth(w); c.drawLine(x,y,X,Y,p);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(), h=getHeight(), x=w/2, y=h/2;
        float t=(SystemClock.uptimeMillis()%100000)/1000f;
        float r=Math.min(w*.23f,h*.37f);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff061323); c.drawRect(0,0,w,h,p);
        for(float i=0;i<w;i+=24) line(c,i,0,i,h,0xff0b2338,1);
        for(float i=0;i<h;i+=24) line(c,0,i,w,i,0xff0b2338,1);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(dim);
        c.drawRect(5,5,w-5,h-5,p);
        float pulse=speaking ? (float)(.5+.5*Math.sin(t*13)) : 0;
        float reveal=Math.min(1f,(SystemClock.uptimeMillis()-stepStarted)/350f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x,y,r*1.45f,0xff126681,0xff061323,Shader.TileMode.CLAMP));
        c.drawCircle(x,y,r*1.45f,p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        for(int k=0;k<4;k++) {
            float rad=r*(.48f+k*.19f);
            p.setColor(k%2==0?cyan:blue); p.setStrokeWidth(k==3?4:2);
            float angle=t*(k%2==0?22:-17)+k*35;
            for(int j=0;j<6;j++) c.drawArc(x-rad,y-rad,x+rad,y+rad,angle+j*60,38,false,p);
        }
        for(int j=0;j<60;j++) {
            double a=j*Math.PI/30;
            float inner=r*.72f, outer=r*(j%5==0?.81f:.76f);
            line(c,x+(float)Math.cos(a)*inner,y+(float)Math.sin(a)*inner,x+(float)Math.cos(a)*outer,y+(float)Math.sin(a)*outer,cyan,1);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(cyan);
        c.drawCircle(x,y,r*(.22f+.09f*pulse),p);
        p.setColor(0xffe6ffff); c.drawCircle(x,y,r*.11f,p);
        for(int side=0;side<2;side++) {
            float sx=side==0?w*.08f:w*.76f;
            for(int j=0;j<7;j++) {
                float v=(float)(.5+.5*Math.sin(t*2+j*1.7));
                float bx=sx+j*w*.023f;
                line(c,bx,y+r*.45f,bx,y+r*.45f-r*(.15f+.45f*v),j%2==0?cyan:blue,3);
            }
        }
        // Animated telemetry panels and corner brackets.
        p.setStyle(Paint.Style.STROKE);
        for(int side=0;side<2;side++) {
            float left=side==0?w*.035f:w*.72f, right=side==0?w*.28f:w*.965f;
            float top=h*.08f, bottom=h*.23f;
            p.setColor(dim); p.setStrokeWidth(2);
            c.drawRoundRect(left,top,right,bottom,8,8,p);
            for(int j=0;j<12;j++) {
                float bx=left+(right-left)*(j+.5f)/12;
                float v=(float)(.5+.5*Math.sin(t*2+j*.8+side));
                line(c,bx,bottom-4,bx,bottom-5-(bottom-top-10)*v, j%3==0?cyan:blue,3);
            }
            float cy=h*.79f, cr=Math.min(w*.065f,h*.065f), cx=(left+right)/2;
            p.setColor(blue); p.setStrokeWidth(2);
            c.drawCircle(cx,cy,cr,p);
            p.setColor(cyan); c.drawArc(cx-cr,cy-cr,cx+cr,cy+cr,t*55,230,false,p);
            line(c,cx-cr*.5f,cy,cx+cr*.5f,cy,cyan,2);
            line(c,cx,cy-cr*.5f,cx,cy+cr*.5f,cyan,2);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(cyan); p.setTextSize(Math.min(w*.035f,18)); p.setTextAlign(Paint.Align.CENTER);
        c.drawText("J A R V I S  /  HUD",x,h*.055f,p);
        p.setColor(cyan); p.setTextSize(14); p.setTextAlign(Paint.Align.CENTER);
        c.drawText(speaking?"JARVIS • PARLE":thinking?"JARVIS • REFLEXION":"JARVIS • EN VEILLE",x,h-12,p);
        if (stepCount > 0) {
            float top=h*.88f;
            p.setStyle(Paint.Style.FILL); p.setColor(0xff081d32);
            c.drawRoundRect(w*.06f,top,w*.94f,h*.97f,8,8,p);
            p.setColor(cyan); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(w*.04f,22));
            String label=(stepIndex+1)+"/"+stepCount+"  "+reportStep;
            if (p.measureText(label)>w*.84f) p.setTextSize(p.getTextSize()*w*.84f/p.measureText(label));
            p.setAlpha((int)(100+155*reveal));
            c.drawText(label,x,top+(h*.09f+p.getTextSize())/2+(1-reveal)*8,p); p.setAlpha(255);
            line(c,w*.08f,h*.975f,w*.08f+w*.84f*(stepIndex+1)/stepCount,h*.975f,cyan,3);
        }
        postInvalidateOnAnimation();
    }
}
