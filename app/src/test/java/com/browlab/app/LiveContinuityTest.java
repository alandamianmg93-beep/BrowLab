package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.browlab.app.LiveContinuity.State.*;

public class LiveContinuityTest {
    private final LiveContinuity tracker = new LiveContinuity();

    private LiveContinuity.State sample(int t, float x) {
        return tracker.observe(t, t + 15, x, 90, 200, 50, 40, 150, 40);
    }
    private void lock() {
        assertEquals(CHECKING, sample(0, 101));
        assertEquals(CHECKING, sample(33, 100));
        assertEquals(TRACKING, sample(66, 100));
    }
    @Test public void lossExpiresFromLastObservationNotRepeatedMissingFrames() {
        lock();
        assertEquals(FADED, tracker.missing(99));
        assertEquals(FADED, tracker.missing(220));
        assertEquals(SEARCHING, tracker.missing(226));
        assertEquals(CHECKING, sample(250, 100));
    }
    @Test public void noGhostAfterMovement() {
        lock();
        assertEquals(TRACKING, sample(100, 120));
        assertEquals(SEARCHING, tracker.missing(130));
    }
    @Test public void verifiesAgainAfterBriefGap() {
        lock();
        tracker.missing(90);
        assertEquals(CHECKING, sample(110, 101));
        assertEquals(CHECKING, sample(130, 103));
        assertEquals(TRACKING, sample(160, 101));
    }
    @Test public void jumpOrChangeOfCameraRequiresNewWindow() {
        lock();
        assertEquals(DISCONTINUITY, sample(100, 201));
        assertEquals(CHECKING, sample(140, 202));
        tracker.clear();
        assertEquals(CHECKING, sample(180, 200));
    }
    @Test public void rejectsLateAndNonFiniteFrames() {
        lock();
        assertEquals(SEARCHING, tracker.observe(80, 401, 100, 90, 200, 50, 40, 150, 40));
        assertEquals(SEARCHING, sample(420, Float.NaN));
        assertEquals(CHECKING, sample(470, 100));
    }
}
