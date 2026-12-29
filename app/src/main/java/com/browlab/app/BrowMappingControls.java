package com.browlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Shared original UI for selecting the four construction layers. */
final class BrowMappingControls {
    private BrowMappingControls(){}
    static void choose(Context context,BrowOverlayView view,Runnable updated) {
        String[] names={"Ejes y límites externos","Nivelación y proporciones","Cruces y seis puntos","Espina geométrica interna"};
        int current=view.mappingGroups();
        boolean[] chosen=new boolean[4];
        for(int i=0;i<4;i++)chosen[i]=(current&(1<<i))!=0;
        new AlertDialog.Builder(context).setTitle("Capas de visagismo")
                .setMultiChoiceItems(names,chosen,(d,i,checked)->chosen[i]=checked)
                .setNegativeButton("Cancelar",null)
                .setNeutralButton("Solo perímetro",(d,w)->{
                    view.setMappingGroups(0);view.showAlignmentCheck(false);view.setEditing(false);
                    view.setShowContours(true);view.setShowPoints(false);updated.run();
                })
                .setPositiveButton("Aplicar",(d,w)->{
                    int mask=0;for(int i=0;i<4;i++)if(chosen[i])mask|=1<<i;
                    view.setMappingGroups(mask);updated.run();
                }).show();
    }
    static void tail(Context context,BrowOverlayView view,Runnable updated){
        String[] labels={"Ala nasal","Centro del labio superior (alternativa)","Ambas referencias"};
        new AlertDialog.Builder(context).setTitle("Referencia diagonal de cola")
                .setSingleChoiceItems(labels,view.tailMode(),(d,which)->{
                    view.setTailMode(which);updated.run();d.dismiss();
                }).setNegativeButton("Cerrar",null).show();
    }
    static void measures(Context context,BrowOverlayView view) {
        BrowConstruction.Result result=view.construction();
        if(result==null){
            Toast.makeText(context,view.lockActive()?"Libera el diseño para medir el contorno anatómico de frente.":"Coloca el rostro de frente y muestra ambas cejas para medir.",Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*context.getResources().getDisplayMetrics().density);root.setPadding(pad,pad,pad,0);
        TextView note=new TextView(context);
        note.setText("Opcional: introduce la distancia real ya medida entre ambos cantos internos, en mm. Sin ella se muestran relaciones normalizadas. No uses instrumentos cerca de los ojos.");
        root.addView(note);
        EditText mm=new EditText(context);mm.setSingleLine(true);mm.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        mm.setHint("Distancia de referencia en mm (opcional)");
        if(Float.isFinite(view.calibrationMm()))mm.setText(Float.toString(view.calibrationMm()));
        root.addView(mm);
        new AlertDialog.Builder(context).setTitle("Escala y mediciones").setView(root)
            .setNeutralButton("Sin escala",(d,w)->{view.setCalibrationMm(Float.NaN);report(context,result,Float.NaN);})
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Ver mediciones",(d,w)->{
                String value=mm.getText().toString().trim().replace(',','.');
                float scale=Float.NaN;
                if(!value.isEmpty())try{
                    scale=Float.parseFloat(value);
                    if(!Float.isFinite(scale)||scale<10||scale>80)throw new NumberFormatException();
                }catch(NumberFormatException error){
                    Toast.makeText(context,"Referencia no válida; usa una medida real entre 10 y 80 mm.",Toast.LENGTH_LONG).show();return;
                }
                view.setCalibrationMm(scale);report(context,result,scale);
            }).show();
    }
    private static void report(Context context,BrowConstruction.Result result,float scale){
        new AlertDialog.Builder(context).setTitle("Mediciones proyectadas")
                .setMessage(result.report(scale)+"\n\nReferencias orientativas aportadas: separación 20–25 mm; inicio 6, 7.5–8 o 9+ mm. No son objetivos universales ni límites de depilación.")
                .setPositiveButton("Cerrar",null).show();
    }
}
