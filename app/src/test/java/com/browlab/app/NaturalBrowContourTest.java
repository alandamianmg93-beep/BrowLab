package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class NaturalBrowContourTest {
    static final float[] U={1.44f,1.19f,.81f,.34f,-.16f,-.22f,.30f,.72f,1.03f,1.25f};
    static final float[] V={-.58f,-.8f,-.96f,-.92f,-.86f,-.59f,-.71f,-.69f,-.61f,-.41f};
    static float[][] points(BrowReference eye) {
        float[][] p=new float[2][10];
        for(int i=0;i<10;i++) {
            p[0][i]=eye.x+eye.projectX(U[i],V[i]);
            p[1][i]=eye.y+eye.projectY(U[i],V[i]);
        }
        return p;
    }
    @Test public void continuousNonCrossingAndTapered() {
        for(float direction:new float[]{-1,1}) {
            BrowReference eye=new BrowReference(300,300,300+100*direction,334);
            float[][] p=points(eye);
            NaturalBrowContour curve=NaturalBrowContour.fit(eye,p[0],p[1]);
            assertNotNull(curve);
            assertEquals(0,curve.radius[4],.00001);
            assertTrue(curve.headLimit<curve.u[0]);
            for(int i=0;i<4;i++) {
                float[] upper=curve.segment(i,true),lower=curve.segment(i,false);
                for(int k=0;k<4;k++) {
                    assertEquals(upper[k*2],lower[k*2],.00001);
                    assertTrue(upper[k*2+1]<=lower[k*2+1]+.00001);
                    if(k>0) assertTrue(upper[k*2]>upper[k*2-2]);
                }
                if(i<3) {
                    float[] next=curve.segment(i+1,true);
                    assertEquals(upper[6],next[0],.00001);
                    assertEquals(upper[7],next[1],.00001);
                }
            }
            float[] cap=curve.headCap();
            assertEquals(curve.segment(0,false)[1],cap[1],.00001);
            assertEquals(curve.segment(0,true)[1],cap[7],.00001);
        }
    }
    @Test public void rejectCrossedOrMissingEdges() {
        BrowReference eye=new BrowReference(20,20,120,20);
        float[][] p=points(eye);
        p[1][7]=p[1][2]-1;
        assertNull(NaturalBrowContour.fit(eye,p[0],p[1]));
        assertNull(NaturalBrowContour.fit(eye,null,null));
    }
    @Test public void luminanceEvidenceRequiresRealSignal() {
        BrowReference eye=new BrowReference(300,300,400,300);
        float[][] p=points(eye);
        assertNull(PhotoBrowEvidence.estimate(eye,p[0],p[1],(x,y)->160));
        assertNull(PhotoBrowEvidence.estimate(eye,p[0],p[1],(x,y)->Float.NaN));
        // Three dark bands over bright skin, independently of image mirroring.
        float[] result=PhotoBrowEvidence.estimate(eye,p[0],p[1],(x,y)->{
            float u=(x-eye.x)/eye.length, v=(y-eye.y)/eye.length;
            for(int j=1;j<=3;j++) {
                float at=(U[j]+U[9-j])*.5f;
                if(Math.abs(u-at)<.12f && v>V[j]+.025f && v<V[9-j]-.025f) return 65;
            }
            return 170;
        });
        assertNotNull(result);
        assertTrue(result[2]>0);
        assertTrue(result[7]<0);
    }
    @Test public void rationaleDescribesObservedCurve() {
        BrowReference eye=new BrowReference(300,300,400,300);
        float[][] p=points(eye);
        NaturalBrowContour curve=NaturalBrowContour.fit(eye,p[0],p[1]);
        assertNotNull(curve);
        String explanation=BrowDesignRationale.explain(curve);
        assertTrue(explanation.contains("arco"));
        assertTrue(explanation.contains("cuerpo"));
        assertTrue(BrowDesignRationale.explain(null).contains("No se pudo"));
    }
    @Test public void handoffIsSingleUseAndDefensive() {
        float[] a=new float[20]; a[3]=.1f;
        BrowDesignHandoff.publish(a); a[3]=0;
        assertEquals(.1f,BrowDesignHandoff.consume()[3],.0001);
        assertNull(BrowDesignHandoff.consume());
        a[3]=Float.NaN;
        BrowDesignHandoff.publish(a);
        assertNull(BrowDesignHandoff.consume());
    }
}
