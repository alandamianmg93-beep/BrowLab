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
