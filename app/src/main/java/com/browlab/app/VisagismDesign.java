package com.browlab.app;

/**
 * Bounded cosmetic proposal optimisation on photo-observed central contrast
 * bands. No reference photo, template, or fixed beauty score. Candidate widths
 * can only shrink slightly inside the measured bands, never extend into
 * unobserved areas. Ends are deliberately unchanged (insufficient hair data).
 * The score is an engineering heuristic, not a validated attractiveness model.
 */
final class VisagismDesign {
    private VisagismDesign() {}

    static final class Input {
        final VisagismMapping.Side map;
        final float[] x,y,observed;
        Input(VisagismMapping.Side m,float[] x,float[] y,float[] observed){
            map=m;this.x=x;this.y=y;this.observed=observed;
        }
        NaturalBrowContour curve(float[] offsets) {
            if(map==null||offsets==null||offsets.length!=10)return null;
            float[] xx=x.clone(),yy=y.clone();
            for(int j=0;j<10;j++) {
                xx[j]+=map.eye.projectX(0,offsets[j]); yy[j]+=map.eye.projectY(0,offsets[j]);
            }
            return NaturalBrowContour.fit(map.eye,xx,yy);
        }
        float bandWidth(int j) {
            int k=9-j;
            BrowReference e=map.eye;
            return e.v(x[k]-e.x,y[k]-e.y)+observed[k]-e.v(x[j]-e.x,y[j]-e.y)-observed[j];
        }
    }

    static float[] optimise(Input a,Input b,VisagismMapping.Plane plane) {
        if(a==null||b==null||plane==null||a.observed==null||b.observed==null) return null;
        Input[] in={a,b};
        float[][] result={a.observed.clone(),b.observed.clone()};
        NaturalBrowContour[] original={a.curve(result[0]),b.curve(result[1])};
        if(original[0]==null||original[1]==null)return null;
        NaturalBrowContour[] current=original.clone();
        // Search 12 independent edge adjustments, three small passes.
        // Only move a central edge inwards, up to 8% of its observed band per edge.
        float best=score(in,result,current,original,plane);
        for(int pass=0;pass<3;pass++) for(int s=0;s<2;s++) for(int j=1;j<=3;j++) {
            float limit=Math.min(.028f,in[s].bandWidth(j)*.08f);
            if(limit<=0) continue;
            for(int k:new int[]{j,9-j}) {
                float dir=k==j?1:-1;
                float previous=result[s][k];
                float value=previous+dir*limit/3;
                if(Math.abs(value-in[s].observed[k])>limit+.00001f || Math.abs(value)>.12f)continue;
                result[s][k]=value;
                NaturalBrowContour old=current[s],candidate=in[s].curve(result[s]);
                if(candidate==null){result[s][k]=previous;continue;}
                current[s]=candidate;
                float next=score(in,result,current,original,plane);
                if(next<best-1e-7f)best=next;
                else { current[s]=old;result[s][k]=previous; }
            }
        }
        float[] out=new float[20];
        System.arraycopy(result[0],0,out,0,10); System.arraycopy(result[1],0,out,10,10);
        return BrowDesignHandoff.valid(out)?out:null;
    }

    private static float score(Input[] in,float[][] off,NaturalBrowContour[] c,
                               NaturalBrowContour[] original,VisagismMapping.Plane plane) {
        float cost=0;
        for(int s=0;s<2;s++){
            NaturalBrowContour now=c[s],base=original[s];
            VisagismMapping.Side ref=in[s].map;
            float[] peak=VisagismMapping.apex(now,ref.eye,plane);
            // Prefer an outer arch, without forcing one onto a naturally flat brow.
            if(VisagismMapping.lift(base,ref,plane)>.035f) {
                float d=VisagismMapping.intervalDistance(peak[0],ref.archMin(plane,peak[1]),ref.archMax(plane,peak[1]));
                cost+=(ref.irisUsable?.08f:.035f)*d*d;
            }
            // A long projected face may favour a slightly flatter line. The ratio
            // is advisory; never raise the brow or manufacture missing hairs.
            float flatten=Float.isFinite(plane.aspect)?Math.max(0,Math.min(.15f,(plane.aspect-1.35f)*.35f)):0;
            float desired=VisagismMapping.lift(base,ref,plane)*(1-flatten);
            float dl=VisagismMapping.lift(now,ref,plane)-desired;
            cost+=dl*dl*.35f;
            // Encourage an even body without enforcing equal thickness through the taper.
            float body=now.radius[1]-now.radius[2];
            float widen=Math.max(0,now.radius[3]-now.radius[2]);
            cost+=.12f*body*body+.08f*widen*widen;
            // Penalise sudden changes in the upper/lower tangent across the body.
            for(int j=1;j<4;j++) {
                float a=(now.center[j]-now.center[j-1])/(now.u[j]-now.u[j-1]);
                float b=(now.center[j+1]-now.center[j])/(now.u[j+1]-now.u[j]);
                float curvature=a-b;
                cost+=.0025f*curvature*curvature;
            }
            for(int j=0;j<10;j++) {
                float d=off[s][j]-in[s].observed[j];
                cost+=d*d*.6f;
            }
        }
        // Soft matching in eye units, not forced reflection of the other side.
        float dw=VisagismMapping.width(c[0])-VisagismMapping.width(c[1]);
        float dh=VisagismMapping.lift(c[0],in[0].map,plane)-VisagismMapping.lift(c[1],in[1].map,plane);
        return cost+.10f*dw*dw+.08f*dh*dh;
    }
}
