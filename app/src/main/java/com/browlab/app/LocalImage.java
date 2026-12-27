package com.browlab.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.io.IOException;

/** Decode EXIF orientation and limit size before allocating a software bitmap. */
final class LocalImage {
    private LocalImage() {}
    static Bitmap decode(Context context, Uri uri, int limit) throws IOException {
        ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);
        return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            float scale = (float)limit / Math.max(w,h);
            if (scale < 1) decoder.setTargetSize(Math.max(1, Math.round(w*scale)),
                    Math.max(1, Math.round(h*scale)));
        });
    }
}
