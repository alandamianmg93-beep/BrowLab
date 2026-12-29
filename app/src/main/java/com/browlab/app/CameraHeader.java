package com.browlab.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;

/** Always visible above the camera, outside the scrolling controls. */
final class CameraHeader extends LinearLayout {
    final Button style;
    CameraHeader(Context context,Button light,Button controls,Button style,int gap) {
        super(context);
        this.style=style;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        style.setText("Tipo de ceja ▾");
        style.setContentDescription("Tipo de ceja. Natural, masculino o femenino");
        style.setTextColor(Color.rgb(4,29,37));
        style.setTypeface(null,Typeface.BOLD);
        for(Button b:new Button[]{light,controls,style}){
            b.setMinWidth(0);b.setMinimumWidth(0);
            b.setMaxLines(1);
            b.setPadding(gap,0,gap,0);
            b.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,TypedValue.COMPLEX_UNIT_SP);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,LayoutParams.MATCH_PARENT,
                b==light?.80f:b==style?1.22f:1f);
            if(b!=light)params.setMarginStart(gap);
            addView(b,params);
        }
    }
}
