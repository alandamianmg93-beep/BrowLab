package com.browlab.app;

import android.app.AlertDialog;
import android.content.Context;

final class BrowStylePicker {
    private BrowStylePicker(){}
    static void show(Context context,int current,java.util.function.IntConsumer select){
        new AlertDialog.Builder(context).setTitle("Tipo de ceja")
            .setSingleChoiceItems(BrowStyle.DESCRIPTIONS,current,(dialog,index)->{
                dialog.dismiss();select.accept(index);
            }).setNegativeButton("Cancelar",null).show();
    }
}
