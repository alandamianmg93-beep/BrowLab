package com.browlab.app;

/** Local dark-band support across the brow. Shadows, skin, pigment and hair
 * can look alike. No pixel identifies a hair or authorizes its removal. */
final class BrowTexture {
    static final int N=57;
    final float[] upper=new float[N],lower=new float[N],strength=new float[N];
    final float start,step;
    final BrowReference eye;
    float first=Float.NaN,last=Float.NaN;
    int count;
    private BrowTexture(BrowReference e,NaturalBrowContour c){
        eye=e;start=c.headLimit-.11f;step=(c.u[4]+.11f-start)/(N-1);
    }
    float u(int i){return start+i*step;}
    int index(float u){return Math.round((u-start)/step);}
    boolean supported(int i){
        return i>0&&i<N-1&&strength[i]>.5f&&(strength[i-1]>.5f||strength[i+1]>.5f);
    }
    float supportedShift(float origin,float d,boolean head){
        if(!Float.isFinite(first)||!Float.isFinite(last))return 0;
        float at=origin+d;
        if(head&&d>0)at=Math.min(at,first+.04f);
        if(!head&&d<0)at=Math.max(at,last-.04f);
        if((at-origin)*d<=0||!supported(index(at)))return 0;
        return at-origin;
    }
    private float sample(PhotoBrowEvidence.Luminance image,float u,float v){
        float sum=0;
        for(int i=-1;i<=1;i++){
            float x=u+.011f*i;
            float val=image.at(eye.x+eye.projectX(x,v),eye.y+eye.projectY(x,v));
            if(!Float.isFinite(val)||val<0||val>255)return Float.NaN;
            sum+=val;
        }
        return sum/3;
    }
    static BrowTexture read(BrowReference e,NaturalBrowContour c,PhotoBrowEvidence.Luminance image){
        if(e==null||c==null||image==null||e.length<45)return null;
        BrowTexture t=new BrowTexture(e,c);
        for(int i=0;i<N;i++){
            float u=t.u(i),a=BrowConstruction.edge(c,u,true),b=BrowConstruction.edge(c,u,false);
            float lo=a-.135f,hi=Math.min(-.085f,b+.135f);
            if(hi-lo<.2f)continue;
            float top=t.sample(image,u,lo),bottom=t.sample(image,u,hi);
            if(!Float.isFinite(top+bottom)||Math.min(top,bottom)<38||Math.abs(top-bottom)>48)continue;
            int begin=-1;float max=0,peak=0;
            for(int k=0;k<=40;k++){
                float v=lo+(hi-lo)*k/40f,skin=top+(bottom-top)*k/40f;
                float contrast=skin-t.sample(image,u,v);
                if(!Float.isFinite(contrast)){t.strength[i]=0;break;}
                if(contrast>=Math.max(20,skin*.18f)&&k<40){
                    if(begin<0)begin=k;
                    peak=Math.max(peak,contrast);
                }else if(begin>=0){
                    float w=(k-begin)*(hi-lo)/40f,mid=lo+(k+begin-1)*(hi-lo)/80f;
                    float score=w-.5f*Math.abs(mid-(a+b)/2);
                    if(begin>1&&k<39&&w>.045f&&w<.44f&&Math.abs(mid-(a+b)/2)<.115f&&score>max&&peak>32){
                        t.upper[i]=mid-w*.5f;t.lower[i]=mid+w*.5f;
                        t.strength[i]=Math.min(1,peak/60);max=score;
                    }
                    begin=-1;peak=0;
                }
            }
        }
        for(int i=1;i<N-1;i++)if(t.supported(i)){
            t.count++;if(!Float.isFinite(t.first))t.first=t.u(i);t.last=t.u(i);
        }
        return t;
    }
    // Require several neighboring columns at each of the same three stations.
    float[] bands(float[] x,float[] y){
        if(count<18)return null;
        float[] off=new float[10];
        for(int j=1;j<=3;j++){
            int k=9-j;
            float u=eye.u((x[j]+x[k])*.5f-eye.x,(y[j]+y[k])*.5f-eye.y);
            float v=eye.v(x[j]-eye.x,y[j]-eye.y),w=eye.v(x[k]-eye.x,y[k]-eye.y);
            int center=index(u),n=0;float a=0,b=0;
            for(int i=center-2;i<=center+2;i++)if(supported(i)){
                a+=upper[i];b+=lower[i];n++;
            }
            if(n<3)return null;
            a/=n;b/=n;
            if(Math.abs(a-v)>.12f||Math.abs(b-w)>.12f||b-a<.065f)return null;
            for(int i=center-2;i<=center+2;i++)if(supported(i)
                    &&(Math.abs(a-upper[i])>.085f||Math.abs(b-lower[i])>.085f))return null;
            off[j]=a-v;off[k]=b-w;
        }
        return off;
    }
}
