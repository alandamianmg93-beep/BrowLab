package com.browlab.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import static com.browlab.app.VideoRanking.*;
import static com.browlab.app.VideoRanking.Pose.*;

public class VideoRankingTest {
    private Sample sample(long t, float offset) { return new Sample(t,1,offset,0,120,.02f); }

    @Test public void keepsOppositeImageDirectionsDistinctAndPrefersClearCandidate() {
        Sample sharp = sample(300,.33f);
        Sample blurred = new Sample(100,1,.32f,2,1,.5f);
        Sample other = sample(400,-.25f), front = sample(700,0);
        var best = shortlist(Arrays.asList(blurred,other,front,sharp));
        assertEquals(3,best.size());
        assertSame(front,best.get(FRONT));
        assertSame(other,best.get(IMAGE_LEFT));
        assertSame(sharp,best.get(IMAGE_RIGHT));
    }

    @Test public void ambiguousMultipleAndMissingFacesDoNotFillGaps() {
        assertTrue(shortlist(Arrays.asList(sample(1,.14f),sample(2,-.8f),sample(3,Float.NaN),
                new Sample(4,2,0,0,250,0),new Sample(5,0,.25f,0,250,0))).isEmpty());
    }

    @Test public void frontAloneDoesNotProduceThreeViews() {
        assertEquals(1,shortlist(Arrays.asList(sample(1,.05f),sample(2,.07f))).size());
    }

    @Test public void timesIncludeEdgesAndStayBounded() {
        for (int duration : new int[]{1,2,5,400,999,10000}) {
            long[] t = times(duration);
            assertTrue(t.length <= 24);
            assertEquals(0,t[0]);
            assertEquals(duration-1,t[t.length-1]);
            for (int i=1; i<t.length; i++) assertTrue(t[i-1] < t[i]);
        }
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsLongClips() { times(10001); }
    @Test(expected=IllegalArgumentException.class) public void rejectsMissingDuration() { times(0); }
}
