package com.browlab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumSet;

/**
 * Local, non-destructive intake model shared by camera, gallery and video sources.
 * A view is usable only after its image URI has been reviewed and accepted.
 */
public final class CaptureSession {
    public enum View { FRONT, LEFT, RIGHT }
    public enum Source { PHONE_CAMERA, GALLERY_PHOTO, VIDEO_FRAME }
    public enum State { EMPTY, NEEDS_REVIEW, ACCEPTED, REJECTED }

    public static final float MIN_QUALITY_SCORE = 0.65f;

    public static final class ImageEntry {
        public final String uri;
        public final Source source;
        public final float qualityScore;
        public final boolean qualityAssessed;
        public final State state;
        public final String qualityNote;

        private ImageEntry(String uri, Source source, float qualityScore,
                           boolean qualityAssessed, State state, String qualityNote) {
            this.uri = uri;
            this.source = source;
            this.qualityScore = qualityScore;
            this.qualityAssessed = qualityAssessed;
            this.state = state;
            this.qualityNote = qualityNote == null ? "" : qualityNote;
        }
    }

    public static final class VideoCandidate {
        public final String uri;
        public final View view;
        public final long timestampMs;
        public final float qualityScore;
        public final String qualityNote;

        public VideoCandidate(String uri, View view, long timestampMs,
                              float qualityScore, String qualityNote) {
            if (uri == null || uri.trim().isEmpty()) throw new IllegalArgumentException("uri");
            if (view == null) throw new IllegalArgumentException("view");
            if (timestampMs < 0) throw new IllegalArgumentException("timestampMs");
            if (Float.isNaN(qualityScore) || qualityScore < 0f || qualityScore > 1f) {
                throw new IllegalArgumentException("qualityScore");
            }
            this.uri = uri;
            this.view = view;
            this.timestampMs = timestampMs;
            this.qualityScore = qualityScore;
            this.qualityNote = qualityNote == null ? "" : qualityNote;
        }
    }

    private final Map<View, ImageEntry> entries = new EnumMap<>(View.class);
    private final Map<View, List<VideoCandidate>> videoCandidates = new EnumMap<>(View.class);

    public CaptureSession() {
        for (View view : View.values()) {
            videoCandidates.put(view, new ArrayList<>());
        }
    }

    /** Adds or replaces exactly one view; the other two entries remain untouched. */
    public synchronized void put(View view, String uri, Source source,
                                 float qualityScore, String qualityNote) {
        if (view == null || source == null) throw new IllegalArgumentException("view/source");
        if (uri == null || uri.trim().isEmpty()) throw new IllegalArgumentException("uri");
        if (Float.isNaN(qualityScore) || qualityScore < 0f || qualityScore > 1f) {
            throw new IllegalArgumentException("qualityScore");
        }
        State state = qualityScore >= MIN_QUALITY_SCORE ? State.NEEDS_REVIEW : State.REJECTED;
        entries.put(view, new ImageEntry(uri, source, qualityScore, true, state, qualityNote));
    }

    /**
     * Adds a capture whose quality has not yet been measured. It must remain
     * reviewable, not be assigned a fabricated score or auto-rejected.
     */
    public synchronized void putUnassessed(View view, String uri, Source source, String note) {
        if (view == null || source == null) throw new IllegalArgumentException("view/source");
        if (uri == null || uri.trim().isEmpty()) throw new IllegalArgumentException("uri");
        entries.put(view, new ImageEntry(uri, source, -1f, false, State.NEEDS_REVIEW, note));
    }

    public synchronized void accept(View view) {
        ImageEntry entry = entries.get(view);
        if (entry == null) throw new IllegalStateException("No image for " + view);
        if (entry.state == State.REJECTED) {
            throw new IllegalStateException("Image quality is below the acceptance threshold");
        }
        entries.put(view, new ImageEntry(entry.uri, entry.source, entry.qualityScore,
                entry.qualityAssessed, State.ACCEPTED, entry.qualityNote));
    }

    public synchronized void reject(View view, String reason) {
        ImageEntry entry = entries.get(view);
        if (entry == null) throw new IllegalStateException("No image for " + view);
        entries.put(view, new ImageEntry(entry.uri, entry.source, entry.qualityScore,
                entry.qualityAssessed, State.REJECTED, reason));
    }

    public synchronized ImageEntry get(View view) {
        return entries.get(view);
    }

    public synchronized State getState(View view) {
        ImageEntry entry = entries.get(view);
        return entry == null ? State.EMPTY : entry.state;
    }

    public synchronized boolean isReadyForAnalysis() {
        for (View view : View.values()) {
            ImageEntry entry = entries.get(view);
            if (entry == null || entry.state != State.ACCEPTED) return false;
        }
        return true;
    }

    /** Clears every selected view and any temporary, unselected video candidates. */
    public synchronized void clear() {
        entries.clear();
        for (List<VideoCandidate> candidates : videoCandidates.values()) candidates.clear();
    }

    public synchronized int acceptedCount() {
        int count = 0;
        for (ImageEntry entry : entries.values()) if (entry.state == State.ACCEPTED) count++;
        return count;
    }

    private static final String SNAPSHOT_HEADER = "BROWLAB_CAPTURE_SESSION_V1";

    /**
     * Encodes the three selected views and their explicit review states.
     * URI strings and notes are Base64 URL encoded so delimiters cannot corrupt
     * the snapshot. Temporary, unselected video candidates are intentionally omitted.
     */
    public synchronized String toSnapshot() {
        StringBuilder output = new StringBuilder(SNAPSHOT_HEADER).append('\\n');
        for (View view : View.values()) {
            ImageEntry entry = entries.get(view);
            if (entry == null) {
                output.append("EMPTY\\t").append(view.name()).append('\\n');
                continue;
            }
            output.append("ENTRY\\t")
                    .append(view.name()).append('\\t')
                    .append(entry.source.name()).append('\\t')
                    .append(entry.state.name()).append('\\t')
                    .append(Float.toString(entry.qualityScore)).append('\\t')
                    .append(entry.qualityAssessed).append('\\t')
                    .append(encodeSnapshotField(entry.uri)).append('\\t')
                    .append(encodeSnapshotField(entry.qualityNote)).append('\\n');
        }
        return output.toString();
    }

    /**
     * Restores a complete snapshot atomically. An invalid snapshot leaves the
     * current session untouched; every view must be represented exactly once.
     */
    public synchronized void restoreSnapshot(String snapshot) {
        if (snapshot == null) throw new IllegalArgumentException("Snapshot is null.");
        String[] lines = snapshot.split("\\n", -1);
        if (lines.length < 4 || !SNAPSHOT_HEADER.equals(lines[0])) {
            throw new IllegalArgumentException("Unsupported capture session snapshot.");
        }

        Map<View, ImageEntry> restored = new EnumMap<>(View.class);
        EnumSet<View> seen = EnumSet.noneOf(View.class);
        for (int lineIndex = 1; lineIndex < lines.length; lineIndex++) {
            String line = lines[lineIndex];
            if (line.isEmpty() && lineIndex == lines.length - 1) continue;
            String[] fields = line.split("\\t", -1);
            if (fields.length < 2) {
                throw new IllegalArgumentException("Malformed capture session entry.");
            }
            View view;
            try {
                view = View.valueOf(fields[1]);
            } catch (Exception error) {
                throw new IllegalArgumentException("Unknown capture view.", error);
            }
            if (!seen.add(view)) throw new IllegalArgumentException("Duplicate capture view.");

            if ("EMPTY".equals(fields[0])) {
                if (fields.length != 2) throw new IllegalArgumentException("Malformed empty view entry.");
                continue;
            }
            if (!"ENTRY".equals(fields[0]) || fields.length != 8) {
                throw new IllegalArgumentException("Malformed capture view entry.");
            }

            try {
                Source source = Source.valueOf(fields[2]);
                State state = State.valueOf(fields[3]);
                float score = Float.parseFloat(fields[4]);
                if (!"true".equals(fields[5]) && !"false".equals(fields[5])) {
                    throw new IllegalArgumentException("Invalid quality-assessed flag.");
                }
                boolean assessed = "true".equals(fields[5]);
                String uri = decodeSnapshotField(fields[6]);
                String note = decodeSnapshotField(fields[7]);
                if (state == State.EMPTY || !Float.isFinite(score) || uri.trim().isEmpty()
                        || (assessed && (score < 0f || score > 1f))
                        || (!assessed && score != -1f)) {
                    throw new IllegalArgumentException("Invalid capture state or quality metadata.");
                }
                restored.put(view, new ImageEntry(uri, source, score, assessed, state, note));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("Invalid saved view " + view + ": "
                        + error.getMessage(), error);
            }
        }

        if (seen.size() != View.values().length) {
            throw new IllegalArgumentException("Snapshot must contain all three capture views.");
        }
        entries.clear();
        entries.putAll(restored);
        for (List<VideoCandidate> candidates : videoCandidates.values()) candidates.clear();
    }

    private static String encodeSnapshotField(String value) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
    }

    private static String decodeSnapshotField(String value) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(value);
            return new String(decoded, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Invalid encoded session field.", error);
        }
    }

    public synchronized void addVideoCandidate(VideoCandidate candidate) {
        if (candidate == null) throw new IllegalArgumentException("candidate");
        List<VideoCandidate> candidates = videoCandidates.get(candidate.view);
        candidates.add(candidate);
        candidates.sort((a, b) -> Float.compare(b.qualityScore, a.qualityScore));
    }

    /** Returns a copy sorted best-first; extraction/decoding is performed by the media layer. */
    public synchronized List<VideoCandidate> getVideoCandidates(View view) {
        return Collections.unmodifiableList(new ArrayList<>(videoCandidates.get(view)));
    }

    /** Chooses the highest-quality candidate for a view, but still requires user acceptance. */
    public synchronized boolean selectBestVideoCandidate(View view) {
        List<VideoCandidate> candidates = videoCandidates.get(view);
        if (candidates.isEmpty() || candidates.get(0).qualityScore < MIN_QUALITY_SCORE) return false;
        VideoCandidate best = candidates.get(0);
        put(view, best.uri, Source.VIDEO_FRAME, best.qualityScore, best.qualityNote);
        return true;
    }
}
