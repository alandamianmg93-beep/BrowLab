package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class RelativeFaceMeshTest {
    private float[][] sample() {
        float[][] p=new float[468][3];
        for (float[] point:p) { point[0]=.5f;point[1]=.5f; }
        p[10]=new float[]{.3f,.2f,0};
        p[152]=new float[]{.7f,.8f,0};
        p[168]=new float[]{.5f,.4f,-.1f};
        return p;
    }
    @Test public void topologyHasOnlyValidNondegenerateIndexTriples(){
        assertEquals(898*3,FaceTopology.TRIANGLES.length);
        for(int i=0;i<FaceTopology.TRIANGLES.length;i+=3){
            int a=FaceTopology.TRIANGLES[i],b=FaceTopology.TRIANGLES[i+1],c=FaceTopology.TRIANGLES[i+2];
            assertTrue(a>=0&&a<468&&b>=0&&b<468&&c>=0&&c<468);
            assertTrue(a!=b&&a!=c&&b!=c);
        }
    }
    @Test public void turningChangesDepthAndScreenCoordinatesWithoutChangingDistance(){
        RelativeFaceMesh mesh=new RelativeFaceMesh(sample(),1000,1500);
        float[][] a=mesh.rotate(0,0),b=mesh.rotate(.65f,.3f);
        assertNotEquals(a[168][0],b[168][0],.001f);
        assertEquals(distance(a[10],a[168]),distance(b[10],b[168]),.00001f);
    }
    @Test public void zeroRotationUsesImageAspectAndRelativeDepth(){
        RelativeFaceMesh mesh=new RelativeFaceMesh(sample(),1000,1500);
        float[][] a=mesh.rotate(0,0);
        assertEquals(400f/900f,a[152][0]-a[10][0],.00001f);
        assertEquals(1f,a[152][1]-a[10][1],.00001f);
        assertEquals(-100f/900f,a[168][2],.00001f);
    }
    @Test(expected=IllegalArgumentException.class) public void missingLandmarksRejected(){
        new RelativeFaceMesh(new float[10][3],100,100);
    }
    @Test(expected=IllegalArgumentException.class) public void invalidDepthRejected(){
        float[][] p=sample();p[200][2]=Float.NaN;new RelativeFaceMesh(p,1000,1000);
    }
    private float distance(float[] a,float[] b){
        float x=a[0]-b[0],y=a[1]-b[1],z=a[2]-b[2];
        return (float)Math.sqrt(x*x+y*y+z*z);
    }
}
