package com.browlab.app;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Small, registered image patches. No whole-face synthesis or stored photos. */
final class PhotoFinish {
    static final int KEEP=0xff31db94,CHECK=0xffff635f,UNCERTAIN=0xffffcd55,FILL=0xff80b7ff;
    final Bitmap zones,finish;
    final int x,y;
    private PhotoFinish(Bitmap a,Bitmap b,int x,int y){zones=a;finish=b;this.x=x;this.y=y;}
    private static int mix(int a,int b,float t){
        return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),
            Math.round(Color.green(a)*(1-t)+Color.green(b)*t),
            Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
    }
    private static int sample(Bitmap image,BrowReference e,float u,float v){
        int x=Math.round(e.x+e.projectX(u,v)),y=Math.round(e.y+e.projectY(u,v));
        if(x<0||y<0||x>=image.getWidth()||y>=image.getHeight())return 0;
        return image.getPixel(x,y);
    }
    private static float light(int rgb){return .213f*Color.red(rgb)+.715f*Color.green(rgb)+.072f*Color.blue(rgb);}
    static PhotoFinish render(Bitmap image,VisagismDesign.Plan plan,int side,BrowTexture t){
        if(plan==null||t==null)return null;
        NaturalBrowContour c=plan.curve(side);BrowReference e=t.eye;
        int x0=image.getWidth(),y0=image.getHeight(),x1=0,y1=0;
        int margin=(int)Math.ceil(.20f*e.length);
        for(int i=0;i<5;i++)for(int k:new int[]{-1,1}){
            int x=Math.round(e.x+e.projectX(c.u[i],c.center[i]+k*c.radius[i]));
            int y=Math.round(e.y+e.projectY(c.u[i],c.center[i]+k*c.radius[i]));
            x0=Math.min(x0,x-margin);y0=Math.min(y0,y-margin);x1=Math.max(x1,x+margin);y1=Math.max(y1,y+margin);
        }
        x0=Math.max(x0,0);y0=Math.max(y0,0);x1=Math.min(x1,image.getWidth());y1=Math.min(y1,image.getHeight());
        int w=x1-x0,h=y1-y0;
        if(w<1||h<1||w*h>1200000)return null;
        int[] zone=new int[w*h],finish=new int[w*h];
        float[] up=new float[512],down=new float[512];
        for(int i=0;i<512;i++){
            float u=c.headLimit+(c.u[4]-c.headLimit)*i/511;
            up[i]=BrowConstruction.edge(c,u,true);down[i]=BrowConstruction.edge(c,u,false);
            if(u<c.u[0]){
                float r=(u-c.headLimit)/(c.u[0]-c.headLimit);
                // Invert the horizontal coordinate of the rounded cubic cap.
                float f=.5f*(1-(float)Math.sqrt(Math.max(0,(r-.25f)/.75f)));
                float height=c.radius[0]*(1-2*f*f*(3-2*f));
                up[i]=c.center[0]-height;down[i]=c.center[0]+height;
            }
        }
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            float u=e.u(x0+i-e.x,y0+j-e.y),v=e.v(x0+i-e.x,y0+j-e.y);
            int n=t.index(u);if(n<0||n>=BrowTexture.N||v>-.065f)continue;
            int k=Math.max(0,Math.min(511,Math.round(511*(u-c.headLimit)/(c.u[4]-c.headLimit))));
            float gap=Math.max(Math.max(up[k]-v,v-down[k]),Math.max(c.headLimit+(c.u[0]-c.headLimit)*.25f-u,u-c.u[4]));
            boolean inside=gap<=0;
            int offset=j*w+i;
            if(!t.supported(n)){
                if(inside)zone[offset]=0x63ffcd55;
                continue;
            }
            if(!inside&&(v<t.upper[n]||v>t.lower[n]))continue;
            int skinA=sample(image,e,u,t.upper[n]-.075f),skinB=sample(image,e,u,t.lower[n]+.075f);
            int original=image.getPixel(x0+i,y0+j);
            if(skinA==0||skinB==0||Math.abs(light(skinA)-light(skinB))>46){
                zone[offset]=0x65ffcd55;continue;
            }
            int skin=mix(skinA,skinB,.5f);
            float dark=light(skin)-light(original);
            boolean observed=v>=t.upper[n]&&v<=t.lower[n]&&dark>28;
            int cls=UNCERTAIN;
            if(plan.contrastSupported&&observed&&t.strength[n]>.7f)
                cls=gap<-.012f?KEEP:gap>.02f&&gap<.09f?CHECK:UNCERTAIN;
            if(plan.contrastSupported&&inside&&gap<-.018f&&!observed&&dark<12&&
                    (v<t.upper[n]-.02f||v>t.lower[n]+.02f))cls=FILL;
            zone[offset]=(cls&0xffffff)|0x7b000000;
            // Retain original texture. Only attenuate strong outlying contrast,
            // feather the transition and lightly emphasize interior texture.
            if(cls==CHECK)finish[offset]=mix(original,skin,Math.min(.76f,(gap-.02f)*16));
            if(cls==KEEP)finish[offset]=mix(original,0xff241711,.08f);
        }
        return new PhotoFinish(Bitmap.createBitmap(zone,w,h,Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(finish,w,h,Bitmap.Config.ARGB_8888),x0,y0);
    }
}
