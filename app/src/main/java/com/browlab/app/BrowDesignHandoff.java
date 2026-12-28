package com.browlab.app;

/** Process-local, one-time handoff of a reviewed geometric proposal. No images or
 * externally supplied intent payloads; no automatic reuse across app restarts. */
final class BrowDesignHandoff {
    private static Reviewed pending;
    static final class Reviewed {
        final float[] offsets; final int tailMode;
        Reviewed(float[] offsets,int tailMode){this.offsets=offsets.clone();this.tailMode=tailMode;}
    }
    private BrowDesignHandoff() {}
    static synchronized void publish(float[] offsets) {
        publish(offsets,BrowConstruction.NASAL);
    }
    static synchronized void publish(float[] offsets,int mode){
        pending=valid(offsets)&&mode>=0&&mode<=2?new Reviewed(offsets,mode):null;
    }
    static synchronized Reviewed take(){Reviewed result=pending;pending=null;return result;}
    static synchronized float[] consume() {
        Reviewed result=take();return result==null?null:result.offsets;
    }
    static boolean valid(float[] offsets) {
        if(offsets==null || offsets.length!=20) return false;
        for(float x:offsets) if(!Float.isFinite(x)||Math.abs(x)>.121f) return false;
        return true;
    }
}
