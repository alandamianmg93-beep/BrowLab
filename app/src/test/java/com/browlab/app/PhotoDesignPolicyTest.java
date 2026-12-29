package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoDesignPolicyTest {
    @Test public void videoRegressionOppositeButExcessiveProfiles(){
        // Synthetic example: valid frontal projection and very lateral
        // views with opposite signs outside the 2D range.
        float front=.01f,left=-1.1f,right=.8f;
        boolean f=ViewOrientationAssessor.classifyFront(front)==ViewOrientationAssessor.Classification.FRONT_CANDIDATE;
        boolean p=ViewOrientationAssessor.profilesPointInOppositeImageDirections(left,right);
        assertTrue(f);assertFalse(p);assertTrue(PhotoDesignPolicy.oppositeSigns(left,right));
        assertTrue(PhotoDesignPolicy.canDesign(f));assertFalse(PhotoDesignPolicy.canSaveProfile(f,p));
        assertTrue(PhotoDesignPolicy.canSaveProfile(true,true));assertFalse(PhotoDesignPolicy.canDesign(false));
    }
    @Test public void geometricPreviewCannotBeTransferred(){
        assertTrue(PhotoDesignPolicy.canTransfer(true,true));
        assertFalse(PhotoDesignPolicy.canTransfer(true,false));
        assertFalse(PhotoDesignPolicy.canTransfer(false,true));
        assertFalse(PhotoDesignPolicy.oppositeSigns(Float.NaN,.8f));
        assertFalse(PhotoDesignPolicy.oppositeSigns(.3f,.7f));
    }
}
