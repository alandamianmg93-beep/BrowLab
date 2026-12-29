package com.browlab.app;

import java.util.Arrays;

/** Percentage along each side of the face from the midline to that ala.
 * Work in the roll-corrected plane. Match the centre of the rounded head
 * used in the measurement report, leaving all other stations unchanged. */
final class NasalSpacing {
    static final int MIN=50,MAX=130;
    final float[] offsets;
    final NaturalBrowContour[] curves=new NaturalBrowContour[2];
    final VisagismMapping.Side[] sides=new VisagismMapping.Side[2];
    final VisagismMapping.Plane plane;
    final int[] percent;
    final float[] alar=new float[2],goal=new float[2];

    private NasalSpacing(VisagismMapping.Landmarks lm,float[] base,int a,int b){
        percent=new int[]{a,b};
        offsets=Arrays.copyOf(base,40);
        for(int i=0;i<2;i++)sides[i]=VisagismMapping.side(lm,i);
        plane=VisagismMapping.plane(lm,sides[0],sides[1]);
    }
    static NasalSpacing fit(VisagismMapping.Landmarks lm,float[] base,int a,int b){
        if(lm==null||base==null||(base.length!=20&&base.length!=40))return null;
        NasalSpacing result=new NasalSpacing(lm,base,a,b);
        if(result.plane==null)return null;
        for(int i=0;i<2;i++)if(!result.place(lm,i))return null;
        return result;
    }
    private boolean place(VisagismMapping.Landmarks lm,int i){
        if(percent[i]<MIN||percent[i]>MAX)return false;
        VisagismMapping.Side side=sides[i];
        float sign=i==0?-1:1;
        alar[i]=plane.horizontal(side.point(side.alaU,side.alaV));
        if(!(sign*alar[i]>.04f*plane.span))return false;
        goal[i]=alar[i]*(percent[i]/100f);
        float[] x=new float[10],y=new float[10],v=new float[10];
        for(int j=0;j<10;j++){
            float[] q=lm.get(BrowReference.CHAINS[i][j]);
            if(!VisagismMapping.valid(q))return false;
            x[j]=q[0];y[j]=q[1];v[j]=offsets[10*i+j];
        }
        VisagismDesign.Input input=new VisagismDesign.Input(side,x,y,v);
        NaturalBrowContour old=input.curve(v,offsets,i);
        if(old==null)return false;
        float origin=plane.horizontal(side.point(0,old.center[0]));
        float step=plane.horizontal(side.point(1,old.center[0]))-origin;
        if(!(step*sign>.6f*side.eye.length))return false;
        float u=(goal[i]-origin)/step;
        // Invert all three possible cap insets in NaturalBrowContour.fit.
        float head=Math.max(u-.65f*old.radius[0],Math.max((u-.35f*old.u[1])/.65f,(u-.07f*old.u[4])/.93f));
        for(int j=4;j<=5;j++){
            int k=20+10*i+j;
            offsets[k]+=head-old.headLimit;
            if(!Float.isFinite(offsets[k])||Math.abs(offsets[k])>.35f)return false;
        }
        NaturalBrowContour c=input.curve(v,offsets,i);
        if(c==null||Math.abs(plane.horizontal(side.point(c.u[0],c.center[0]))-goal[i])>.0001f*plane.span)return false;
        for(int j=0;j<8;j+=2){
            float[] cap=c.headCap();
            if(sign*plane.horizontal(side.point(cap[j],cap[j+1]))<=.025f*plane.span)return false;
        }
        curves[i]=c;
        return true;
    }
    VisagismDesign.Plan override(VisagismDesign.Plan source,VisagismMapping.Landmarks lm){
        if(source==null||!BrowDesignHandoff.valid(offsets))return null;
        BrowDesignCriteria.Context prev=source.context;
        BrowDesignCriteria.Context ctx=BrowDesignCriteria.context(prev.baseline,prev.lip,prev.tailMode,prev.dynamic);
        if(ctx==null)return null;
        ctx.mapping=new StartMapping(prev.mapping,this,prev.baseline);
        System.arraycopy(curves,0,ctx.finalCurves,0,2);
        BrowConstruction.Result now=BrowConstruction.compute(lm,curves,prev.tailMode);
        BrowDesignCriteria.Assessment before=BrowDesignCriteria.evaluate(ctx,prev.baseline);
        BrowDesignCriteria.Assessment after=BrowDesignCriteria.evaluate(ctx,now);
        if(after==null||before==null||!after.valid)return null;
        return new VisagismDesign.Plan(offsets,source.observedOffsets,ctx,before,after,
            BrowDesignCriteria.score(ctx,before,before),BrowDesignCriteria.score(ctx,after,before),
            source.candidates,source.contrastSupported);
    }
}
