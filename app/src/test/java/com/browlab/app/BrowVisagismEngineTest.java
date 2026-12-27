package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrowVisagismEngineTest {
    private float[][] sampleFace() {
        float[][] p = new float[478][3];
        for (int i=0; i<p.length; i++) {
            p[i][0]=0.5f; p[i][1]=0.5f; p[i][2]=0f;
        }
        // Eye corners and eyebrow chain A.
        p[33]=new float[]{0.35f,0.48f,0f}; p[133]=new float[]{0.43f,0.48f,0f};
        p[70]=new float[]{0.36f,0.40f,0f}; p[63]=new float[]{0.38f,0.39f,0f};
        p[105]=new float[]{0.40f,0.38f,0f}; p[66]=new float[]{0.42f,0.39f,0f};
        p[107]=new float[]{0.44f,0.40f,0f};
        // Eye corners and eyebrow chain B.
        p[362]=new float[]{0.57f,0.48f,0f}; p[263]=new float[]{0.65f,0.48f,0f};
        p[336]=new float[]{0.56f,0.40f,0f}; p[296]=new float[]{0.58f,0.39f,0f};
        p[334]=new float[]{0.60f,0.38f,0f}; p[293]=new float[]{0.62f,0.39f,0f};
        p[300]=new float[]{0.64f,0.40f,0f};
        return p;
    }

    @Test public void createsSixAnchorsForEachEyebrow() {
        BrowVisagismEngine.Design design = BrowVisagismEngine.build(sampleFace());
        assertTrue(design.valid);
        assertEquals(12, design.anchors.size());
        int sideA=0, sideB=0;
        for (BrowVisagismEngine.Anchor anchor : design.anchors) {
            if (anchor.side == BrowVisagismEngine.Side.A) sideA++;
            else sideB++;
            assertTrue(anchor.confidence >= 0f && anchor.confidence <= 1f);
            assertTrue(Float.isFinite(anchor.point.x));
            assertTrue(Float.isFinite(anchor.point.y));
            assertTrue(Float.isFinite(anchor.point.z));
        }
        assertEquals(6, sideA);
        assertEquals(6, sideB);
    }

    @Test public void rejectsMissingOrDegenerateLandmarks() {
        assertFalse(BrowVisagismEngine.build(new float[20][3]).valid);
        float[][] p=sampleFace();
        p[33]=new float[]{0.5f,0.5f,0f};
        p[133]=new float[]{0.5f,0.5f,0f};
        p[362]=new float[]{0.5f,0.5f,0f};
        p[263]=new float[]{0.5f,0.5f,0f};
        assertFalse(BrowVisagismEngine.build(p).valid);
    }

    @Test public void upperAndLowerAnchorsStraddleObservedBrowPoint() {
        BrowVisagismEngine.Design design=BrowVisagismEngine.build(sampleFace());
        BrowVisagismEngine.Anchor upper=design.anchors.get(0);
        BrowVisagismEngine.Anchor lower=design.anchors.get(1);
        assertNotEquals(upper.point.y, lower.point.y, 0.00001f);
    }
}
