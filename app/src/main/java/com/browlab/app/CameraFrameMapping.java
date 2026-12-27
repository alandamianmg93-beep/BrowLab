package com.browlab.app;

import android.graphics.Matrix;
import androidx.annotation.OptIn;
import androidx.camera.core.ImageProxy;
import androidx.camera.view.TransformExperimental;
import androidx.camera.view.transform.CoordinateTransform;
import androidx.camera.view.transform.ImageProxyTransformFactory;
import androidx.camera.view.transform.OutputTransform;

@OptIn(markerClass = TransformExperimental.class)
final class CameraFrameMapping {
    private CameraFrameMapping() {}

    static float[] rawToPreview(ImageProxy image, OutputTransform preview) {
        // The mapper already converts upright landmarks back to original buffer
        // pixels. CoordinateTransform inverts its source. Keep both flags off.
        ImageProxyTransformFactory factory = new ImageProxyTransformFactory();
        factory.setUsingCropRect(false);
        factory.setUsingRotationDegrees(false);
        Matrix result = new Matrix();
        new CoordinateTransform(factory.getOutputTransform(image), preview).transform(result);
        float[] values = new float[9];
        result.getValues(values);
        return values;
    }
}
