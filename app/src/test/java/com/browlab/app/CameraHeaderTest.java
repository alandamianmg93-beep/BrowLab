package com.browlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class CameraHeaderTest {
    @Test public void shortcutFitsCompactAndWideScreensAndOpensThreeChoices(){
        Activity context=Robolectric.buildActivity(Activity.class).setup().get();
        Button light=new Button(context),controls=new Button(context),style=new Button(context);
        light.setText("Luz · off");controls.setText("Controles  ▾");
        int[] selected={-1};
        style.setOnClickListener(v->BrowStylePicker.show(context,0,i->selected[0]=i));
        CameraHeader header=new CameraHeader(context,light,controls,style,6);
        context.setContentView(header);
        for(int w:new int[]{300,352,426}){
            header.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(48,View.MeasureSpec.EXACTLY));
            header.layout(0,0,w,48);
            assertEquals(View.VISIBLE,style.getVisibility());
            assertTrue(style.getWidth()>=105);
            assertTrue(style.getLeft()>controls.getRight());
            assertTrue(style.getRight()<=w);
            assertTrue(style.getText().toString().contains("Tipo de ceja"));
        }
        assertTrue(style.performClick());
        AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);assertTrue(dialog.isShowing());
        assertEquals(3,dialog.getListView().getAdapter().getCount());
        dialog.getListView().performItemClick(null,2,2);
        assertEquals(2,selected[0]);
        assertFalse(dialog.isShowing());
    }
}
