package com.browlab.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdaptiveStartTest {
    static float[][] sample(){
        float[][] f=BrowConstructionTest.face();
        f[245]=new float[]{279,206};f[188]=new float[]{281,217};
        f[465]=new float[]{321,206};f[412]=new float[]{319,217};
        return f;
    }
    static VisagismDesign.Input input(float[][] f,int i){
        VisagismMapping.Side r=VisagismMapping.side(j->f[j],i);
        float[] x=new float[10],y=new float[10];
        for(int j=0;j<10;j++){
            float[] pt=f[BrowReference.CHAINS[i][j]];x[j]=pt[0];y[j]=pt[1];
        }
        return new VisagismDesign.Input(r,x,y,new float[10]);
    }
    static VisagismDesign.Plan preview(float[][] f,int method){
        return VisagismDesign.adaptive(input(f,0),input(f,1),j->f[j],0,Float.NaN,method,null);
    }
    @Test public void distinctStartMethodsChangePhysicalContours(){
        float[][] f=sample();
        assertEquals(2,BrowConstructionTest.count(BrowConstructionTest.compute(f,0),BrowConstruction.Kind.BRIDGE));
        VisagismDesign.Plan eye=preview(f,3),bridge=preview(f,2);
        assertNotNull(eye);assertNotNull(bridge);
        assertTrue(eye.curve(0).headLimit>bridge.curve(0).headLimit);
        for(int m=0;m<5;m++){
            VisagismDesign.Plan p=preview(f,m);
            assertNotNull(p);assertTrue(p.finalCost<=p.initialCost);
            assertFalse(p.contrastSupported);assertTrue(p.audit().contains(StartMapping.NAMES[m]));
            assertEquals(40,p.offsets.length);
            for(int i=0;i<2;i++){
                VisagismDesign.Input r=input(f,i);
                NaturalBrowContour shown=r.curve(java.util.Arrays.copyOfRange(p.offsets,i*10,i*10+10),p.offsets,i);
                assertEquals(p.curve(i).headLimit,shown.headLimit,.00001);
                assertEquals(p.curve(i).u[4],shown.u[4],.00001);
                assertTrue(Math.abs(shown.headLimit-p.context.baseline.curve[i].headLimit)<.091f);
            }
        }
    }
    @Test public void missingBridgeIsNotFabricated(){
        float[][] f=sample();f[188]=null;
        assertNull(preview(f,StartMapping.BRIDGE));assertNotNull(preview(f,StartMapping.AUTO));
        assertTrue(preview(f,StartMapping.COMBINED).changes().contains("Puente sin referencia"));
    }
    @Test public void rotatedAndMirroredFaceProducesSameLocalPlan(){
        float[][] f=sample();VisagismDesign.Plan a=preview(f,0);
        for(float[] q:f)if(q!=null){float x=q[0];q[0]=800-.96f*x-.28f*q[1];q[1]=.96f*q[1]-.28f*x+250;}
        VisagismDesign.Plan b=preview(f,0);assertNotNull(b);
        for(int i=0;i<2;i++)assertEquals(a.context.mapping.goal[i],b.context.mapping.goal[i],.00001);
    }
    @Test public void flatAndClippedPatchesDoNotSupportMovingAnEnd(){
        float[][] f=sample();VisagismDesign.Input a=input(f,0);
        for(float value:new float[]{125f,Float.NaN,0f,255f}){
            BrowTexture t=BrowTexture.read(a.map.eye,a.curve(a.observed),(x,y)->value);
            assertEquals(0,t.count);assertNull(t.bands(a.x,a.y));assertEquals(0,t.supportedShift(-.2f,.07f,true),.0001);
        }
    }
    @Test public void sampledBandAndTransfer(){
        float[][] f=sample();VisagismDesign.Input a=input(f,0),b=input(f,1);
        BrowTexture[] textures=new BrowTexture[2];
        for(int i=0;i<2;i++){
            VisagismDesign.Input r=i==0?a:b;BrowReference e=r.map.eye;
            NaturalBrowContour c=r.curve(r.observed);
            textures[i]=BrowTexture.read(e,c,(x,y)->{
                float u=e.u(x-e.x,y-e.y),v=e.v(x-e.x,y-e.y);
                return u>c.headLimit&&u<c.u[4]&&v>BrowConstruction.edge(c,u,true)
                    &&v<BrowConstruction.edge(c,u,false)?60:170;
            });
            assertTrue(textures[i].count>30);assertNotNull(textures[i].bands(r.x,r.y));
        }
        VisagismDesign.Plan p=VisagismDesign.adaptive(a,b,j->f[j],1,Float.NaN,0,textures);
        assertTrue(p.contrastSupported);BrowDesignHandoff.publish(p.offsets,1,3);
        BrowDesignHandoff.Reviewed review=BrowDesignHandoff.take();
        assertEquals(3,review.startMode);assertEquals(1,review.tailMode);assertEquals(40,review.offsets.length);
        assertNull(BrowDesignHandoff.take());
    }
}
