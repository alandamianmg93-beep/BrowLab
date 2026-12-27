package com.browlab.app;

/**
 * Local, conservative luminance evidence in a narrow eyebrow region. This is NOT
 * a hair segmentation model: shadows, makeup and pigmentation can be confused.
 * Never return a proposal when the central three stations lack consistent signal.
 */
final class PhotoBrowEvidence {
    interface Luminance { float at(float x, float y); }
    private static final float STEP=.0125f;
    private PhotoBrowEvidence() {}

    /** Ten vertical offsets in eye-width units, or null if evidence is weak. */
    static float[] estimate(BrowReference eye,float[] x,float[] y,Luminance image) {
        if (eye==null || eye.length<45 || eye.inspect(x,y)==null || image==null) return null;
        float[] offsets=new float[10];
        for(int j=1;j<=3;j++) {
            int k=9-j;
            float ut=eye.u(x[j]-eye.x,y[j]-eye.y), ub=eye.u(x[k]-eye.x,y[k]-eye.y);
            float top=eye.v(x[j]-eye.x,y[j]-eye.y), bottom=eye.v(x[k]-eye.x,y[k]-eye.y);
            if(bottom-top<.06f || bottom-top>.55f) return null;
            float u=(ut+ub)*.5f, middle=(top+bottom)*.5f;
            float margin=.14f;
            float lo=top-margin, hi=bottom+margin;
            float skinTop=sample(eye,image,u,lo), skinBottom=sample(eye,image,u,hi);
            if(!Float.isFinite(skinTop) || !Float.isFinite(skinBottom) ||
                    Math.abs(skinTop-skinBottom)>38 || Math.min(skinTop,skinBottom)<35) return null;
            float skin=Math.min(skinTop,skinBottom);
            int n=(int)((hi-lo)/STEP)+1;
            int bestStart=-1,bestEnd=-1,start=-1;
            float bestScore=-1;
            for(int i=0;i<=n;i++) {
                float v=lo+i*STEP;
                float val=i<n?sample(eye,image,u,v):Float.NaN;
                if(i<n && !Float.isFinite(val)) return null;
                boolean dark=i<n && skin-val>=Math.max(18,skin*.13f);
                if(dark && start<0) start=i;
                if(!dark && start>=0) {
                    int end=i-1; float width=(end-start+1)*STEP;
                    float vc=lo+(start+end)*STEP*.5f;
                    float score=width-Math.abs(vc-middle)*.75f;
                    if(start>0 && end<n-1 && width>=.065f && width<=.42f &&
                            Math.abs(vc-middle)<=.12f && score>bestScore) {
                        bestStart=start; bestEnd=end; bestScore=score;
                    }
                    start=-1;
                }
            }
            if(bestStart<0) return null;
            float observedTop=lo+bestStart*STEP, observedBottom=lo+bestEnd*STEP;
            // Preserve the observed band, with capped adjustments. Never promise a
            // pixel-accurate removal boundary or create a different arch.
            if(Math.abs(observedTop-top)>.12f || Math.abs(observedBottom-bottom)>.12f) return null;
            offsets[j]=observedTop-top;
            offsets[k]=observedBottom-bottom;
        }
        // The extremes are often sparse and low confidence; retain the original
        // start/end and let the curve's head rounding and tail taper shape them.
        float[] xx=x.clone(), yy=y.clone();
        for(int i=0;i<10;i++) {
            xx[i]+=eye.projectX(0,offsets[i]);
            yy[i]+=eye.projectY(0,offsets[i]);
        }
        return NaturalBrowContour.fit(eye,xx,yy)==null?null:offsets;
    }

    private static float sample(BrowReference eye,Luminance image,float u,float v) {
        float sum=0;
        for(int k=-2;k<=2;k++) {
            float uu=u+k*.018f;
            float value=image.at(eye.x+eye.projectX(uu,v),eye.y+eye.projectY(uu,v));
            if(!Float.isFinite(value)||value<0||value>255) return Float.NaN;
            sum+=value;
        }
        return sum/5;
    }
}
