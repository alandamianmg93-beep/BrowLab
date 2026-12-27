package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrowReferenceTest {
    private final float[] u = {1.44f,1.19f,.81f,.34f,-.16f,-.22f,.30f,.72f,1.03f,1.25f};
    private final float[] v = {-.58f,-.8f,-.96f,-.92f,-.86f,-.59f,-.71f,-.69f,-.61f,-.41f};

    private BrowReference.Shape shape(BrowReference eye) {
        float[] x = new float[10], y = new float[10];
        for (int i=0; i<10; i++) {
            x[i] = eye.x + eye.projectX(u[i],v[i]);
            y[i] = eye.y + eye.projectY(u[i],v[i]);
        }
        return eye.inspect(x,y);
    }

    @Test public void sixAnchorsFollowEyeRollAndMirror() {
        for (float sign : new float[]{1,-1}) {
            BrowReference.Shape s = shape(new BrowReference(300,300,300+100*sign,334));
            assertNotNull(s);
            assertEquals(2,s.arch);
            for (int i=0;i<10;i++) assertEquals(i==0 || i==2 || i==4 || i==5 || i==7 || i==9,s.anchor(i));
        }
    }
    @Test public void flatChainHasNoFabricatedArch() {
        for (int i=0;i<5;i++) v[i]=-.95f;
        assertEquals(-1,shape(new BrowReference(0,0,100,0)).arch);
    }
    @Test public void invertedEdgesAndMissingLandmarksAreRejected() {
        BrowReference eye = new BrowReference(0,0,100,0);
        v[7]=-1.1f;
        assertNull(shape(eye));
        v[7]=Float.NaN;
        assertNull(shape(eye));
        assertNull(eye.inspect(null,null));
    }
    @Test public void screenDragFollowsScaleAndMirror() {
        BrowReference a = new BrowReference(5,10,85,70);
        float dx = a.projectX(.05f,-.1f), dy = a.projectY(.05f,-.1f);
        BrowReference b = new BrowReference(150,60,-10,180);
        assertEquals(-2*dx,b.projectX(a.u(dx,dy),a.v(dx,dy)),.001f);
        assertEquals(2*dy,b.projectY(a.u(dx,dy),a.v(dx,dy)),.001f);
    }
    @Test public void compressedOrRotatedEyeRejected() {
        assertNull(shape(new BrowReference(20,40,20,40)));
        assertNull(shape(new BrowReference(20,40,23,120)));
    }
}
