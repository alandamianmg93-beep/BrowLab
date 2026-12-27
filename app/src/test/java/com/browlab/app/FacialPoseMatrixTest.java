package com.browlab.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FacialPoseMatrixTest {
    @Test
    public void acceptsFiniteColumnMajorFourByFourMatrix() {
        float[] identity = {
                1f,0f,0f,0f,
                0f,1f,0f,0f,
                0f,0f,1f,0f,
                0f,0f,0f,1f
        };
        assertTrue(FacialPoseMatrix.isValid(identity));
    }

    @Test
    public void rejectsMissingOrWrongSizedMatrices() {
        assertFalse(FacialPoseMatrix.isValid(null));
        assertFalse(FacialPoseMatrix.isValid(new float[15]));
        assertFalse(FacialPoseMatrix.isValid(new float[17]));
    }

    @Test
    public void rejectsNanAndInfiniteEntries() {
        float[] nan = new float[16];
        nan[4] = Float.NaN;
        assertFalse(FacialPoseMatrix.isValid(nan));

        float[] infinite = new float[16];
        infinite[12] = Float.POSITIVE_INFINITY;
        assertFalse(FacialPoseMatrix.isValid(infinite));
    }

    @Test
    public void returnsDefensiveCopyForValidMatrix() {
        float[] original = new float[16];
        original[0] = 1f;
        float[] copy = FacialPoseMatrix.copyIfValid(original);
        assertNotSame(original, copy);
        assertArrayEquals(original, copy, 0f);
        copy[0] = 7f;
        assertTrue(original[0] == 1f);
    }

    @Test
    public void refusesToCopyInvalidMatrix() {
        assertNull(FacialPoseMatrix.copyIfValid(new float[8]));
    }
}