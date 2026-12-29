package com.browlab.app;

/** Cosmetic presets only. Never classify a face or infer a person's gender. */
final class BrowStyle {
    static final int NATURAL=0,MASCULINE=1,FEMININE=2;
    static final String[] NAMES={"Natural","Masculino","Femenino"};
    static final String[] DESCRIPTIONS={
        "Natural · conserva el diseño base",
        "Masculino · cuerpo más grueso y arco más recto",
        "Femenino · arco más alto y transición más fina hacia la cola"
    };
    static boolean valid(int mode){return mode>=0&&mode<NAMES.length;}
    static String suffix(int mode){return mode==0?"":" · "+NAMES[mode];}
    private BrowStyle(){}
}
