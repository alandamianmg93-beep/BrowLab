package com.browlab.app;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class BrowSegmentationContractTest {
    @Test public void resolvesSeparateEyebrowsAndSkinHairLabels() {
        BrowSegmentationContract.Labels labels = BrowSegmentationContract.resolveRequiredLabels(
                Arrays.asList("background", "skin", "hair", "left eyebrow", "right eyebrow"));
        assertEquals(3, labels.leftBrow);
        assertEquals(4, labels.rightBrow);
        assertEquals(1, labels.skin);
        assertEquals(2, labels.hair);
    }

    @Test public void supportsCommonBisenetAliases() {
        BrowSegmentationContract.Labels labels = BrowSegmentationContract.resolveRequiredLabels(
                Arrays.asList("background", "skin", "l_brow", "r_brow", "hair"));
        assertEquals(2, labels.leftBrow);
        assertEquals(3, labels.rightBrow);
    }

    @Test public void rejectsGenericHairMaskWithoutSeparateBrowClasses() {
        try {
            BrowSegmentationContract.resolveRequiredLabels(Arrays.asList("background", "hair", "skin"));
            fail("A generic hair mask must not be treated as two eyebrow masks.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("left eyebrow"));
        }
    }

    @Test public void rejectsMissingSkinOrHairLabels() {
        try {
            BrowSegmentationContract.resolveRequiredLabels(Arrays.asList(
                    "background", "left eyebrow", "right eyebrow"));
            fail("Skin and hair labels are required.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("skin"));
            assertTrue(expected.getMessage().contains("hair"));
        }
    }
}
