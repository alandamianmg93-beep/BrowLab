package com.browlab.app;

/** Process-local, one-time handoff of a reviewed geometric proposal. No images or
 * externally supplied intent payloads; no automatic reuse across app restarts. */
final class BrowDesignHandoff {
    private static Reviewed pending;
    static final class Reviewed {
        final float[] offsets; final int tailMode,startMode;
        Reviewed(float[] offsets,int tailMode,int startMode){this.startMode=startMode;this.offsets=offsets.clone();this.tailMode=tailMode;}
    }
    private BrowDesignHandoff() {}
    static synchronized void publish(float[] offsets) {
        publish(offsets,BrowConstruction.NASAL);
    }
    static synchronized void publish(float[] offsets,int mode){
        publish(offsets,mode,0);
    }
    static synchronized void publish(float[] offsets,int mode,int start){
        pending=valid(offsets)&&mode>=0&&mode<=2&&start>=0&&start<=4?new Reviewed(offsets,mode,start):null;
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
