package com.browlab.app;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.util.Size;
import androidx.annotation.OptIn;
import androidx.camera.core.ImageInfo;
import androidx.camera.core.ImageProxy;
import androidx.camera.view.TransformExperimental;
import androidx.camera.view.transform.OutputTransform;
import java.lang.reflect.Proxy;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Exercise CameraX itself, including source inversion, on an Android test runtime. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, manifest=Config.NONE)
@OptIn(markerClass=TransformExperimental.class)
public class CameraFrameMappingTest {
    private static ImageProxy image(int rotation) {
        ClassLoader loader = CameraFrameMappingTest.class.getClassLoader();
        ImageInfo info = (ImageInfo) Proxy.newProxyInstance(loader, new Class[]{ImageInfo.class},
                (p, m, args) -> {
                    if (m.getName().equals("getRotationDegrees")) return rotation;
                    throw new AssertionError(m.getName());
                });
        return (ImageProxy) Proxy.newProxyInstance(loader, new Class[]{ImageProxy.class},
                (p, m, args) -> {
                    switch (m.getName()) {
                        case "getImageInfo": return info;
                        case "getWidth": return 640;
                        case "getHeight": return 480;
                        case "getCropRect": return new Rect(100,40,500,440);
                        default: throw new AssertionError(m.getName());
                    }
                });
    }

    @Test public void actualCameraXFactoryMapsRawViewportOnce() {
        int[] cos = {1,0,-1,0}, sin = {0,1,0,-1};
        for (int i=0; i<4; i++) {
            for (int mirror : new int[]{1,-1}) {
                Matrix transform = new Matrix();
                transform.setValues(new float[]{
                        600*mirror*cos[i],-600*mirror*sin[i],600,
                        600*sin[i],600*cos[i],600,0,0,1});
                OutputTransform target = new OutputTransform(transform,new Size(400,400));
                float[] matrix = CameraFrameMapping.rawToPreview(image(90*i),target);
                assertTrue("rotation=" + 90*i + " mirror=" + mirror,
                        BrowCoordinateMapper.matchesViewport(matrix,90*i,mirror<0,
                                100,40,500,440,1200,1200));
                float[] pair = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                        new float[]{.32f,.48f,.61f,.48f},640,480,90*i,matrix);
                assertEquals(pair[1],pair[3],.05f);
                assertEquals(mirror > 0,pair[2] > pair[0]);
            }
        }
    }
}
