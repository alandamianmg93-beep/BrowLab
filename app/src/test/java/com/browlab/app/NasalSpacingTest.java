package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class NasalSpacingTest {
    private NasalSpacing check(float[][] f,int a,int b){
        NasalSpacing fit=NasalSpacing.fit(j->f[j],new float[40],a,b);
        assertNotNull(fit);
        for(int i=0;i<2;i++){
            NaturalBrowContour c=fit.curves[i];
            float[] h=fit.sides[i].point(c.u[0],c.center[0]);
            assertEquals(fit.alar[i]*(i==0?a:b)/100,fit.plane.horizontal(h),.001);
            for(int j=0;j<10;j++){
                assertEquals(0,fit.offsets[10*i+j],.00001);
                if(j!=4&&j!=5)assertEquals(0,fit.offsets[20+10*i+j],.00001);
            }
        }
        return fit;
    }
    @Test public void alignsMeasurementAndMovesBothInward(){
        float[][] f=AdaptiveStartTest.sample();
        NasalSpacing base=check(f,100,100),near=check(f,85,85);
        BrowConstruction.Result r=BrowConstruction.compute(j->f[j],base.curves,0);
        assertEquals(r.alarGap,r.headGap,.001);
        assertEquals(.85*r.alarGap,BrowConstruction.compute(j->f[j],near.curves,0).headGap,.001);
    }
    @Test public void mirroredAndRolledIndependentSides(){
        float[][] f=AdaptiveStartTest.sample();
        NasalSpacing a=check(f,80,105);
        for(float[] q:f)if(q!=null){
            float x=q[0];q[0]=900-.96f*x-.28f*q[1];q[1]=.96f*q[1]-.28f*x+100;
        }
        NasalSpacing b=check(f,80,105);
        for(int i=0;i<40;i++)assertEquals(a.offsets[i],b.offsets[i],.00001);
    }
    @Test public void repeatIsAbsoluteAndReaudited(){
        float[][] f=AdaptiveStartTest.sample();
        VisagismDesign.Plan src=AdaptiveStartTest.preview(f,0);
        NasalSpacing a=NasalSpacing.fit(j->f[j],src.offsets,90,95);
        VisagismDesign.Plan edited=a.override(src,j->f[j]);
        assertNotNull(edited);assertTrue(edited.after.valid);assertFalse(edited.contrastSupported);
        assertTrue(edited.audit().contains("Entrecejo manual"));
        NasalSpacing again=NasalSpacing.fit(j->f[j],edited.offsets,90,95);
        for(int i=0;i<40;i++)assertEquals(edited.offsets[i],again.offsets[i],.00001);
        assertNull(src.context.mapping.manual);
    }
    @Test public void rejectsInvalidReferenceAndUnsafeOffsets(){
        float[][] f=AdaptiveStartTest.sample();
        assertNull(NasalSpacing.fit(j->f[j],new float[40],0,100));
        f[98]=null;assertNull(NasalSpacing.fit(j->f[j],new float[40],90,90));
        float[] offsets=new float[40];offsets[24]=-.24f;assertTrue(BrowDesignHandoff.valid(offsets));
        offsets[22]=.24f;assertFalse(BrowDesignHandoff.valid(offsets));
        offsets[22]=0;offsets[24]=.4f;assertFalse(BrowDesignHandoff.valid(offsets));
    }
}
