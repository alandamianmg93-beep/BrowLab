package com.browlab.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class RecoveryDesignTest {
    final float[][] f=AdaptiveStartTest.sample();
    final VisagismDesign.Input[] raw={AdaptiveStartTest.input(f,0),AdaptiveStartTest.input(f,1)};
    VisagismDesign.Plan measured(){
        VisagismDesign.Plan base=AdaptiveStartTest.preview(f,0);
        NasalSpacing n=NasalSpacing.fit(i->f[i],base.offsets,75,75);
        VisagismDesign.Plan p=n.override(base,i->f[i]);
        return new VisagismDesign.Plan(p.offsets,p.observedOffsets,p.context,p.before,p.after,p.initialCost,p.finalCost,p.candidates,true);
    }
    @Test public void refusesAnatomyOnly(){
        assertNull(new RecoveryDesign(50,null).apply(AdaptiveStartTest.preview(f,0),raw,i->f[i]));
    }
    @Test public void protectsBodyAndManualSpacing(){
        VisagismDesign.Plan p=measured();
        for(int amount:new int[]{0,50,100}){
            VisagismDesign.Plan q=new RecoveryDesign(amount,null).apply(p,raw,i->f[i]);
            assertNotNull(q);assertTrue(q.after.valid);
            assertArrayEquals(new int[]{75,75},q.context.mapping.manual);
            for(int s=0;s<2;s++){
                assertEquals(p.curve(s).headLimit,q.curve(s).headLimit,.00001f);
                assertEquals(p.curve(s).u[4],q.curve(s).u[4],.00001f);
                for(int j=1;j<=3;j++){
                    assertTrue(q.offsets[s*10+j]<=p.observedOffsets[s*10+j]+.00001f);
                    assertTrue(q.offsets[s*10+9-j]>=p.observedOffsets[s*10+9-j]-.00001f);
                }
            }
        }
    }
    @Test public void personalReferenceDoesNotModifySource(){
        VisagismDesign.Plan p=measured();
        float[] old=p.offsets.clone();
        NaturalBrowContour[] ref={p.context.baseline.curve[0].styled(1),p.context.baseline.curve[1].styled(1)};
        VisagismDesign.Plan low=new RecoveryDesign(0,ref).apply(p,raw,i->f[i]);
        VisagismDesign.Plan high=new RecoveryDesign(100,ref).apply(p,raw,i->f[i]);
        assertNotNull(low);assertNotNull(high);
        assertFalse(java.util.Arrays.equals(low.offsets,high.offsets));
        assertArrayEquals(old,p.offsets,0);
        assertTrue(BrowDesignHandoff.valid(high.offsets));
        for(int s=0;s<2;s++){
            NaturalBrowContour reconstructed=raw[s].curve(java.util.Arrays.copyOfRange(high.offsets,s*10,s*10+10),high.offsets,s);
            assertArrayEquals(reconstructed.radius,high.curve(s).radius,.00001f);
        }
    }
    @Test(expected=IllegalArgumentException.class) public void rejectExcess(){new RecoveryDesign(101,null);}
}
