package com.browlab.app;

/**
 * Temporal consistency of a single face in one fixed preview. Geometric
 * continuity cannot establish identity or detect a specific occluding object.
 * Times refer to frame acquisition, not to completion of inference.
 */
final class LiveContinuity {
    static final long MAX_AGE_MS = 320;
    static final long GHOST_MS = 160;
    enum State { SEARCHING, CHECKING, TRACKING, FADED, DISCONTINUITY }
    private int consecutive;
    private long last = -1;
    private float noseX, noseY, span, eyeX, eyeY;
    private boolean steady;

    void clear() {
        consecutive = 0;
        last = -1;
        steady = false;
    }

    State missing(long now) {
        if (steady && last >= 0 && now >= last && now - last < GHOST_MS) {
            consecutive = 0;
            return State.FADED;
        }
        clear();
        return State.SEARCHING;
    }

    State observe(long timestamp, long now, float x, float y, float cheekSpan,
                  float leftEyeX, float leftEyeY, float rightEyeX, float rightEyeY) {
        float ex = rightEyeX - leftEyeX;
        float ey = rightEyeY - leftEyeY;
        if (timestamp < 0 || now < timestamp || now - timestamp >= MAX_AGE_MS
                || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(cheekSpan)
                || !Float.isFinite(ex) || !Float.isFinite(ey)
                || cheekSpan <= 0 || Math.hypot(ex, ey) < cheekSpan * .20) {
            clear();
            return State.SEARCHING;
        }
        boolean previous = last >= 0;
        double shift = previous ? Math.hypot(x - noseX, y - noseY) / span : 0;
        double scale = previous ? Math.abs(cheekSpan / span - 1) : 0;
        double eyes = previous ? Math.hypot(ex - eyeX, ey - eyeY) / span : 0;
        boolean jump = previous && (timestamp <= last || timestamp - last >= MAX_AGE_MS
                || shift > .20 || scale > .24 || eyes > .18);
        if (jump || (consecutive < 3 && (shift > .075 || scale > .10 || eyes > .09))) {
            consecutive = 0;
        }
        consecutive = Math.min(3, consecutive + 1);
        steady = consecutive == 3 && shift < .025 && scale < .035 && eyes < .035;
        last = timestamp;
        noseX = x;
        noseY = y;
        span = cheekSpan;
        eyeX = ex;
        eyeY = ey;
        if (jump) return State.DISCONTINUITY;
        return consecutive == 3 ? State.TRACKING : State.CHECKING;
    }
}
