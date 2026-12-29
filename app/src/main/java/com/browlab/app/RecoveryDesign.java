package com.browlab.app;

import java.util.Arrays;

/** Session-only reference. No coordinates from a different face are copied. */
final class RecoveryDesign {
    final int intensity;
    final NaturalBrowContour[] reference;
    RecoveryDesign(int amount,NaturalBrowContour[] source){
        if(amount<0||amount>100||source!=null&&(source.length!=2||source[0]==null||source[1]==null))
            throw new IllegalArgumentException();
        intensity=amount;reference=source==null?null:source.clone();
    }
    String label(){
        return (reference==null?"Recuperación natural":"Mi referencia")+" · "+intensity+" %";
    }
    private static float arch(NaturalBrowContour c,int j){
        float t=(c.u[j]-c.u[0])/(c.u[4]-c.u[0]);
        return c.center[j]-c.center[0]-t*(c.center[4]-c.center[0]);
    }
    private static float bound(float d,float max){return Math.max(-max,Math.min(max,d));}
    VisagismDesign.Plan apply(VisagismDesign.Plan p,VisagismDesign.Input[] raw,VisagismMapping.Landmarks lm){
        if(p==null||!p.contrastSupported||p.style!=0||raw==null||raw.length!=2)return null;
        float[] out=p.offsets.clone();
        float mix=intensity/100f;
        BrowDesignCriteria.Context prior=p.context;
        BrowDesignCriteria.Context ctx=BrowDesignCriteria.context(prior.baseline,prior.lip,prior.tailMode,prior.dynamic);
        if(ctx==null)return null;
        ctx.mapping=prior.mapping;
        for(int side=0;side<2;side++){
            int base=side*10;
            NaturalBrowContour original=prior.baseline.curve[side],design=p.curve(side);
            for(int j=1;j<=3;j++){
                int top=base+4-j,bottom=base+5+j;
                float shift=design.center[j]-original.center[j];
                float radius=design.radius[j];
                if(reference!=null){
                    // Average the two references so mirrored selfies cannot exchange asymmetries.
                    float archTarget=(arch(reference[0],j)+arch(reference[1],j))*.5f;
                    float widthTarget=(reference[0].radius[j]+reference[1].radius[j])*.5f;
                    shift=.35f*shift+.65f*bound(archTarget-arch(original,j),.046f);
                    radius=.35f*radius+.65f*widthTarget;
                }else{
                    // Smooth isolated pinches without erasing the natural arch.
                    radius=Math.max(radius,(original.radius[j-1]+original.radius[j+1])*.5f);
                }
                shift=mix*bound(shift,.03f);
                // Enclose both observed edges at these stations. Do not infer individual hairs.
                float expansion=Math.max(Math.abs(shift),mix*bound(radius-original.radius[j],.04f));
                out[top]=Math.max(-.12f,p.observedOffsets[top]+shift-expansion);
                out[bottom]=Math.min(.12f,p.observedOffsets[bottom]+shift+expansion);
            }
            if(!BrowDesignHandoff.valid(out))return null;
            ctx.finalCurves[side]=raw[side].curve(Arrays.copyOfRange(out,base,base+10),out,side);
            if(ctx.finalCurves[side]==null)return null;
        }
        BrowConstruction.Result result=BrowConstruction.compute(lm,ctx.finalCurves,ctx.tailMode);
        BrowDesignCriteria.Assessment review=BrowDesignCriteria.evaluate(ctx,result);
        if(review==null||!review.valid)return null;
        return new VisagismDesign.Plan(out,p.observedOffsets,ctx,p.before,review,p.initialCost,
            BrowDesignCriteria.score(ctx,review,p.before),p.candidates,true);
    }
}
