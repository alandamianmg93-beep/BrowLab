package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoOrientationTest {
    @Test public void allQuarterTurns() {
        assertEquals(0,PhotoOrientation.clockwise(.5f,.2f,.5f,.8f,1000,1500));
        assertEquals(90,PhotoOrientation.clockwise(.2f,.5f,.8f,.5f,1500,1000));
        assertEquals(270,PhotoOrientation.clockwise(.8f,.5f,.2f,.5f,1500,1000));
        assertEquals(180,PhotoOrientation.clockwise(.5f,.8f,.5f,.2f,1000,1500));
    }
    @Test public void preserveOrdinaryHeadTiltAndUsePixelAspect() {
        assertEquals(0,PhotoOrientation.clockwise(.4f,.2f,.55f,.8f,1000,1500));
        assertEquals(90,PhotoOrientation.clockwise(.3f,.35f,.5f,.65f,1600,800));
        assertEquals(0,PhotoOrientation.clockwise(.3f,.35f,.6f,.55f,800,1600));
    }
    @Test public void rejectUnreliableAxis() {
        assertEquals(PhotoOrientation.UNKNOWN,PhotoOrientation.clockwise(.5f,.5f,.501f,.502f,1000,1000));
        assertEquals(PhotoOrientation.UNKNOWN,PhotoOrientation.clockwise(Float.NaN,.2f,.5f,.8f,1000,1500));
        assertEquals(PhotoOrientation.UNKNOWN,PhotoOrientation.clockwise(.5f,-.2f,.5f,.8f,1000,1500));
    }
}
