package com.browlab.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class BrowRelaxationCheckTest {
    private BrowRelaxationCheck.Sample sample(float a,float b,float shift,float pose){
        return new BrowRelaxationCheck.Sample(180,1,0,pose,.4f,1,new float[]{a,b},
                new float[]{-.4f+shift,-.6f+shift,-.8f+shift,-.4f,-.6f,-.8f});
    }
    @Test public void stableOpenClosedComparison(){
        BrowRelaxationCheck c=new BrowRelaxationCheck();c.start(0);
        BrowRelaxationCheck.Sample open=sample(.22f,.23f,0,0),closed=sample(.04f,.03f,.02f,0);
        assertEquals(BrowRelaxationCheck.State.OPEN,c.offer(open,0));
        assertEquals(BrowRelaxationCheck.State.OPEN,c.offer(open,120));
        assertEquals(BrowRelaxationCheck.State.CLOSED,c.offer(open,240));
        c.offer(closed,350);c.offer(closed,470);
        assertEquals(BrowRelaxationCheck.State.DONE,c.offer(closed,590));
        assertTrue(c.result().contains("+2.0%"));assertTrue(c.result().contains("no distingue"));
    }
    @Test public void rejectOneEyeAndChangedPose(){
        BrowRelaxationCheck c=new BrowRelaxationCheck();c.start(0);
        BrowRelaxationCheck.Sample open=sample(.22f,.22f,0,0);
        c.offer(open,0);c.offer(open,120);c.offer(open,240);
        for(int i=0;i<4;i++)c.offer(sample(.03f,.22f,0,0),400+i*150);
        for(int i=0;i<4;i++)c.offer(sample(.03f,.03f,0,.2f),1100+i*150);
        assertEquals(BrowRelaxationCheck.State.CLOSED,c.state());
        assertEquals(BrowRelaxationCheck.State.EXPIRED,c.tick(13000));
        assertEquals("Comparación incompleta.",c.result());
    }
    @Test public void missingFramesRestartStabilityAndCancelClearsResult(){
        BrowRelaxationCheck c=new BrowRelaxationCheck();c.start(0);
        BrowRelaxationCheck.Sample open=sample(.22f,.22f,0,0);
        c.offer(open,0);c.offer(open,120);c.discardUnstable();c.offer(open,240);
        assertEquals(BrowRelaxationCheck.State.OPEN,c.offer(open,360));
        assertEquals(BrowRelaxationCheck.State.CLOSED,c.offer(open,480));
        c.cancel();assertEquals(BrowRelaxationCheck.State.IDLE,c.state());
    }
    @Test public void realLandmarkApertureAndInvalidLids(){
        float[][] p=BrowConstructionTest.face();
        BrowRelaxationCheck.Sample s=BrowRelaxationCheck.Sample.from(i->p[i]);
        assertNotNull(s);assertEquals(.22,s.aperture[0],.0001);assertEquals(.22,s.aperture[1],.0001);
        p[159]=null;assertNull(BrowRelaxationCheck.Sample.from(i->p[i]));
    }
}
