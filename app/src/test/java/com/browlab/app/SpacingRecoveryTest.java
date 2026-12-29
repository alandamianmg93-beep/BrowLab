package com.browlab.app;

import android.graphics.PointF;
import java.util.Map;
import java.util.HashMap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class SpacingRecoveryTest {
    private Map<Integer,PointF> face(int outward){
        float[][] f=AdaptiveStartTest.sample();
        f[98][0]-=outward;f[327][0]+=outward;
        Map<Integer,PointF> result=new HashMap<>();
        for(int i=0;i<f.length;i++)if(f[i]!=null)result.put(i,new PointF(f[i][0],f[i][1]));
        return result;
    }
    private BrowOverlayView make(){
        BrowOverlayView view=new BrowOverlayView(RuntimeEnvironment.getApplication());
        view.layout(0,0,600,650);
        view.setFaceMappedToPreview(face(0));
        assertTrue(view.applySpacing(new int[]{72,72}));
        return view;
    }
    @Test public void pausedCannotMeasureOrSilentlyReplaceDesign(){
        BrowOverlayView view=make();
        int[] changes={0};view.onPauseChanged(()->changes[0]++);
        view.clearFace();view.clearFace();
        assertFalse(view.resumeEdits());
        view.setFaceMappedToPreview(face(3));
        assertTrue(view.hasSuspendedEdits());assertNull(view.construction());
        assertTrue(view.referenceStatus().contains("72 %"));
        assertTrue(view.resumeEdits());
        assertEquals(2,changes[0]);
        assertEquals(72,view.currentSpacing()[0]);assertEquals(72,view.currentSpacing()[1]);
        assertNotNull(view.construction());
    }
    @Test public void temporaryLossAndUndoKeepBothTargets(){
        BrowOverlayView view=make();
        view.hideUncertain();view.setFaceMappedToPreview(face(4));
        assertFalse(view.hasSuspendedEdits());
        assertEquals(72,view.currentSpacing()[0]);
        assertTrue(view.applySpacing(new int[]{80,90}));
        view.setFaceMappedToPreview(face(-2));
        assertEquals(80,view.currentSpacing()[0]);assertEquals(90,view.currentSpacing()[1]);
        view.undo();assertEquals(72,view.currentSpacing()[1]);
        view.undo();assertNull(view.targetSpacing());assertFalse(view.hasDesign());
    }
    @Test public void profileCannotResumeAndResetForgetsTargets(){
        BrowOverlayView view=make();
        view.clearFace();view.setFaceMappedToPreview(face(0),1);
        assertFalse(view.resumeEdits());assertTrue(view.hasSuspendedEdits());
        view.resetAdjustments();assertFalse(view.hasSuspendedEdits());
        assertNull(view.targetSpacing());
    }

    @Test public void fullLayersAndMaximumStrokeKeepManualStartsAfterPause(){
        BrowOverlayView view=make();
        android.graphics.Canvas canvas=new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(600,650,android.graphics.Bitmap.Config.ARGB_8888));
        view.setMappingGroups(BrowConstruction.ALL);
        view.setStrokeWidthDp(.55f+22*.1f);
        view.setShowPoints(true);
        for(int m=0;m<5;m++){
            view.setStartMode(m);
            view.setTailMode(m%3);
            view.setFaceMappedToPreview(face(m));
            view.draw(canvas);
            assertEquals(72,view.currentSpacing()[0]);
            assertEquals(72,view.currentSpacing()[1]);
        }
        view.clearFace();view.setFaceMappedToPreview(face(0));view.draw(canvas);
        assertNull(view.construction());
        assertTrue(view.resumeEdits());view.draw(canvas);
        assertEquals(BrowConstruction.ALL,view.mappingGroups());
        assertEquals(.72*view.construction().alarGap,view.construction().headGap,.001);
    }

    @Test public void offscreenDuringFixCannotReplaceSeventyFivePercent(){
        BrowOverlayView view=make();
        assertTrue(view.applySpacing(new int[]{75,75}));
        view.hideUncertain();
        assertFalse(view.fixDesign());
        view.clearFace();
        view.setFaceMappedToPreview(face(2));
        assertFalse(view.fixDesign());
        assertTrue(view.referenceStatus().contains("75 %"));
        assertTrue(view.resumeEdits());
        assertEquals(75,view.currentSpacing()[0]);
        assertEquals(75,view.currentSpacing()[1]);
        assertEquals(.75*view.construction().alarGap,view.construction().headGap,.001);
    }
}
