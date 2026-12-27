package com.browlab.app;

/** Process-local, one-time handoff of a reviewed geometric proposal. No images or
 * externally supplied intent payloads; no automatic reuse across app restarts. */
final class BrowDesignHandoff {
    private static float[] pending;
    private BrowDesignHandoff() {}
    static synchronized void publish(float[] offsets) {
        pending=valid(offsets)?offsets.clone():null;
    }
    static synchronized float[] consume() {
        float[] result=pending; pending=null; return result;
    }
    static boolean valid(float[] offsets) {
        if(offsets==null || offsets.length!=20) return false;
        for(float x:offsets) if(!Float.isFinite(x)||Math.abs(x)>.121f) return false;
        return true;
    }
}
