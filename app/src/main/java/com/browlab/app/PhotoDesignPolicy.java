package com.browlab.app;

/** Distinguish frontal design evidence, multi-view profile storage, and
 * geometric-only previews. A side-photo failure must not discard a usable
 * frontal observation, and a model-only preview cannot become a live plan. */
final class PhotoDesignPolicy {
    private PhotoDesignPolicy(){}
    static boolean canDesign(boolean frontValid){return frontValid;}
    static boolean canSaveProfile(boolean frontValid,boolean profilesValid){return frontValid&&profilesValid;}
    static boolean canTransfer(boolean hasPlan,boolean hasLocalContrast){return hasPlan&&hasLocalContrast;}
    static boolean oppositeSigns(float a,float b){
        return Float.isFinite(a)&&Float.isFinite(b)&&a!=0&&b!=0&&Math.signum(a)!=Math.signum(b);
    }
}
