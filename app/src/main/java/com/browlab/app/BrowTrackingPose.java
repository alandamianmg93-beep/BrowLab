package com.browlab.app;

/** Determine which projected brow may be evaluated. Depth is MediaPipe's
 * relative estimate, not a calibrated 3D measurement or a visibility score. */
final class BrowTrackingPose {
    static final int NONE=0, A=1, B=2, BOTH=3;
    interface Depth { float get(int i); }
    private BrowTrackingPose(){}

    static int visible(VisagismMapping.Landmarks lm,Depth depth,float normalizedSpan){
        if(lm==null)return NONE;
        float[] nose=lm.get(1),top=lm.get(10),chin=lm.get(152);
        if(!VisagismMapping.valid(nose)||!VisagismMapping.valid(top)||!VisagismMapping.valid(chin))return NONE;
        float height=distance(top,chin);
        if(height<20)return NONE;
        float[][] mid=new float[2][];
        float[] width=new float[2],z={Float.NaN,Float.NaN};
        boolean[] valid=new boolean[2];
        for(int s=0;s<2;s++){
            float[] a=lm.get(BrowReference.INNER[s]),b=lm.get(BrowReference.OUTER[s]);
            if(!VisagismMapping.valid(a)||!VisagismMapping.valid(b))continue;
            width[s]=distance(a,b);mid[s]=BrowConstruction.mid(a,b);
            if(depth!=null)z[s]=(depth.get(BrowReference.INNER[s])+depth.get(BrowReference.OUTER[s]))*.5f;
            if(width[s]<Math.max(7,height*.035f)||width[s]>height*.55f)continue;
            valid[s]=true;
            for(int i:BrowReference.CHAINS[s]){
                float[] p=lm.get(i);
                if(!VisagismMapping.valid(p)||distance(p,mid[s])>height*.48f){valid[s]=false;break;}
            }
        }
        boolean frontal=valid[0]&&valid[1]&&VisagismMapping.plane(lm,VisagismMapping.side(lm,0),VisagismMapping.side(lm,1))!=null;
        if(!Float.isFinite(z[0])||!Float.isFinite(z[1])||!Float.isFinite(normalizedSpan)||normalizedSpan<=0)
            return frontal?BOTH:NONE;
        float dz=z[1]-z[0],threshold=Math.max(.018f,normalizedSpan*.16f);
        if(frontal&&Math.abs(dz)<threshold*1.35f)return BOTH;
        if(Math.abs(dz)<threshold||mid[0]==null||mid[1]==null)return NONE;
        int near=dz>0?0:1,far=1-near;
        if(!valid[near])return NONE;
        // The estimated nearer eye must not strongly contradict image evidence.
        // Reject a confident-looking hallucinated or folded far-side contour.
        if(width[far]>0&&width[near]<width[far]*.70f)return NONE;
        float nearNose=distance(nose,mid[near]),farNose=distance(nose,mid[far]);
        if(nearNose<farNose-height*.075f)return NONE;
        return 1<<near;
    }
    static float distance(float[] a,float[] b){return (float)Math.hypot(a[0]-b[0],a[1]-b[1]);}
}
