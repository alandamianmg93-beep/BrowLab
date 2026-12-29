package com.browlab.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class BrowConstructionTest {
    static float[][] face(){
        float[][] p=new float[478][];
        p[133]=new float[]{260,200};p[33]=new float[]{160,200};
        p[362]=new float[]{340,200};p[263]=new float[]{440,200};
        p[98]=new float[]{265,285};p[327]=new float[]{335,285};
        p[1]=new float[]{300,270};p[10]=new float[]{300,70};p[152]=new float[]{300,475};
        p[234]=new float[]{145,260};p[454]=new float[]{455,260};p[0]=new float[]{300,360};
        for(int i=0;i<2;i++){
            BrowReference e=VisagismMapping.side(j->p[j],i).eye;float[][] b=NaturalBrowContourTest.points(e);
            for(int j=0;j<10;j++)p[BrowReference.CHAINS[i][j]]=new float[]{b[0][j],b[1][j]};
            VisagismMapping.Side side=VisagismMapping.side(j->p[j],i);
            p[BrowRelaxationCheck.LIDS[i][0]]=side.point(.5f,-.11f);
            p[BrowRelaxationCheck.LIDS[i][1]]=side.point(.5f,.11f);
        }
        return p;
    }
    static BrowConstruction.Result compute(float[][] p,int mode){
        NaturalBrowContour[] c=new NaturalBrowContour[2];
        for(int i=0;i<2;i++){
            VisagismMapping.Side s=VisagismMapping.side(j->p[j],i);
            if(s==null)return null;
            float[] x=new float[10],y=new float[10];
            for(int j=0;j<10;j++){float[] q=p[BrowReference.CHAINS[i][j]];x[j]=q[0];y[j]=q[1];}
            c[i]=NaturalBrowContour.fit(s.eye,x,y);
        }
        return BrowConstruction.compute(j->p[j],c,mode);
    }
    static int count(BrowConstruction.Result r,BrowConstruction.Kind k){
        int n=0;for(BrowConstruction.Segment s:r.segments)if(s.kind==k)n++;return n;
    }
    @Test public void independentFourLayers(){
        BrowConstruction.Result r=compute(face(),BrowConstruction.BOTH);
        assertNotNull(r);
        assertEquals(1,count(r,BrowConstruction.Kind.CENTRAL));
        assertEquals(4,count(r,BrowConstruction.Kind.START));
        assertEquals(2,count(r,BrowConstruction.Kind.OUTER));
        assertEquals(2,count(r,BrowConstruction.Kind.NASAL_TAIL));
        assertEquals(2,count(r,BrowConstruction.Kind.CUPID_TAIL));
        assertEquals(1,count(r,BrowConstruction.Kind.LOWER_LEVEL));
        assertEquals(1,count(r,BrowConstruction.Kind.UPPER_LEVEL));
        assertEquals(1,count(r,BrowConstruction.Kind.ARCH_LEVEL));
        assertEquals(2,count(r,BrowConstruction.Kind.GOLDEN));
        assertEquals(2,count(r,BrowConstruction.Kind.TWO_THIRDS));
        assertEquals(2,count(r,BrowConstruction.Kind.SHORT_X));
        assertEquals(2,count(r,BrowConstruction.Kind.LONG_X));
        assertEquals(4,count(r,BrowConstruction.Kind.TRANSITION));
        assertEquals(56,count(r,BrowConstruction.Kind.SPINE));
        assertEquals(6,r.points[0].six().length);
        for(BrowConstruction.Segment s:r.segments){
            if(s.kind==BrowConstruction.Kind.LOWER_LEVEL||s.kind==BrowConstruction.Kind.UPPER_LEVEL||s.kind==BrowConstruction.Kind.ARCH_LEVEL)
                assertEquals(r.plane.vertical(s.a),r.plane.vertical(s.b),.001);
            if(s.kind==BrowConstruction.Kind.CENTRAL||s.kind==BrowConstruction.Kind.START||s.kind==BrowConstruction.Kind.OUTER)
                assertEquals(r.plane.horizontal(s.a),r.plane.horizontal(s.b),.001);
        }
        assertNotNull(r.shortCross);assertNotNull(r.longCross);
        assertEquals(0,r.plane.horizontal(r.shortCross),.002);
        assertEquals(0,r.plane.horizontal(r.longCross),.002);
    }
    @Test public void alternativeRaysCrossActualOuterCanthus(){
        float[][] p=face();
        for(int mode:new int[]{BrowConstruction.NASAL,BrowConstruction.CUPID,BrowConstruction.BOTH}){
            BrowConstruction.Result r=compute(p,mode);assertNotNull(r);
            assertEquals(mode==BrowConstruction.CUPID?0:2,count(r,BrowConstruction.Kind.NASAL_TAIL));
            assertEquals(mode==BrowConstruction.NASAL?0:2,count(r,BrowConstruction.Kind.CUPID_TAIL));
            for(BrowConstruction.Segment s:r.segments){
                if(s.kind!=BrowConstruction.Kind.NASAL_TAIL&&s.kind!=BrowConstruction.Kind.CUPID_TAIL)continue;
                float best=Float.POSITIVE_INFINITY;
                for(int idx:new int[]{33,263}){
                    float[] a=p[idx];float dx=s.b[0]-s.a[0],dy=s.b[1]-s.a[1];
                    best=Math.min(best,Math.abs(dx*(a[1]-s.a[1])-dy*(a[0]-s.a[0]))/(float)Math.hypot(dx,dy));
                }
                assertEquals(0,best,.001);
            }
        }
    }
    @Test public void sixPointsOnContinuousEdgesAndCalibration(){
        BrowConstruction.Result r=compute(face(),BrowConstruction.BOTH);
        assertNotNull(r);
        for(int i=0;i<2;i++){
            BrowConstruction.Points a=r.points[i];assertTrue(a.headU<a.archU);assertTrue(a.archU<a.tailU);
            float[][] q=a.six();float[] u={a.headU,a.archU,a.tailU};
            for(int j=0;j<6;j++){
                BrowReference e=r.side[i].eye;
                assertEquals(BrowConstruction.edge(r.curve[i],u[j%3],j<3),
                        e.v(q[j][0]-e.x,q[j][1]-e.y),.0001);
            }
        }
        assertFalse(r.calibrated(Float.NaN));assertTrue(r.report(Float.NaN).contains("no se inventan milímetros"));
        assertTrue(r.calibrated(32));assertTrue(r.report(32).contains("mm aprox."));
        assertEquals(.61803399,BrowConstruction.GOLDEN,.000001);
        assertEquals(2./3.,BrowConstruction.TWO_THIRDS,.000001);
    }
    @Test public void geometryTracksAsymmetryAndRoll(){
        float[][] p=face();
        BrowConstruction.Result baseline=compute(p,BrowConstruction.BOTH);assertNotNull(baseline);
        for(int j:BrowReference.CHAINS[1])p[j][1]+=7;
        BrowConstruction.Result shifted=compute(p,BrowConstruction.BOTH);assertNotNull(shifted);
        assertEquals(7,shifted.headDelta-baseline.headDelta,.001);
        assertEquals(7,shifted.archDelta-baseline.archDelta,.001);
        assertTrue(Math.abs(shifted.plane.horizontal(shifted.longCross))>.2f);
        for(float[] q:p)if(q!=null){float x=q[0],y=q[1];q[0]=.96f*x-.28f*y+100;q[1]=.28f*x+.96f*y+200;}
        BrowConstruction.Result rotated=compute(p,BrowConstruction.BOTH);assertNotNull(rotated);
        assertEquals(shifted.archDelta,rotated.archDelta,.001);
        assertEquals(shifted.alarGap,rotated.alarGap,.001);
    }
    @Test public void unavailableWhenFaceNotFrontal(){
        float[][] p=face();p[1][0]+=70;assertNull(compute(p,BrowConstruction.BOTH));
    }
}
