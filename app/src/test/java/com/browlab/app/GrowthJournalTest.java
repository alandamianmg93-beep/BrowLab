package com.browlab.app;
import android.graphics.Bitmap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class GrowthJournalTest {
    @Test public void explicitCropStorageOnly(){
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).setup().get();
        Bitmap image=Bitmap.createBitmap(600,650,Bitmap.Config.ARGB_8888);
        float[][] face=AdaptiveStartTest.sample();
        assertNull(GrowthJournal.crop(image,i->null));
        Bitmap patch=GrowthJournal.crop(image,i->face[i]);
        assertNotNull(patch);assertTrue(patch.getHeight()<image.getHeight()/2);
        GrowthJournal journal=new GrowthJournal(a,patch);
        assertEquals(0,journal.entries().length);
        assertTrue(journal.save());assertEquals(1,journal.entries().length);
        assertTrue(journal.entries()[0].length()>0);
        assertTrue(journal.entries()[0].delete());
        assertEquals(0,journal.entries().length);
    }
}
