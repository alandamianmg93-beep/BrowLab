package com.browlab.app;

import java.util.Locale;

/** Actual proposal descriptors, not a beauty score or a claim of ideal shape. */
final class BrowDesignRationale {
    private BrowDesignRationale() {}
    static String explain(NaturalBrowContour curve) {
        if(curve==null) return "No se pudo evaluar su geometría.";
        float span=curve.u[4]-curve.headLimit;
        int arch=0;
        float highest=curve.center[0]-curve.radius[0];
        for(int i=1;i<4;i++) {
            float upper=curve.center[i]-curve.radius[i];
            if(upper<highest) {highest=upper; arch=i;}
        }
        float lift=(Math.min(curve.center[0]-curve.radius[0],curve.center[4])-highest)/span;
        float position=(curve.u[arch]-curve.headLimit)/span;
        float thick=0;
        for(int i=0;i<4;i++) thick=Math.max(thick,2*curve.radius[i]/span);
        String archText=arch==0||lift<.025f
                ? "línea de arco discreto: no conviene imponer un pico alto artificial"
                : String.format(Locale.US,"arco %s hacia el %s: mantener esa dirección",
                    lift<.085f?"suave":"definido",position<.54f?"centro":position<.78f?"tercio exterior":"extremo");
        String widthText=thick>.22f?"cuerpo ancho; conservar su presencia":
                thick>.12f?"cuerpo de grosor medio; respetar su anchura":"cuerpo fino; evitar un adelgazamiento adicional";
        return archText+"; "+widthText+".";
    }
}
