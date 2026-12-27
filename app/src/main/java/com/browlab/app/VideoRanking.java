package com.browlab.app;

import java.util.EnumMap;
import java.util.List;

/** Image directions only. A mirrored selfie does not establish anatomical laterality. */
final class VideoRanking {
    enum Pose { FRONT, IMAGE_LEFT, IMAGE_RIGHT, UNKNOWN }
    static final class Sample {
        final long timeMs;
        final Pose pose;
        private final double cost;
        Sample(long timeMs, int faceCount, float offset, int warnings, float detail, float clipped) {
            this.timeMs = timeMs;
            float magnitude = Math.abs(offset);
            if (faceCount != 1 || !Float.isFinite(offset) || !Float.isFinite(detail)
                    || detail < 0 || !Float.isFinite(clipped) || clipped < 0 || clipped > 1
                    || warnings < 0 || magnitude > ViewOrientationAssessor.PROFILE_MAX_ABS_OFFSET) {
                pose = Pose.UNKNOWN;
                cost = Double.POSITIVE_INFINITY;
                return;
            }
            // Keep the front and turn bins disjoint. A weak turn is ambiguous.
            if (magnitude <= .10f) pose = Pose.FRONT;
            else if (magnitude >= .18f) pose = offset < 0 ? Pose.IMAGE_LEFT : Pose.IMAGE_RIGHT;
            else pose = Pose.UNKNOWN;
            // Only orders candidates within one clip. Never a confidence or acceptance score.
            double distance = Math.abs(magnitude - (pose == Pose.FRONT ? 0 : .32));
            cost = distance * 3 + .35 * warnings + 2 * clipped + 1.0 / (1 + detail / 65.0);
        }
    }

    static EnumMap<Pose,Sample> shortlist(List<Sample> samples) {
        EnumMap<Pose,Sample> best = new EnumMap<>(Pose.class);
        for (Sample candidate : samples) {
            if (candidate.pose == Pose.UNKNOWN) continue;
            Sample old = best.get(candidate.pose);
            if (old == null || candidate.cost < old.cost
                    || (candidate.cost == old.cost && candidate.timeMs < old.timeMs)) {
                best.put(candidate.pose, candidate);
            }
        }
        return best;
    }

    static long[] times(long durationMs) {
        if (durationMs <= 0 || durationMs > 10000) {
            throw new IllegalArgumentException("Elige un vídeo de hasta 10 segundos.");
        }
        int count = (int) Math.min(durationMs, Math.min(24, Math.max(6, (durationMs+299)/300)));
        long[] times = new long[count];
        for (int i=0;i<count;i++) times[i] = i * (durationMs-1) / Math.max(1,count-1);
        return times;
    }
}
