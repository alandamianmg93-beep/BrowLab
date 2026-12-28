package com.browlab.app;

/** Quarter-turn correction from the directed forehead-to-chin axis.
 * Coordinates are normalized separately; use actual pixel dimensions.
 * Does not change facial yaw, scale, perspective or the original file.
 */
final class PhotoOrientation {
    static final int UNKNOWN = -1;
    private PhotoOrientation() {}

    static int clockwise(float foreheadX,float foreheadY,float chinX,float chinY,
                         int width,int height) {
        if(width<=0||height<=0||!inFrame(foreheadX)||!inFrame(foreheadY)
                ||!inFrame(chinX)||!inFrame(chinY)) return UNKNOWN;
        double dx=(chinX-foreheadX)*width,dy=(chinY-foreheadY)*height;
        if(Math.hypot(dx,dy)<.08*Math.min(width,height))return UNKNOWN;
        // In image coordinates y increases downwards. A chin to the right
        // needs a clockwise quarter-turn, a chin to the left a counter-turn.
        if(Math.abs(dx)>Math.abs(dy))return dx>0?90:270;
        return dy>0?0:180;
    }

    private static boolean inFrame(float v){return Float.isFinite(v)&&v>=0&&v<=1;}
}
