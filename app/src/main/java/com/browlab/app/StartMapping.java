package com.browlab.app;

import java.util.Locale;

/** Projected guide heights are evaluated in the same roll-corrected eye plane.
 * Bridge samples are proxies on the upper sidewalls of the canonical mesh.
 * These weights and movement caps are cosmetic heuristics in eye widths. */
final class StartMapping {
    static final int AUTO=0, CLASSIC=1, BRIDGE=2, EYE=3, COMBINED=4;
    static final String[] NAMES={"Automático adaptativo","Clásico · aletas","Puente nasal","Ocular · lagrimales","Combinado"};
    static final int[][] BRIDGE_POINTS={{245,188},{465,412}};
    final int mode;
    final float[] goal=new float[2], delta=new float[2], tip=new float[2], bridge=new float[2];
    final String explanation;
    final boolean bridgeAvailable;
    int[] manual;
    StartMapping(StartMapping previous,NasalSpacing adjustment,BrowConstruction.Result base){
        mode=previous.mode;bridgeAvailable=previous.bridgeAvailable;
        manual=adjustment.percent.clone();
        for(int i=0;i<2;i++){
            goal[i]=adjustment.curves[i].headLimit;
            delta[i]=goal[i]-base.curve[i].headLimit;
            tip[i]=previous.tip[i];bridge[i]=previous.bridge[i];
        }
        explanation=manualLabel()+"\n100 % alinea cada centro de inicio con su aleta nasal. "
            +"La zona añadida puede necesitar relleno. Este ajuste manual sustituye el inicio calculado.";
    }
    String manualLabel(){
        return manual==null?NAMES[mode]:"Entrecejo manual · A "+manual[0]+" % · B "+manual[1]+" %";
    }
    static float[] bridge(VisagismMapping.Landmarks lm,int s,VisagismMapping.Plane p,VisagismMapping.Side r){
        float[] a=lm.get(BRIDGE_POINTS[s][0]),b=lm.get(BRIDGE_POINTS[s][1]);
        if(!VisagismMapping.valid(a)||!VisagismMapping.valid(b))return null;
        float[] q=BrowConstruction.mid(a,b);
        float inner=p.horizontal(r.point(0,0)),h=p.horizontal(q);
        if(Math.abs(inner)<1||h/inner<.12f||h/inner>1.07f||
           Math.abs(p.vertical(q))>p.span*.38f||BrowTrackingPose.distance(a,b)>.25f*p.span)return null;
        return q;
    }
    static float limit(float v,float cap){return Math.max(-cap,Math.min(cap,v));}
    static float local(VisagismMapping.Side r,VisagismMapping.Plane p,float[] q,float v){
        return r.verticalAt(p,r.eye.u(q[0]-r.eye.x,q[1]-r.eye.y),r.eye.v(q[0]-r.eye.x,q[1]-r.eye.y),v);
    }
    StartMapping(BrowConstruction.Result c,VisagismMapping.Landmarks lm,int method,
                 BrowDesignCriteria.Context ctx,BrowTexture[] texture){
        mode=method;
        StringBuilder sb=new StringBuilder(NAMES[mode]).append(" · inicio de cejas\n");
        boolean available=true;
        for(int i=0;i<2;i++){
            VisagismMapping.Side r=c.side[i]; NaturalBrowContour curve=c.curve[i];
            float v=curve.center[0],head=curve.headLimit;
            float[] q=bridge(lm,i,c.plane,r);
            float b=q==null?Float.NaN:local(r,c.plane,q,v);
            bridge[i]=b;available&=Float.isFinite(b);
            float a=r.verticalAt(c.plane,r.alaU,r.alaV,v),e=r.verticalAt(c.plane,0,0,v);
            float weighted=0,sum=0;int favored=0;float best=-1;
            float[] refs={a,b,e};
            BrowTexture evidence=texture==null?null:texture[i];
            float origin=evidence!=null&&Float.isFinite(evidence.first)?evidence.first:head;
            for(int j=0;j<3;j++){
                if(!Float.isFinite(refs[j])||(mode!=AUTO&&mode!=COMBINED&&mode!=j+1))continue;
                float w=1;
                if(mode==AUTO){
                    float d=(refs[j]-origin)/.13f;
                    w=1/(1+d*d);
                    if(j==0)w/=1+Math.abs(c.alarGap-c.canthal)/c.canthal;
                    if(j==1)w*=.85f;
                }
                if(w>best){best=w;favored=j+1;}
                weighted+=w*refs[j];sum+=w;
            }
            goal[i]=sum>0?weighted/sum:head;
            float d=limit(goal[i]-head,.090f);
            int tailRef=ctx.tailReference[i];
            float[] t=tailRef<0?null:BrowConstruction.tailFrom(r,tailRef==BrowConstruction.CUPID?
                    ctx.lip:r.point(r.alaU,r.alaV),curve.center[4]);
            float end=t==null?0:limit(r.eye.u(t[0]-r.eye.x,t[1]-r.eye.y)-curve.u[4],.055f);
            // For a measured plan, only move a boundary into corroborated coverage.
            if(texture!=null){
                d=evidence.supportedShift(head,d,true);
                end=evidence.supportedShift(curve.u[4],end,false);
            }
            delta[i]=d;tip[i]=end;
            sb.append(i==0?"A · ":"B · ");
            if(mode==AUTO)sb.append("Mayor peso en ").append(NAMES[favored]).append(". ");
            if(q==null)sb.append("Puente sin referencia fiable. ");
            sb.append(String.format(Locale.US,"Objetivo a %.1f%% del ancho ocular hacia %s. ",
                    Math.abs(goal[i]-head)*100,goal[i]<head?"el centro":"la sien"));
            if(mode==AUTO)sb.append(evidence!=null&&Float.isFinite(evidence.first)?
                    "Se priorizó la cercanía al inicio con contraste. ":"Se priorizó la cercanía al inicio anatómico. ");
            sb.append('\n');
        }
        bridgeAvailable=available;
        explanation=sb.append("Se limita el desplazamiento según la geometría y la evidencia disponible.").toString();
    }
    float shift(int side,int j,float headFraction,float tailFraction){
        int station=Math.min(j,9-j);
        switch(station){
            case 4:return delta[side]*headFraction;
            case 3:return delta[side]*headFraction*.40f;
            case 2:return .12f*(delta[side]*headFraction+tip[side]*tailFraction);
            case 1:return tip[side]*tailFraction*.43f;
            default:return tip[side]*tailFraction;
        }
    }
}
