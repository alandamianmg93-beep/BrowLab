package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrowDesignCriteriaTest {
    private static VisagismDesign.Input input(float[][] face,int side,float[] observed){
        VisagismMapping.Side m=VisagismMapping.side(i->face[i],side);
        float[] x=new float[10],y=new float[10];
        for(int i=0;i<10;i++){float[] q=face[BrowReference.CHAINS[side][i]];x[i]=q[0];y[i]=q[1];}
        return new VisagismDesign.Input(m,x,y,observed);
    }
    private static NaturalBrowContour[] curves(VisagismDesign.Input a,VisagismDesign.Input b,float[] offsets){
        return new NaturalBrowContour[]{a.curve(java.util.Arrays.copyOfRange(offsets,0,10)),
                b.curve(java.util.Arrays.copyOfRange(offsets,10,20))};
    }
    @Test public void proposalUsesIdenticalConstructionAndBoundedSearch(){
        float[][] p=BrowConstructionTest.face();
        // Introduce a measured asymmetry and different initial central bands.
        for(int j:BrowReference.CHAINS[1])p[j][1]+=6;
        float[] oa=new float[10],ob=new float[10];oa[2]=.025f;oa[7]=-.015f;ob[2]=.012f;
        VisagismDesign.Input a=input(p,0,oa),b=input(p,1,ob);
        VisagismDesign.Plan plan=VisagismDesign.plan(a,b,i->p[i],BrowConstruction.BOTH,Float.NaN);
        assertNotNull(plan);assertTrue(plan.candidates>12);assertTrue(plan.finalCost<=plan.initialCost+1e-7);
        assertTrue(plan.after.valid);assertEquals(15,plan.after.deviation.length);
        assertTrue(Float.isNaN(plan.after.deviation[7]));
        for(int side=0;side<2;side++)for(int j=0;j<10;j++){
            float delta=plan.offsets[side*10+j]-plan.observedOffsets[side*10+j];
            if(j==0||j==4||j==5||j==9)assertEquals(0,delta,.00001);
            else {
                VisagismDesign.Input in=side==0?a:b;
                assertTrue(Math.abs(delta)<=Math.min(.028f,in.bandWidth(Math.min(j,9-j))*.08f)+1e-6);
                assertTrue(j<5?delta>=-1e-6:delta<=1e-6);
            }
        }
        BrowConstruction.Result rendered=BrowConstruction.compute(i->p[i],curves(a,b,plan.offsets),BrowConstruction.BOTH);
        BrowDesignCriteria.Assessment measured=BrowDesignCriteria.evaluate(plan.context,rendered);
        for(int i=0;i<15;i++){
            float x=plan.after.deviation[i],y=measured.deviation[i];
            if(Float.isFinite(x))assertEquals(x,y,.000001);
            else assertTrue(Float.isNaN(y));
            assertTrue(plan.audit().contains((i+1)+". "+BrowDesignCriteria.NAMES[i]));
        }
        VisagismDesign.Plan repeated=VisagismDesign.plan(a,b,i->p[i],BrowConstruction.BOTH,Float.NaN);
        for(int i=0;i<20;i++)assertEquals(plan.offsets[i],repeated.offsets[i],.000001);
    }
    @Test public void geometricPreviewUsesLandmarksAndDoesNotClaimContrast(){
        float[][] p=BrowConstructionTest.face();
        for(int j:BrowReference.CHAINS[1])p[j][1]+=6;
        float[] offsets=new float[10];offsets[2]=.06f;
        VisagismDesign.Input a=input(p,0,offsets),b=input(p,1,offsets);
        VisagismDesign.Plan plan=VisagismDesign.geometryPreview(a,b,i->p[i],BrowConstruction.NASAL,Float.NaN);
        assertNotNull(plan);assertFalse(plan.contrastSupported);
        for(float x:plan.observedOffsets)assertEquals(0,x,.00001);
        assertTrue(plan.audit().contains("referencia anatómica estimada"));
        assertFalse(plan.audit().contains("bandas observadas"));
        assertFalse(PhotoDesignPolicy.canTransfer(true,plan.contrastSupported));
        assertTrue(plan.after.valid);
        assertTrue(plan.candidates>12);
    }
    @Test public void everyMeasuredStaticCriterionAffectsSelection(){
        float[][] p=BrowConstructionTest.face();BrowConstruction.Result r=BrowConstructionTest.compute(p,BrowConstruction.BOTH);
        BrowDesignCriteria.Context c=BrowDesignCriteria.context(r,p[0],BrowConstruction.BOTH,Float.NaN);
        BrowDesignCriteria.Assessment a=BrowDesignCriteria.evaluate(c,r);
        assertEquals(14,a.measured());assertTrue(a.valid);
        float start=BrowDesignCriteria.score(c,a,a);
        for(int i=0;i<15;i++){
            if(i==7)continue;
            assertTrue(Float.isFinite(a.deviation[i]));
            float[] v=a.deviation.clone();v[i]+=.04f;
            assertTrue(BrowDesignCriteria.score(c,new BrowDesignCriteria.Assessment(v,true),a)>start);
            v[i]=Float.NaN;
            assertFalse(Float.isFinite(BrowDesignCriteria.score(c,new BrowDesignCriteria.Assessment(v,true),a)));
        }
        assertFalse(Float.isFinite(BrowDesignCriteria.score(c,new BrowDesignCriteria.Assessment(a.deviation,false),a)));
    }
    @Test public void selectedTailReferencesAndMissingCupidAreExplicit(){
        float[][] p=BrowConstructionTest.face();BrowConstruction.Result r=BrowConstructionTest.compute(p,BrowConstruction.BOTH);
        BrowDesignCriteria.Context nasal=BrowDesignCriteria.context(r,p[0],BrowConstruction.NASAL,Float.NaN);
        BrowDesignCriteria.Context cupid=BrowDesignCriteria.context(r,p[0],BrowConstruction.CUPID,Float.NaN);
        BrowDesignCriteria.Context both=BrowDesignCriteria.context(r,p[0],BrowConstruction.BOTH,Float.NaN);
        assertEquals(BrowConstruction.NASAL,nasal.tailReference[0]);assertEquals(BrowConstruction.CUPID,cupid.tailReference[0]);
        float n=BrowDesignCriteria.evaluate(nasal,r).deviation[3],c=BrowDesignCriteria.evaluate(cupid,r).deviation[3],
            b=BrowDesignCriteria.evaluate(both,r).deviation[3];
        assertTrue(b<=n+1e-6&&b<=c+1e-6);
        BrowDesignCriteria.Context missing=BrowDesignCriteria.context(r,null,BrowConstruction.CUPID,Float.NaN);
        assertEquals(-1,missing.tailReference[0]);assertTrue(Float.isNaN(BrowDesignCriteria.evaluate(missing,r).deviation[3]));
    }
    @Test public void dynamicsModulatesSymmetryAndIsOneUse(){
        float[][] p=BrowConstructionTest.face();BrowConstruction.Result r=BrowConstructionTest.compute(p,BrowConstruction.NASAL);
        BrowDesignCriteria.Context stable=BrowDesignCriteria.context(r,p[0],0,.0f),variable=BrowDesignCriteria.context(r,p[0],0,.08f);
        BrowDesignCriteria.Assessment a=BrowDesignCriteria.evaluate(stable,r),b=BrowDesignCriteria.evaluate(variable,r);
        assertEquals(15,a.measured());assertEquals(.08,b.deviation[7],.0001);
        assertTrue(variable.bilateralWeight<stable.bilateralWeight);
        float[] va=a.deviation.clone(),vb=b.deviation.clone();va[6]+=.05f;vb[6]+=.05f;
        float costA=BrowDesignCriteria.score(stable,new BrowDesignCriteria.Assessment(va,true),a)-BrowDesignCriteria.score(stable,a,a);
        float costB=BrowDesignCriteria.score(variable,new BrowDesignCriteria.Assessment(vb,true),b)-BrowDesignCriteria.score(variable,b,b);
        assertTrue(costB<costA);
        assertTrue(BrowRelaxationCheck.publishVariation(.03f,1000));assertTrue(BrowRelaxationCheck.hasVariation(1500));
        assertEquals(.03,BrowRelaxationCheck.consumeVariation(1500),.0001);assertFalse(BrowRelaxationCheck.hasVariation(1501));
        assertTrue(BrowRelaxationCheck.publishVariation(.02f,2000));assertTrue(Float.isNaN(BrowRelaxationCheck.consumeVariation(602001)));
        float[] offsets=new float[20];BrowDesignHandoff.publish(offsets,BrowConstruction.CUPID);
        assertEquals(BrowConstruction.CUPID,BrowDesignHandoff.take().tailMode);assertNull(BrowDesignHandoff.take());
    }
}
