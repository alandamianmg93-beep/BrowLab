package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class BrowSurfaceLockTest {
    static float[][] raw(float[][] p,int side){
        float[][] out=new float[10][];
        for(int j=0;j<10;j++)out[j]=p[BrowReference.CHAINS[side][j]].clone();
        return out;
    }
    static BrowSurfaceLock lock(float[][] p,int side){
        BrowConstruction.Result r=BrowConstructionTest.compute(p,BrowConstruction.BOTH);
        assertNotNull(r);
        return BrowSurfaceLock.capture(raw(p,side),r.side[side],r.curve[side],r.plane);
    }
    @Test public void fixedContourFollowsSurfaceAffineTransform(){
        float[][] p=BrowConstructionTest.face();
        for(int s=0;s<2;s++){
            float[][] raw=raw(p,s);
            BrowSurfaceLock l=lock(p,s);assertNotNull(l);
            BrowSurfaceLock.Projected first=l.project(raw);assertNotNull(first);
            assertTrue(first.perimeter.length>100);
            for(float[] q:raw){float x=q[0],y=q[1];q[0]=.6f*x+.12f*y+75;q[1]=-.1f*x+.94f*y+45;}
            BrowSurfaceLock.Projected turned=l.project(raw);assertNotNull(turned);
            for(int i=0;i<first.perimeter.length;i++){
                float x=first.perimeter[i][0],y=first.perimeter[i][1];
                assertEquals(.6f*x+.12f*y+75,turned.perimeter[i][0],.002);
                assertEquals(-.1f*x+.94f*y+45,turned.perimeter[i][1],.002);
            }
        }
    }
    @Test public void rejectsFoldAndCollapseAndAllowsConsistentMirror(){
        float[][] p=BrowConstructionTest.face();BrowSurfaceLock l=lock(p,0);assertNotNull(l);
        float[][] a=raw(p,0);for(float[] q:a)q[0]=600-q[0];assertNotNull(l.project(a));
        float[][] b=raw(p,0);b[2]=b[7].clone();assertNull(l.project(b));
        float[][] c=raw(p,0);for(float[] q:c)q[0]=200;assertNull(l.project(c));
        assertNull(l.project(null));
    }
    @Test public void independentVisibilityUsesDepthAndImageEvidence(){
        float[][] p=BrowConstructionTest.face();
        float[] z=new float[478];
        assertEquals(3,BrowTrackingPose.visible(i->p[i],i->z[i],.4f));
        // Lateral image: nose on the far-eye side, near A shallower
        // estimated depth; the opposite projected eye cannot be trusted.
        p[1]=new float[]{340,270};
        z[362]=z[263]=.15f;
        assertEquals(1,BrowTrackingPose.visible(i->p[i],i->z[i],.4f));
        float[] outer=p[263];p[263]=new float[]{342,200};
        assertEquals(1,BrowTrackingPose.visible(i->p[i],i->z[i],.25f));p[263]=outer;
        assertEquals(0,BrowTrackingPose.visible(i->p[i],i->Float.NaN,.4f));
        z[362]=z[263]=-.15f;
        assertEquals(0,BrowTrackingPose.visible(i->p[i],i->z[i],.4f));
        p[1]=new float[]{260,270};
        assertEquals(2,BrowTrackingPose.visible(i->p[i],i->z[i],.4f));
    }
    @Test public void apexIsHighestInFacePlaneRatherThanEyeAxis(){
        // Unequal eyelid slopes relative to the shared facial horizontal.
        float[][] p=BrowConstructionTest.face();
        p[33][1]+=26;p[263][1]-=26;
        for(int s=0;s<2;s++){
            BrowReference e=VisagismMapping.side(j->p[j],s).eye;
            float[][] b=NaturalBrowContourTest.points(e);
            for(int j=0;j<10;j++)p[BrowReference.CHAINS[s][j]]=new float[]{b[0][j],b[1][j]};
        }
        BrowConstruction.Result r=BrowConstructionTest.compute(p,BrowConstruction.BOTH);assertNotNull(r);
        boolean changed=false;
        for(int s=0;s<2;s++){
            float[] peak=VisagismMapping.apex(r.curve[s],r.side[s].eye,r.plane);
            changed|=Math.abs(peak[0]-VisagismMapping.apex(r.curve[s])[0])>.015f;
            float high=r.plane.vertical(r.side[s].point(peak[0],peak[1]));
            for(int j=0;j<=400;j++){
                float u=r.curve[s].u[0]+(r.curve[s].u[4]-r.curve[s].u[0])*j/400f;
                float h=r.plane.vertical(BrowConstruction.at(r.side[s],r.curve[s],u,true));
                assertTrue(high<=h+.002f);
            }
            assertEquals(high,r.plane.vertical(r.points[s].au),.002);
        }
        assertTrue(changed);
    }
}
