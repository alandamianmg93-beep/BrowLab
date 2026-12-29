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
public class BrowStyleTest {
    private final float[][] f=AdaptiveStartTest.sample();
    private Map<Integer,PointF> face(){
        Map<Integer,PointF> map=new HashMap<>();
        for(int i=0;i<f.length;i++)if(f[i]!=null)map.put(i,new PointF(f[i][0],f[i][1]));
        return map;
    }
    private BrowOverlayView view(){
        BrowOverlayView v=new BrowOverlayView(RuntimeEnvironment.getApplication());
        v.layout(0,0,600,650);v.setFaceMappedToPreview(face());return v;
    }
    @Test public void stylesMoveBodyButPreserveEnds(){
        BrowOverlayView v=view();
        assertTrue(v.applySpacing(new int[]{75,75}));
        NaturalBrowContour original=v.construction().curve[0];
        assertTrue(v.chooseStyle(1));NaturalBrowContour a=v.construction().curve[0];
        assertTrue(v.chooseStyle(2));NaturalBrowContour b=v.construction().curve[0];
        assertTrue(a.radius[2]>original.radius[2]);
        assertTrue(b.radius[3]<original.radius[3]);
        assertTrue(b.center[2]<original.center[2]);
        for(NaturalBrowContour c:new NaturalBrowContour[]{a,b}){
            assertArrayEquals(original.headCap(),c.headCap(),.00001f);
            assertEquals(original.center[4],c.center[4],.00001);
            assertArrayEquals(original.u,c.u,.00001f);
            for(int j=0;j<4;j++)for(int k=1;k<8;k+=2)
                assertTrue(c.segment(j,true)[k]<=c.segment(j,false)[k]);
        }
        assertTrue(v.chooseStyle(0));
        assertArrayEquals(original.center,v.construction().curve[0].center,.00001f);
        assertArrayEquals(original.radius,v.construction().curve[0].radius,.00001f);
        assertEquals(75,v.currentSpacing()[0]);
    }
    @Test public void undoAndResumeKeepPreference(){
        BrowOverlayView v=view();assertTrue(v.applySpacing(new int[]{75,83}));
        assertTrue(v.chooseStyle(1));assertTrue(v.chooseStyle(2));v.undo();
        assertEquals(1,v.browStyle());
        v.clearFace();assertFalse(v.chooseStyle(0));v.setFaceMappedToPreview(face());
        assertTrue(v.resumeEdits());assertEquals(1,v.browStyle());
        assertEquals(75,v.currentSpacing()[0]);assertEquals(83,v.currentSpacing()[1]);
        v.resetAdjustments();assertEquals(0,v.browStyle());
    }
    @Test public void styledPhotoHandoffMatchesRenderedAndSavedCurve(){
        VisagismDesign.Plan plan=AdaptiveStartTest.preview(f,0);
        NasalSpacing spacing=NasalSpacing.fit(i->f[i],plan.offsets,75,75);
        VisagismDesign.Plan base=spacing.override(plan,i->f[i]);
        for(int style=0;style<=2;style++){
            VisagismDesign.Plan p=base.styled(style,i->f[i]);assertNotNull(p);
            assertFalse(p.contrastSupported);
            assertTrue(p.audit().contains(BrowStyle.NAMES[style]));
            SavedBrow saved=new SavedBrow(p);
            assertEquals(style,saved.style);
            BrowDesignHandoff.publish(p.offsets,0,0,style,new int[]{75,75});
            BrowOverlayView v=view();assertTrue(v.applyReviewedProposal(BrowDesignHandoff.take()));
            assertEquals(style,v.browStyle());assertEquals(75,v.currentSpacing()[1]);
            for(int j=0;j<2;j++){
                NaturalBrowContour c=v.construction().curve[j];
                assertArrayEquals(p.curve(j).center,c.center,.00001f);
                assertArrayEquals(p.curve(j).radius,c.radius,.00001f);
                assertArrayEquals(p.curve(j).u,c.u,.00001f);
            }
        }
    }
    @Test public void lockedStyleChangeCanBeReversed(){
        BrowOverlayView v=view();assertTrue(v.applySpacing(new int[]{75,75}));
        assertTrue(v.fixDesign());assertTrue(v.chooseStyle(1));assertTrue(v.lockActive());
        assertTrue(v.chooseStyle(2));assertTrue(v.lockActive());
        assertTrue(v.chooseStyle(0));assertTrue(v.lockActive());
        assertEquals(75,v.targetSpacing()[0]);
    }
}
