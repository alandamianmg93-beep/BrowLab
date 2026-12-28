package com.browlab.app;

import java.util.Locale;

/** Two-condition observation with pose and stability checks. This does not
 * identify bone position, diagnose muscle activity, or validate user identity. */
final class BrowRelaxationCheck {
    enum State { IDLE, OPEN, CLOSED, DONE, EXPIRED }
    static final int[][] LIDS={{159,145},{386,374}};
    static final long STAGE_MS=12_000,STABLE_MS=220;
    static final class Sample {
        final float span,hx,hy,noseH,noseV,eyeRatio;
        final float[] aperture,levels;
        Sample(float span,float hx,float hy,float noseH,float noseV,float eyeRatio,float[] ap,float[] levels){
            this.span=span;this.hx=hx;this.hy=hy;this.noseH=noseH;this.noseV=noseV;this.eyeRatio=eyeRatio;
            aperture=ap;this.levels=levels;
        }
        static Sample from(VisagismMapping.Landmarks lm){
            VisagismMapping.Side a=VisagismMapping.side(lm,0),b=VisagismMapping.side(lm,1);
            VisagismMapping.Plane p=VisagismMapping.plane(lm,a,b);
            if(p==null)return null;
            VisagismMapping.Side[] side={a,b};
            float[] ap=new float[2],levels=new float[6];
            for(int i=0;i<2;i++){
                BrowReference e=side[i].eye;
                float[] top=lm.get(LIDS[i][0]),bottom=lm.get(LIDS[i][1]);
                if(!VisagismMapping.valid(top)||!VisagismMapping.valid(bottom))return null;
                ap[i]=Math.abs(e.v(bottom[0]-top[0],bottom[1]-top[1]));
                if(!Float.isFinite(ap[i])||ap[i]>.55f)return null;
                float[] x=new float[10],y=new float[10];
                for(int j=0;j<10;j++){
                    float[] q=lm.get(BrowReference.CHAINS[i][j]);
                    if(!VisagismMapping.valid(q))return null;x[j]=q[0];y[j]=q[1];
                }
                NaturalBrowContour c=NaturalBrowContour.fit(e,x,y);
                if(c==null)return null;
                BrowConstruction.Points anchors=new BrowConstruction.Points(side[i],c,p);
                levels[i*3]=p.vertical(anchors.hl)/p.span;
                levels[i*3+1]=p.vertical(anchors.hu)/p.span;
                levels[i*3+2]=p.vertical(anchors.au)/p.span;
            }
            float[] nose=lm.get(1);
            if(!VisagismMapping.valid(nose))return null;
            return new Sample(p.span,p.hx,p.hy,p.horizontal(nose)/p.span,p.vertical(nose)/p.span,
                    a.eye.length/b.eye.length,ap,levels);
        }
    }
    private State state=State.IDLE;
    private long deadline,stableSince;
    private int frames;
    private Sample candidate,open,closed;
    State state(){return state;}
    boolean active(){return state==State.OPEN||state==State.CLOSED;}
    void start(long now){state=State.OPEN;deadline=now+STAGE_MS;open=closed=null;clearCandidate();}
    void cancel(){state=State.IDLE;open=closed=null;clearCandidate();}
    void discardUnstable(){clearCandidate();}
    private void clearCandidate(){candidate=null;frames=0;stableSince=0;}
    State tick(long now){if(active()&&now>deadline){state=State.EXPIRED;clearCandidate();}return state;}
    State offer(Sample s,long now){
        if(!active()||tick(now)==State.EXPIRED)return state;
        boolean valid=s!=null;
        if(valid&&state==State.OPEN)valid=s.aperture[0]>.10f&&s.aperture[1]>.10f;
        if(valid&&state==State.CLOSED)
            valid=poseMatches(open,s)&&s.aperture[0]<Math.min(.085f,open.aperture[0]*.42f)
                    &&s.aperture[1]<Math.min(.085f,open.aperture[1]*.42f);
        if(!valid){clearCandidate();return state;}
        if(candidate==null||!poseMatches(candidate,s)||!levelsStable(candidate,s)){
            candidate=s;frames=1;stableSince=now;return state;
        }
        frames++;
        if(frames<3||now-stableSince<STABLE_MS)return state;
        if(state==State.OPEN){open=s;state=State.CLOSED;deadline=now+STAGE_MS;clearCandidate();}
        else {closed=s;state=State.DONE;clearCandidate();}
        return state;
    }
    private static boolean poseMatches(Sample a,Sample b){
        if(a==null||b==null||a.span<=0||b.span<=0)return false;
        float scale=b.span/a.span;
        return scale>.82f&&scale<1.22f&&a.hx*b.hx+a.hy*b.hy>.982f
                &&Math.abs(a.noseH-b.noseH)<.055f&&Math.abs(a.noseV-b.noseV)<.09f
                &&Math.abs(a.eyeRatio-b.eyeRatio)<.15f;
    }
    private static boolean levelsStable(Sample a,Sample b){
        for(int i=0;i<6;i++)if(Math.abs(a.levels[i]-b.levels[i])>.035f)return false;
        return true;
    }
    // Short-lived, one-use session evidence. It is not a biometric identity
    // match; both UI steps explicitly ask for the same person.
    private static final long EVIDENCE_MS=10*60_000L;
    private static float pendingVariation=Float.NaN;
    private static long pendingAt=-1;
    float variation(){
        if(state!=State.DONE||open==null||closed==null)return Float.NaN;
        float variation=0;
        for(int i=0;i<3;i++){
            float a=open.levels[i+3]-open.levels[i],b=closed.levels[i+3]-closed.levels[i];
            variation=Math.max(variation,Math.abs(b-a));
        }
        return variation;
    }
    synchronized static boolean publishVariation(float value,long now){
        if(!Float.isFinite(value)||value<0||now<0)return false;
        pendingVariation=value;pendingAt=now;return true;
    }
    synchronized static boolean hasVariation(long now){
        if(pendingAt<0||now<pendingAt||now-pendingAt>EVIDENCE_MS){
            pendingVariation=Float.NaN;pendingAt=-1;
        }
        return Float.isFinite(pendingVariation);
    }
    synchronized static float consumeVariation(long now){
        float value=hasVariation(now)?pendingVariation:Float.NaN;
        pendingVariation=Float.NaN;pendingAt=-1;return value;
    }
    String result(){
        if(state!=State.DONE||open==null||closed==null)return "Comparación incompleta.";
        StringBuilder out=new StringBuilder("Cambios de nivel (ojos cerrados respecto a abiertos, % de la separación de centros oculares):");
        for(int i=0;i<2;i++){
            out.append(String.format(Locale.US,"\nCeja %s · inicio inferior %+.1f%% · inicio superior %+.1f%% · arco %+.1f%%",
                    i==0?"A":"B",100*(closed.levels[i*3]-open.levels[i*3]),
                    100*(closed.levels[i*3+1]-open.levels[i*3+1]),100*(closed.levels[i*3+2]-open.levels[i*3+2])));
        }
        out.append(String.format(Locale.US,"\nDesnivel entre arcos: abierto %.1f%% · cerrado %.1f%%.",
                100*Math.abs(open.levels[2]-open.levels[5]),100*Math.abs(closed.levels[2]-closed.levels[5])));
        out.append("\nPositivo = más abajo. Comparación 2D de referencias anatómicas; no distingue músculo, hueso ni error de detección.");
        return out.toString();
    }
}
