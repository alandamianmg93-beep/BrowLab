package com.browlab.app;

/** One observed view, with the model's estimated depth in image-width units. */
final class RelativeFaceMesh {
    final float[][] vertices;
    final float[] center;
    final float span;
    final int imageWidth,imageHeight;

    RelativeFaceMesh(float[][] normalized,int width,int height) {
        if (width<=0 || height<=0 || normalized==null || normalized.length<FaceTopology.VERTICES)
            throw new IllegalArgumentException("Incomplete facial observation");
        imageWidth=width;
        imageHeight=height;
        vertices=new float[FaceTopology.VERTICES][3];
        float minX=Float.POSITIVE_INFINITY,maxX=Float.NEGATIVE_INFINITY;
        float minY=Float.POSITIVE_INFINITY,maxY=Float.NEGATIVE_INFINITY;
        for (int i=0;i<vertices.length;i++) {
            float[] p=normalized[i];
            if (p==null || p.length<3 || !Float.isFinite(p[0]) || !Float.isFinite(p[1])
                    || !Float.isFinite(p[2])) throw new IllegalArgumentException("Invalid landmark");
            vertices[i]=new float[]{p[0]*width,p[1]*height,p[2]*width};
            minX=Math.min(minX,vertices[i][0]); maxX=Math.max(maxX,vertices[i][0]);
            minY=Math.min(minY,vertices[i][1]); maxY=Math.max(maxY,vertices[i][1]);
        }
        span=Math.max(maxX-minX,maxY-minY);
        if (!Float.isFinite(span) || span<5) throw new IllegalArgumentException("Degenerate face");
        center=new float[]{(minX+maxX)/2,(minY+maxY)/2,vertices[1][2]};
    }

    float[][] rotate(float yaw,float pitch) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch))
            throw new IllegalArgumentException("Invalid rotation");
        double c=Math.cos(yaw),s=Math.sin(yaw),cp=Math.cos(pitch),sp=Math.sin(pitch);
        float[][] out=new float[vertices.length][3];
        for (int i=0;i<vertices.length;i++) {
            float x=(vertices[i][0]-center[0])/span, y=(vertices[i][1]-center[1])/span;
            float z=(vertices[i][2]-center[2])/span;
            double rz=-s*x+c*z;
            out[i][0]=(float)(c*x+s*z);
            out[i][1]=(float)(cp*y-sp*rz);
            out[i][2]=(float)(sp*y+cp*rz);
        }
        return out;
    }

    static float signedArea(float[] a,float[] b,float[] c) {
        return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]);
    }
    boolean observedTriangle(int a,int b,int c) {
        for (int i : new int[]{a,b,c}) {
            float[] p=vertices[i];
            if (p[0]<0 || p[0]>imageWidth || p[1]<0 || p[1]>imageHeight) return false;
        }
        return signedArea(vertices[a],vertices[b],vertices[c])<-.001f;
    }
}
