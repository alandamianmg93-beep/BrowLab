package com.browlab.app;

/**
 * Bounded cosmetic proposal optimisation evaluated against the same 15
 * construction references drawn in the visor. No reference photo or beauty
 * score. Candidate changes are constrained to observed central contrast
 * bands. Ends are unchanged without stronger evidence.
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
            return curve(offsets,null,0);
        }
        NaturalBrowContour curve(float[] offsets,float[] all,int side){
            if(map==null||offsets==null||offsets.length!=10)return null;
            float[] xx=x.clone(),yy=y.clone();
            for(int j=0;j<10;j++) {
                float du=all!=null&&all.length==40?all[20+side*10+j]:0;
                xx[j]+=map.eye.projectX(du,offsets[j]); yy[j]+=map.eye.projectY(du,offsets[j]);
            }
            return NaturalBrowContour.fit(map.eye,xx,yy);
        }
        float bandWidth(int j) {
            int k=9-j;
            BrowReference e=map.eye;
            return e.v(x[k]-e.x,y[k]-e.y)+observed[k]-e.v(x[j]-e.x,y[j]-e.y)-observed[j];
        }
    }

    static final class Plan {
        final float[] offsets,observedOffsets;
        final BrowDesignCriteria.Context context;
        final BrowDesignCriteria.Assessment before,after;
        final float initialCost,finalCost;
        final int candidates;
        final boolean contrastSupported;
        int style=BrowStyle.NATURAL;
        Plan styled(int mode,VisagismMapping.Landmarks lm){
            if(mode==style)return this;
            if(style!=BrowStyle.NATURAL||!BrowStyle.valid(mode))return null;
            BrowDesignCriteria.Context ctx=BrowDesignCriteria.context(context.baseline,context.lip,context.tailMode,context.dynamic);
            if(ctx==null)return null;
            ctx.mapping=context.mapping;
            for(int i=0;i<2;i++)ctx.finalCurves[i]=curve(i).styled(mode);
            BrowConstruction.Result now=BrowConstruction.compute(lm,ctx.finalCurves,ctx.tailMode);
            BrowDesignCriteria.Assessment review=BrowDesignCriteria.evaluate(ctx,now);
            if(review==null||!review.valid)return null;
            Plan out=new Plan(offsets,observedOffsets,ctx,before,review,initialCost,
                    BrowDesignCriteria.score(ctx,review,before),candidates,contrastSupported);
            out.style=mode;return out;
        }
        Plan(float[] offsets,float[] observedOffsets,BrowDesignCriteria.Context ctx,BrowDesignCriteria.Assessment before,
             BrowDesignCriteria.Assessment after,float start,float end,int candidates,boolean contrastSupported){
            this.offsets=offsets.clone();this.observedOffsets=observedOffsets.clone();context=ctx;this.before=before;this.after=after;
            initialCost=start;finalCost=end;this.candidates=candidates;this.contrastSupported=contrastSupported;
        }
        NaturalBrowContour curve(int side){
            return context.finalCurves[side];
        }
        String changes(){
            if(context.mapping==null)return "";
            StringBuilder out=new StringBuilder(BrowStyle.DESCRIPTIONS[style]).append("\n").append(context.mapping.explanation);
            for(int i=0;i<2;i++){
                NaturalBrowContour b=context.baseline.curve[i],c=curve(i);
                out.append(String.format(java.util.Locale.US,"\n%s · inicio %+.1f%%, cola %+.1f%%, grosor medio %+.1f%%.",
                    i==0?"A":"B",100*(c.headLimit-b.headLimit),100*(c.u[4]-b.u[4]),
                    100*(VisagismMapping.width(c)/VisagismMapping.width(b)-1)));
            }
            return out.append("\nInicio y cola en anchos de ojo (+ hacia la sien, − hacia la nariz). Grosor frente a la referencia.").toString();
        }
        String audit(){return changes()+"\nBúsqueda determinista: "+candidates+" alternativas válidas evaluadas.\n"
            +BrowDesignCriteria.report(context,before,after,contrastSupported);}
    }
    private static final class Candidate {
        final float[] fraction,offsets;
        final BrowDesignCriteria.Assessment assessment;
        final float score;
        Candidate(float[] f,float[] out,BrowDesignCriteria.Assessment a,float score){
            fraction=f.clone();offsets=out;assessment=a;this.score=score;
        }
    }
    private static final class Search {
        final Input[] in;
        final VisagismMapping.Plane plane;
        final VisagismMapping.Side[] sides;
        final float[] forehead,lip;
        final int tailMode;
        final float[] limits=new float[20];
        final BrowDesignCriteria.Context context;
        BrowDesignCriteria.Assessment baseline;
        int validCount;
        Search(Input a,Input b,VisagismMapping.Plane p,float[] forehead,float[] lip,int tail,float dynamic){
            in=new Input[]{a,b};plane=p;sides=new VisagismMapping.Side[]{a.map,b.map};
            this.forehead=forehead;this.lip=lip;tailMode=tail;
            for(int side=0;side<2;side++)for(int j=1;j<=3;j++){
                float width=in[side].bandWidth(j);
                float max=Float.isFinite(width)?Math.max(0,Math.min(.028f,width*.08f)):0;
                limits[side*10+j]=limits[side*10+9-j]=max;
            }
            NaturalBrowContour[] original={a.curve(a.observed),b.curve(b.observed)};
            BrowConstruction.Result construction=BrowConstruction.compute(plane,sides,original,forehead,lip,tailMode);
            context=BrowDesignCriteria.context(construction,lip,tailMode,dynamic);
            baseline=BrowDesignCriteria.evaluate(context,construction);
        }
        Candidate evaluate(float[] fraction){
            float[] offsets=new float[context.mapping==null?20:40];
            float displacement=0;
            for(int i=0;i<20;i++){
                float f=fraction[i];if(!Float.isFinite(f)||f<0||f>1)return null;
                int j=i%10;
                float delta=f*limits[i]*(j<5?1:-1);
                offsets[i]=in[i/10].observed[j]+delta;displacement+=delta*delta;
            }
            if(context.mapping!=null)for(int side=0;side<2;side++)for(int j=0;j<10;j++){
                float du=context.mapping.shift(side,j,fraction[20+2*side],fraction[21+2*side]);
                offsets[20+side*10+j]=du;
                displacement+=.04f*du*du;
            }
            if(!BrowDesignHandoff.valid(offsets))return null;
            NaturalBrowContour[] curves={in[0].curve(java.util.Arrays.copyOfRange(offsets,0,10),offsets,0),
                in[1].curve(java.util.Arrays.copyOfRange(offsets,10,20),offsets,1)};
            BrowConstruction.Result result=BrowConstruction.compute(plane,sides,curves,forehead,lip,tailMode);
            BrowDesignCriteria.Assessment measured=BrowDesignCriteria.evaluate(context,result);
            float score=BrowDesignCriteria.score(context,measured,baseline)+.48f*displacement;
            if(!Float.isFinite(score))return null;
            validCount++;return new Candidate(fraction,offsets,measured,score);
        }
        Candidate move(Candidate best,int i,int j,float step){
            if((i<20&&limits[i]<=0)||(j>=0&&j<20&&limits[j]<=0))return best;
            float[] v=best.fraction.clone();
            v[i]=Math.max(0,Math.min(1,v[i]+step));
            if(j>=0)v[j]=Math.max(0,Math.min(1,v[j]+step));
            if(v[i]==best.fraction[i]&&(j<0||v[j]==best.fraction[j]))return best;
            Candidate next=evaluate(v);
            return next!=null&&next.score<best.score-1e-8f?next:best;
        }
    }
    // Legacy pure geometry entry point retained for callers and tests. The
    // photo path passes the actual Cupid landmark as well as the tail method.
    static float[] optimise(Input a,Input b,VisagismMapping.Plane plane){
        Plan p=plan(a,b,plane,null,null,BrowConstruction.NASAL,Float.NaN,true);
        return p==null?null:p.offsets.clone();
    }
    static Plan plan(Input a,Input b,VisagismMapping.Landmarks lm,int tail,float dynamic){
        if(a==null||b==null||lm==null)return null;
        return plan(a,b,VisagismMapping.plane(lm,a.map,b.map),lm.get(10),lm.get(0),tail,dynamic,true);
    }
    /** An explicitly separate, photo-only geometric simulation. No observed
     * hair band is inferred: the optimizer starts from model landmarks. */
    static Plan geometryPreview(Input a,Input b,VisagismMapping.Landmarks lm,int tail,float dynamic){
        if(a==null||b==null||lm==null)return null;
        Input ga=new Input(a.map,a.x,a.y,new float[10]),gb=new Input(b.map,b.x,b.y,new float[10]);
        return plan(ga,gb,VisagismMapping.plane(lm,ga.map,gb.map),lm.get(10),lm.get(0),tail,dynamic,false);
    }
    private static Plan plan(Input a,Input b,VisagismMapping.Plane plane,float[] forehead,float[] lip,int tail,float dynamic,boolean contrastSupported){
        if(a==null||b==null||plane==null||a.observed==null||b.observed==null
            ||a.observed.length!=10||b.observed.length!=10)return null;
        Search search=new Search(a,b,plane,forehead,lip,tail,dynamic);
        return optimize(search,contrastSupported);
    }
    static Plan adaptive(Input a,Input b,VisagismMapping.Landmarks lm,int tail,float dynamic,int mode,BrowTexture[] texture){
        if(a==null||b==null||lm==null||mode<0||mode>4)return null;
        VisagismMapping.Plane p=VisagismMapping.plane(lm,a.map,b.map);
        if(p==null)return null;
        Search search=new Search(a,b,p,lm.get(10),lm.get(0),tail,dynamic);
        if(search.context==null)return null;
        search.context.mapping=new StartMapping(search.context.baseline,lm,mode,search.context,texture);
        if(mode==StartMapping.BRIDGE&&!search.context.mapping.bridgeAvailable)return null;
        search.baseline=BrowDesignCriteria.evaluate(search.context,search.context.baseline);
        return optimize(search,texture!=null);
    }
    private static Plan optimize(Search search,boolean contrastSupported){
        if(search.baseline==null||!search.baseline.valid)return null;
        Candidate start=search.evaluate(new float[24]);
        if(start==null)return null;
        Candidate best=start;
        // Coarse-to-fine search in both directions, including paired moves:
        // central width changes, corresponding stations on both brows and
        // adjacent edges. All candidates remain inside measured bands.
        for(float step:new float[]{.5f,.25f,.125f}){
            for(int pass=0;pass<2;pass++){
                if(search.context.mapping!=null){
                    for(int j=20;j<24;j++){
                        best=search.move(best,j,-1,step);best=search.move(best,j,-1,-step);
                    }
                    best=search.move(best,20,22,step);best=search.move(best,21,23,step);
                }
                for(int i=0;i<20;i++)if(search.limits[i]>0){
                    best=search.move(best,i,-1,step);best=search.move(best,i,-1,-step);
                }
                for(int side=0;side<2;side++)for(int j=1;j<=3;j++){
                    int i=side*10+j,k=side*10+9-j;
                    best=search.move(best,i,k,step);best=search.move(best,i,k,-step);
                    if(j<3){
                        best=search.move(best,i,i+1,step);best=search.move(best,i,i+1,-step);
                        best=search.move(best,k,k-1,step);best=search.move(best,k,k-1,-step);
                    }
                }
                for(int i=1;i<=8;i++)if(search.limits[i]>0){
                    best=search.move(best,i,i+10,step);best=search.move(best,i,i+10,-step);
                }
            }
        }
        // Keep the contrast reference instead of presenting a numerically tiny
        // improvement as a recommendation. This threshold is an engineering
        // choice, not a validated perceptual threshold.
        if(start.score-best.score<.000002f)best=start;
        for(int side=0;side<2;side++)search.context.finalCurves[side]=search.in[side].curve(
                java.util.Arrays.copyOfRange(best.offsets,side*10,side*10+10),best.offsets,side);
        return new Plan(best.offsets,start.offsets,search.context,start.assessment,best.assessment,start.score,best.score,search.validCount,contrastSupported);
    }
}
