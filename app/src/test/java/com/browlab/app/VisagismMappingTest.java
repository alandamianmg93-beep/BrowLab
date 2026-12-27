package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class VisagismMappingTest {
    private static float[][] face(){
        float[][] p=new float[478][];
        p[133]=new float[]{260,200};p[33]=new float[]{160,200};
        p[362]=new float[]{340,200};p[263]=new float[]{440,200};
        p[98]=new float[]{265,285};p[327]=new float[]{335,285};
        p[1]=new float[]{300,270};p[10]=new float[]{300,70};
        p[152]=new float[]{300,475};p[234]=new float[]{145,260};p[454]=new float[]{455,260};
        for(int s=0;s<2;s++){
            int c=VisagismMapping.IRIS_CENTER[s];
            float x=s==0?210:390;
            p[c]=new float[]{x,200};
            p[c+1]=new float[]{x-16,200};p[c+2]=new float[]{x,185};
            p[c+3]=new float[]{x+16,200};p[c+4]=new float[]{x,215};
        }
        return p;
    }
    private static VisagismMapping.Landmarks of(float[][] p){return i->p[i];}
    @Test public void tailPassesThroughActualCanthusAndNose(){
        float[][] p=face(); VisagismMapping.Side m=VisagismMapping.side(of(p),0);
        assertNotNull(m);assertEquals(1,m.tailAt(0),.0001);
        assertEquals(m.alaU,m.tailAt(m.alaV),.0001);
        float v=-.6f,u=m.tailAt(v);
        float[] q=m.point(u,v);
        float[] ala=p[98],outer=p[33];
        assertEquals(0,(q[0]-ala[0])*(outer[1]-ala[1])-(q[1]-ala[1])*(outer[0]-ala[0]),.02);
        assertTrue(m.irisUsable);assertEquals(.66f,m.limbus,.001);
        assertEquals(-.05f,m.headMin(),.001);
    }
    @Test public void projectionIsMirrorAndRollInvariant(){
        float[][] p=face();VisagismMapping.Side before=VisagismMapping.side(of(p),0);
        VisagismMapping.Plane original=VisagismMapping.plane(of(p),before,VisagismMapping.side(of(p),1));
        assertNotNull(original);
        double angle=.25;
        for(int i=0;i<p.length;i++) if(p[i]!=null){
            double x=-p[i][0],y=p[i][1];
            p[i]=new float[]{(float)(x*Math.cos(angle)-y*Math.sin(angle)+650),
                    (float)(x*Math.sin(angle)+y*Math.cos(angle)+50)};
        }
        VisagismMapping.Side after=VisagismMapping.side(of(p),0);
        assertNotNull(after);
        assertEquals(before.alaU,after.alaU,.001);
        assertEquals(before.tailAt(-.6f),after.tailAt(-.6f),.001);
        assertEquals(before.limbus,after.limbus,.001);
        VisagismMapping.Plane transformed=VisagismMapping.plane(of(p),after,VisagismMapping.side(of(p),1));
        assertNotNull(transformed);assertEquals(original.aspect,transformed.aspect,.001);
    }
    @Test public void verticalFollowsTheCommonFacialAxis(){
        float[][] p=face();p[33][1]=217;p[263][1]=192;
        VisagismMapping.Side a=VisagismMapping.side(of(p),0),b=VisagismMapping.side(of(p),1);
        VisagismMapping.Plane plane=VisagismMapping.plane(of(p),a,b);
        assertNotNull(plane);
        float[] start=a.point(a.alaU,a.alaV),end=a.point(a.verticalAt(plane,a.alaU,a.alaV,-.9f),-.9f);
        assertEquals(plane.horizontal(start),plane.horizontal(end),.001);
    }
    @Test public void rejectIrisSideGazeAndObliqueFace(){
        float[][] p=face();p[468][0]=251;
        VisagismMapping.Side a=VisagismMapping.side(of(p),0);
        assertNotNull(a);assertFalse(a.irisUsable);
        assertTrue(Float.isNaN(a.limbus));assertEquals(.75f,a.archMin(),.0001);
        p[1][0]=350;
        assertNull(VisagismMapping.plane(of(p),a,VisagismMapping.side(of(p),1)));
        p[98]=null;assertNull(VisagismMapping.side(of(p),0));
    }
    @Test public void optimisationIsBoundedByObservedBands(){
        float[][] p=face();VisagismMapping.Side a=VisagismMapping.side(of(p),0),b=VisagismMapping.side(of(p),1);
        float[][] pa=NaturalBrowContourTest.points(a.eye),pb=NaturalBrowContourTest.points(b.eye);
        float[] oa=new float[10],ob=new float[10];
        oa[2]=.025f;oa[7]=-.025f;ob[2]=.015f;ob[7]=-.015f;
        VisagismDesign.Input ia=new VisagismDesign.Input(a,pa[0],pa[1],oa);
        VisagismDesign.Input ib=new VisagismDesign.Input(b,pb[0],pb[1],ob);
        float[] out=VisagismDesign.optimise(ia,ib,VisagismMapping.plane(of(p),a,b));
        assertNotNull(out);assertEquals(20,out.length);
        for(int s=0;s<2;s++){
            float[] base=s==0?oa:ob;VisagismDesign.Input input=s==0?ia:ib;
            for(int j=0;j<10;j++){
                float delta=out[s*10+j]-base[j];
                if(j==0||j==4||j==5||j==9)assertEquals(0,delta,.00001);
                else {
                    if(j<5)assertTrue(delta>=-.0001);else assertTrue(delta<=.0001);
                    assertTrue(Math.abs(delta)<=Math.min(.028f,input.bandWidth(Math.min(j,9-j))*.08f)+.0001);
                }
            }
        }
        assertNull(VisagismDesign.optimise(ia,ib,null));
    }
}
