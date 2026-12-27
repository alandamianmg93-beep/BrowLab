package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class CaptureSessionTest {
    @Test public void startsWithThreeEmptyViews() {
        CaptureSession session = new CaptureSession();
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.FRONT));
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.LEFT));
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.RIGHT));
        assertFalse(session.isReadyForAnalysis());
    }

    @Test public void replacingOneViewPreservesTheOtherTwo() {
        CaptureSession session = acceptedSession();
        session.put(CaptureSession.View.LEFT, "content://left-new",
                CaptureSession.Source.GALLERY_PHOTO, 0.9f, "sharp");
        assertEquals("content://front", session.get(CaptureSession.View.FRONT).uri);
        assertEquals("content://right", session.get(CaptureSession.View.RIGHT).uri);
        assertEquals(CaptureSession.State.NEEDS_REVIEW, session.getState(CaptureSession.View.LEFT));
        assertFalse(session.isReadyForAnalysis());
    }

    @Test public void unassessedCaptureRemainsReviewableWithoutInventedScore() {
        CaptureSession session = new CaptureSession();
        session.putUnassessed(CaptureSession.View.FRONT, "content://front",
                CaptureSession.Source.PHONE_CAMERA, "visual indicators only");
        CaptureSession.ImageEntry entry = session.get(CaptureSession.View.FRONT);
        assertFalse(entry.qualityAssessed);
        assertEquals(-1f, entry.qualityScore, 0f);
        assertEquals(CaptureSession.State.NEEDS_REVIEW, entry.state);
        session.accept(CaptureSession.View.FRONT);
        assertEquals(CaptureSession.State.ACCEPTED, session.getState(CaptureSession.View.FRONT));
    }

    @Test public void rejectingUnassessedCapturePreservesItsUnassessedStatus() {
        CaptureSession session = new CaptureSession();
        session.putUnassessed(CaptureSession.View.LEFT, "content://left",
                CaptureSession.Source.GALLERY_PHOTO, "low contrast indicator");
        session.reject(CaptureSession.View.LEFT, "user rejected");
        assertFalse(session.get(CaptureSession.View.LEFT).qualityAssessed);
        assertEquals(CaptureSession.State.REJECTED, session.getState(CaptureSession.View.LEFT));
    }

    @Test public void lowQualityImageCannotBeAccepted() {
        CaptureSession session = new CaptureSession();
        session.put(CaptureSession.View.FRONT, "content://blurred",
                CaptureSession.Source.GALLERY_PHOTO, 0.4f, "blur");
        assertEquals(CaptureSession.State.REJECTED, session.getState(CaptureSession.View.FRONT));
        try {
            session.accept(CaptureSession.View.FRONT);
            fail("Expected low-quality image to be rejected");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("quality"));
        }
    }

    @Test public void analysisRequiresAllThreeExplicitlyAcceptedViews() {
        CaptureSession session = acceptedSession();
        assertEquals(3, session.acceptedCount());
        assertTrue(session.isReadyForAnalysis());
        session.reject(CaptureSession.View.RIGHT, "eyes closed");
        assertFalse(session.isReadyForAnalysis());
    }

    @Test public void snapshotRestoresUrisSourcesReviewStatesAndUnassessedScores() {
        CaptureSession original = new CaptureSession();
        original.putUnassessed(CaptureSession.View.FRONT, "content://front?x=1&y=two",
                CaptureSession.Source.GALLERY_PHOTO, "visual indicators · revisión");
        original.accept(CaptureSession.View.FRONT);
        original.putUnassessed(CaptureSession.View.LEFT, "file:///data/user/0/app/left.jpg",
                CaptureSession.Source.VIDEO_FRAME, "frame note");
        original.reject(CaptureSession.View.LEFT, "manual rejection");
        original.put(CaptureSession.View.RIGHT, "content://right",
                CaptureSession.Source.PHONE_CAMERA, 0.91f, "sharp");
        original.accept(CaptureSession.View.RIGHT);

        CaptureSession restored = new CaptureSession();
        restored.restoreSnapshot(original.toSnapshot());

        assertEquals("content://front?x=1&y=two",
                restored.get(CaptureSession.View.FRONT).uri);
        assertFalse(restored.get(CaptureSession.View.FRONT).qualityAssessed);
        assertEquals(-1f, restored.get(CaptureSession.View.FRONT).qualityScore, 0f);
        assertEquals(CaptureSession.State.ACCEPTED, restored.getState(CaptureSession.View.FRONT));
        assertEquals("visual indicators · revisión",
                restored.get(CaptureSession.View.FRONT).qualityNote);
        assertEquals(CaptureSession.Source.VIDEO_FRAME,
                restored.get(CaptureSession.View.LEFT).source);
        assertEquals(CaptureSession.State.REJECTED, restored.getState(CaptureSession.View.LEFT));
        assertEquals(CaptureSession.State.ACCEPTED, restored.getState(CaptureSession.View.RIGHT));
        assertTrue(restored.isReadyForAnalysis() == false);
    }

    @Test public void snapshotPreservesEmptyViews() {
        CaptureSession original = new CaptureSession();
        original.putUnassessed(CaptureSession.View.FRONT, "content://front",
                CaptureSession.Source.PHONE_CAMERA, "review");
        CaptureSession restored = new CaptureSession();
        restored.restoreSnapshot(original.toSnapshot());
        assertEquals(CaptureSession.State.NEEDS_REVIEW,
                restored.getState(CaptureSession.View.FRONT));
        assertEquals(CaptureSession.State.EMPTY, restored.getState(CaptureSession.View.LEFT));
        assertEquals(CaptureSession.State.EMPTY, restored.getState(CaptureSession.View.RIGHT));
    }

    @Test public void invalidSnapshotDoesNotPartiallyModifyCurrentSession() {
        CaptureSession session = acceptedSession();
        String before = session.toSnapshot();
        try {
            session.restoreSnapshot("BROWLAB_CAPTURE_SESSION_V1\nEMPTY\tFRONT\nBAD\tLEFT\n");
            fail("Malformed snapshot must fail.");
        } catch (IllegalArgumentException expected) {
            assertEquals(before, session.toSnapshot());
        }
    }

    @Test public void clearRemovesEverySelectedViewAndVideoCandidate() {
        CaptureSession session = acceptedSession();
        session.addVideoCandidate(new CaptureSession.VideoCandidate(
                "content://candidate", CaptureSession.View.FRONT, 100L, 0.9f, "sharp"));
        session.clear();
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.FRONT));
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.LEFT));
        assertEquals(CaptureSession.State.EMPTY, session.getState(CaptureSession.View.RIGHT));
        assertEquals(0, session.acceptedCount());
        assertTrue(session.getVideoCandidates(CaptureSession.View.FRONT).isEmpty());
        assertFalse(session.isReadyForAnalysis());
    }

    @Test public void videoChoosesBestCandidateButDoesNotAutoAcceptIt() {
        CaptureSession session = new CaptureSession();
        session.addVideoCandidate(new CaptureSession.VideoCandidate(
                "content://frame-low", CaptureSession.View.FRONT, 100L, 0.71f, "slight blur"));
        session.addVideoCandidate(new CaptureSession.VideoCandidate(
                "content://frame-best", CaptureSession.View.FRONT, 200L, 0.93f, "sharp and frontal"));
        assertTrue(session.selectBestVideoCandidate(CaptureSession.View.FRONT));
        assertEquals("content://frame-best", session.get(CaptureSession.View.FRONT).uri);
        assertEquals(CaptureSession.State.NEEDS_REVIEW,
                session.getState(CaptureSession.View.FRONT));
        assertFalse(session.isReadyForAnalysis());
    }

    private CaptureSession acceptedSession() {
        CaptureSession session = new CaptureSession();
        for (CaptureSession.View view : CaptureSession.View.values()) {
            session.put(view, "content://" + view.name().toLowerCase(),
                    CaptureSession.Source.PHONE_CAMERA, 0.9f, "quality passed");
            session.accept(view);
        }
        return session;
    }
}
