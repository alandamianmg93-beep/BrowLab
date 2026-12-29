package com.browlab.app;

/** Process-local, one-time handoff of a reviewed geometric proposal. No images or
 * externally supplied intent payloads; no automatic reuse across app restarts. */
final class BrowDesignHandoff {
    private static Reviewed pending;
    static final class Reviewed {
        final float[] offsets; final int tailMode,startMode;
        final int style;
        final int[] spacing;
        Reviewed(float[] offsets,int tailMode,int startMode,int style,int[] spacing){
            this.style=style;this.spacing=spacing==null?null:spacing.clone();
            this.startMode=startMode;this.offsets=offsets.clone();this.tailMode=tailMode;}
    }
    private BrowDesignHandoff() {}
    static synchronized void publish(float[] offsets) {
        publish(offsets,BrowConstruction.NASAL);
    }
    static synchronized void publish(float[] offsets,int mode){
        publish(offsets,mode,0);
    }
    static synchronized void publish(float[] offsets,int mode,int start){
        publish(offsets,mode,start,0,null);
    }
    static synchronized void publish(float[] offsets,int mode,int start,int style,int[] spacing){
        boolean ok=spacing==null||(spacing.length==2&&spacing[0]>=50&&spacing[0]<=130&&spacing[1]>=50&&spacing[1]<=130);
        pending=ok&&BrowStyle.valid(style)&&valid(offsets)&&mode>=0&&mode<=2&&start>=0&&start<=4?
            new Reviewed(offsets,mode,start,style,spacing):null;
    }
    static synchronized Reviewed take(){Reviewed result=pending;pending=null;return result;}
    static synchronized float[] consume() {
        Reviewed result=take();return result==null?null:result.offsets;
    }
    static boolean valid(float[] offsets) {
        if(offsets==null || (offsets.length!=20&&offsets.length!=40)) return false;
        for(int i=0;i<offsets.length;i++){
            // Only the horizontal coordinates of the two head edges are adjustable here.
            float bound=i>=20&&(i%10==4||i%10==5)?.35f:.121f;
            if(!Float.isFinite(offsets[i])||Math.abs(offsets[i])>bound)return false;
        }
        return true;
    }
}
