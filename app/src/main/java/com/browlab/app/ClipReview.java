package com.browlab.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** One worker, one frame at a time. Only a selected JPEG is persisted. */
final class ClipReview {
    interface Progress { void update(int current, int total); }

    static final class Frame {
        final Bitmap thumbnail;
        final byte[] jpeg;
        final VideoRanking.Sample sample;
        final String note;
        boolean suggested;
        Frame(Bitmap thumbnail, byte[] jpeg, VideoRanking.Sample sample, String note) {
            this.thumbnail = thumbnail;
            this.jpeg = jpeg;
            this.sample = sample;
            this.note = note;
        }
        String label() {
            String direction;
            switch (sample.pose) {
                case FRONT: direction = "Frontal"; break;
                case IMAGE_LEFT: direction = "Nariz hacia ←"; break;
                case IMAGE_RIGHT: direction = "Nariz hacia →"; break;
                default: direction = "Revisión manual";
            }
            return (suggested ? "★  " : "") + direction
                    + String.format(java.util.Locale.getDefault(),"  ·  %.2f s",sample.timeMs/1000f);
        }
    }

    static List<Frame> analyze(Context context, Uri uri, Progress progress) throws Exception {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        List<Frame> result = new ArrayList<>();
        List<VideoRanking.Sample> samples = new ArrayList<>();
        FaceLandmarker model = null;
        try {
            retriever.setDataSource(context,uri);
            String duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long[] times = VideoRanking.times(duration == null ? 0 : Long.parseLong(duration));
            try {
                model = FaceLandmarker.createFromOptions(context,
                        FaceLandmarker.FaceLandmarkerOptions.builder()
                                .setBaseOptions(BaseOptions.builder()
                                        .setModelAssetPath("face_landmarker.task").build())
                                .setRunningMode(RunningMode.IMAGE).setNumFaces(2)
                                .setMinFaceDetectionConfidence(.55f)
                                .setMinFacePresenceConfidence(.55f).build());
            } catch (RuntimeException unavailable) {
                // Manual browsing remains available when the model cannot initialize.
            }
            long retained = 0;
            for (int i=0; i<times.length; i++) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                progress.update(i+1,times.length);
                Bitmap bitmap;
                try {
                    bitmap = retriever.getScaledFrameAtTime(times[i]*1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST,1280,1280);
                } catch (RuntimeException unreadable) { continue; }
                if (bitmap == null) continue;
                try {
                    Frame frame = inspect(bitmap,times[i],model);
                    if (frame == null) continue;
                    boolean duplicate = false;
                    for (Frame existing : result) {
                        if (java.util.Arrays.equals(frame.jpeg,existing.jpeg)) { duplicate=true; break; }
                    }
                    if (duplicate) { frame.thumbnail.recycle(); continue; }
                    retained += frame.jpeg.length;
                    if (retained > 32L * 1024 * 1024) { frame.thumbnail.recycle(); break; }
                    samples.add(frame.sample);
                    result.add(frame);
                } finally {
                    bitmap.recycle();
                }
            }
        } finally {
            try { retriever.release(); } catch (Exception ignored) {}
            if (model != null) model.close();
        }
        if (result.isEmpty()) throw new IllegalStateException("No se pudieron leer fotogramas del vídeo.");
        EnumMap<VideoRanking.Pose,VideoRanking.Sample> best = VideoRanking.shortlist(samples);
        for (Frame frame : result) frame.suggested = best.get(frame.sample.pose) == frame.sample;
        result.sort((a,b) -> {
            if (a.suggested != b.suggested) return a.suggested ? -1 : 1;
            if (a.suggested) return a.sample.pose.compareTo(b.sample.pose);
            return Long.compare(a.sample.timeMs,b.sample.timeMs);
        });
        return result;
    }

    private static Frame inspect(Bitmap frame, long time, FaceLandmarker model) {
        int w = frame.getWidth(), h = frame.getHeight();
        if (w < 3 || h < 3) return null;
        float ratio = 300f / Math.max(w,h);
        Bitmap small = Bitmap.createScaledBitmap(frame, Math.max(1,Math.round(w*ratio)),
                Math.max(1,Math.round(h*ratio)), true);
        if (small == frame) small = frame.copy(Bitmap.Config.ARGB_8888,false);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!frame.compress(Bitmap.CompressFormat.JPEG,94,bytes)) return null;
        int count = -1;
        float offset = Float.NaN;
        ImageQualityAssessor.Metrics quality = measure(frame,null);
        String reason = "Modelo no disponible";
        if (model != null) {
            MPImage input = new BitmapImageBuilder(frame.copy(Bitmap.Config.ARGB_8888,false)).build();
            try {
                List<List<NormalizedLandmark>> faces = model.detect(input).faceLandmarks();
                count = faces.size();
                if (count == 1) {
                    List<NormalizedLandmark> face = faces.get(0);
                    float[][] xy = new float[face.size()][2];
                    for (int i=0; i<xy.length; i++) {
                        xy[i][0]=face.get(i).x();
                        xy[i][1]=face.get(i).y();
                    }
                    offset = ViewOrientationAssessor.noseOffset(xy);
                    // Rank on the less detailed eyebrow patch when both are visible.
                    EyebrowRegionAssessor.Region a = EyebrowRegionAssessor.compute(xy,
                            EyebrowRegionAssessor.BROW_A,w,h);
                    EyebrowRegionAssessor.Region b = EyebrowRegionAssessor.compute(xy,
                            EyebrowRegionAssessor.BROW_B,w,h);
                    if (a != null && b != null) {
                        ImageQualityAssessor.Metrics first = measure(frame,a), second = measure(frame,b);
                        quality = first.laplacianVariance < second.laplacianVariance ? first : second;
                        reason = "Detalle local orientativo";
                    } else {
                        reason = "Revisa la visibilidad de ambas cejas";
                        offset = Float.NaN;
                    }
                } else reason = count > 1 ? "Varios rostros" : "No se encontró un rostro";
            } catch (RuntimeException failure) {
                count = -1;
                reason = "Sin análisis facial de este fotograma";
            } finally { input.close(); }
        }
        VideoRanking.Sample sample = new VideoRanking.Sample(time,count,offset,quality.warnings.size(),
                quality.laplacianVariance,quality.clippedPixelFraction);
        return new Frame(small,bytes.toByteArray(),sample,reason
                + (quality.hasWarnings() ? " · " + quality.summary() : ""));
    }

    private static ImageQualityAssessor.Metrics measure(Bitmap frame, EyebrowRegionAssessor.Region r) {
        int width = r == null ? frame.getWidth() : r.width();
        int height = r == null ? frame.getHeight() : r.height();
        int w = Math.min(128,width), h = Math.min(96,height);
        int[] pixels = new int[w*h];
        for (int y=0;y<h;y++) {
            int sy = (r==null?0:r.top) + y*(height-1)/(h-1);
            for (int x=0;x<w;x++) {
                int sx = (r==null?0:r.left) + x*(width-1)/(w-1);
                pixels[y*w+x]=frame.getPixel(sx,sy);
            }
        }
        return r == null ? ImageQualityAssessor.analyze(width,height,w,h,pixels)
                : ImageQualityAssessor.analyzePatch(width,height,w,h,pixels);
    }
}
