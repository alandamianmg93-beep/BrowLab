package com.browlab.app;

/**
 * Builds a continuous, non-crossing eyebrow outline in the local eye coordinate
 * system. Input points are observations (or manually reviewed adjustments), not
 * hair segmentation. At each station center and half-width are fitted together,
 * so the upper/lower edges never cross. Cubic control widths stay nonnegative.
 */
final class NaturalBrowContour {
    static final int STATIONS = 5;
    final float[] u, center, radius, centerSlope, radiusSlope;
    final float headLimit;

    private NaturalBrowContour(float[] u, float[] c, float[] r, float headLimit) {
        this.u = u; center = c; radius = r; this.headLimit = headLimit;
        centerSlope = slopes(u,c);
        radiusSlope = slopes(u,r);
    }

    static NaturalBrowContour fit(BrowReference eye, float[] x, float[] y) {
        if (eye == null || eye.inspect(x,y) == null) return null;
        float[] u = new float[STATIONS], c = new float[STATIONS], r = new float[STATIONS];
        for (int j=0;j<STATIONS;j++) {
            int top = 4-j, bottom = 9-top;
            float ut = eye.u(x[top]-eye.x,y[top]-eye.y);
            float ub = eye.u(x[bottom]-eye.x,y[bottom]-eye.y);
            float vt = eye.v(x[top]-eye.x,y[top]-eye.y);
            float vb = eye.v(x[bottom]-eye.x,y[bottom]-eye.y);
            u[j] = (ut+ub)*.5f;
            c[j] = (vt+vb)*.5f;
            r[j] = (vb-vt)*.5f;
            if (j>0 && u[j]-u[j-1] < .025f) return null;
            if (r[j] < .008f || r[j] > .50f) return null;
        }
        float span=u[4]-u[0];
        if (span < .45f || span > 2.2f) return null;
        // Round the beginning inside the detected extent; don't add a square cap.
        float head=u[0];
        u[0] += Math.min(Math.min(r[0]*.65f,(u[1]-u[0])*.35f),span*.07f);
        // A tapered tail ends at one point, not a vertical closing segment.
        r[4]=0;
        return new NaturalBrowContour(u,c,r,head);
    }

    // User-selected cosmetic variants. Preserve the rounded head, all horizontal
    // stations and the tip. Always start from the current unstyled contour.
    NaturalBrowContour styled(int mode){
        if(mode==BrowStyle.NATURAL)return this;
        if(!BrowStyle.valid(mode))throw new IllegalArgumentException();
        float[] c=center.clone(),r=radius.clone();
        for(int i=1;i<4;i++){
            float t=(u[i]-u[0])/(u[4]-u[0]);
            float chord=center[0]+t*(center[4]-center[0]);
            if(mode==BrowStyle.MASCULINE){
                c[i]+=Math.max(-.038f,Math.min(.038f,.30f*(chord-center[i])));
                r[i]=Math.min(.5f,r[i]+Math.min(.018f,r[i]*.125f));
            }else{
                float dist=(t-.65f)/.26f;
                float lift=Math.min(.055f,.52f*radius[0])*(float)Math.exp(-dist*dist);
                c[i]-=lift;
                r[i]=Math.max(.008f,r[i]*(1-.16f*t));
            }
        }
        return new NaturalBrowContour(u.clone(),c,r,headLimit);
    }

    /** Shape-preserving PCHIP tangents; extrema are not amplified. */
    private static float[] slopes(float[] x, float[] y) {
        int n=x.length;
        float[] d=new float[n-1], m=new float[n];
        for (int i=0;i<n-1;i++) d[i]=(y[i+1]-y[i])/(x[i+1]-x[i]);
        m[0]=d[0]; m[n-1]=d[n-2];
        for (int i=1;i<n-1;i++) {
            if (d[i-1]*d[i] <= 0) m[i]=0;
            else {
                float h0=x[i]-x[i-1], h1=x[i+1]-x[i];
                float w1=2*h1+h0,w2=h1+2*h0;
                m[i]=(w1+w2)/(w1/d[i-1]+w2/d[i]);
            }
        }
        return m;
    }

    /** Bezier coordinates in eye units, from the first station toward the second. */
    float[] segment(int i, boolean upper) {
        float h=(u[i+1]-u[i])/3f, s=upper?-1:1;
        float r1=Math.max(0,radius[i]+radiusSlope[i]*h);
        float r2=Math.max(0,radius[i+1]-radiusSlope[i+1]*h);
        // Make the head tangents horizontal in local x to join the rounded cap.
        float c1=center[i]+centerSlope[i]*h;
        if (i==0) { r1=radius[i]; c1=center[i]; }
        return new float[]{u[i],center[i]+s*radius[i],
                u[i]+h,c1+s*r1,
                u[i+1]-h,center[i+1]-centerSlope[i+1]*h+s*r2,
                u[i+1],center[i+1]+s*radius[i+1]};
    }

    /** Rounded head, from lower edge back to upper edge. */
    float[] headCap() {
        return new float[]{u[0],center[0]+radius[0],headLimit,center[0]+radius[0],
                headLimit,center[0]-radius[0],u[0],center[0]-radius[0]};
    }
}
