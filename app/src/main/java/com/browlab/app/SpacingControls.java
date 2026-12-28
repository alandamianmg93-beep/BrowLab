package com.browlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

/** The same percentages and head geometry drive live and photo previews. */
final class SpacingControls {
    interface Apply { boolean accept(int[] values); }
    private final Context ctx;
    private final BrowOverlayView overlay;
    private final int[] values;
    private final int left;
    private final SeekBar[] bars=new SeekBar[2];
    private final TextView[] labels=new TextView[2];
    private final CheckBox link;
    private final LinearLayout root;
    private final TextView info;
    private final AlertDialog dialog;
    private boolean sync;

    static void open(Context ctx,BrowOverlayView view,BrowPhotoOverlayView picture,int[] initial,Apply apply){
        int[] current=view.currentSpacing();
        if(current==null){
            Toast.makeText(ctx,"Mira de frente con ambas cejas visibles y el diseño activo.",Toast.LENGTH_LONG).show();
            return;
        }
        new SpacingControls(ctx,picture==null?view:picture,picture,view.sideOnLeft(),initial,current,apply);
    }
    private int dp(int value){return Math.round(value*ctx.getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size){
        TextView t=new TextView(ctx);t.setTextSize(size);t.setTextColor(0xffe8f7fc);t.setText(s);
        root.addView(t);return t;
    }
    private SpacingControls(Context c,BrowOverlayView o,BrowPhotoOverlayView photo,int first,
                            int[] initial,int[] current,Apply apply){
        ctx=c;overlay=o;left=first;
        values=initial==null?new int[]{100,100}:initial.clone();
        for(int i=0;i<2;i++)values[i]=Math.max(NasalSpacing.MIN,Math.min(NasalSpacing.MAX,values[i]));
        root=new LinearLayout(c);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff112332);root.setPadding(dp(15),dp(10),dp(15),dp(5));
        if(photo!=null){
            root.addView(photo,new LinearLayout.LayoutParams(-1,Math.min(dp(235),c.getResources().getDisplayMetrics().heightPixels/3)));
        }
        text("Ajustar entrecejo",18).setTypeface(null,android.graphics.Typeface.BOLD);
        text("Blanco · aletas     Turquesa · inicio elegido\n100 % alinea con las aletas. Baja el valor para acercar.",13);
        text("Antes · izquierda "+current[left]+" %  /  derecha "+current[1-left]+" %",12).setTextColor(0xffafc9db);
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(row);
        link=new CheckBox(c);link.setText("Mover juntos");link.setTextColor(0xffe8f7fc);
        link.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff66dedb));
        link.setChecked(values[0]==values[1]);
        row.addView(link,new LinearLayout.LayoutParams(0,dp(46),1));
        Button reset=new Button(c);reset.setText("Aletas · 100 %");reset.setAllCaps(false);
        row.addView(reset,new LinearLayout.LayoutParams(-2,dp(46)));
        for(int k=0;k<2;k++){
            int i=k==0?left:1-left;
            labels[i]=text("",14);labels[i].setTextColor(0xff75f1e5);
            bars[i]=new SeekBar(c);bars[i].setMax(NasalSpacing.MAX-NasalSpacing.MIN);
            bars[i].setProgressTintList(android.content.res.ColorStateList.valueOf(0xff66dedb));
            bars[i].setThumbTintList(android.content.res.ColorStateList.valueOf(0xff66dedb));
            bars[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
                public void onProgressChanged(SeekBar b,int value,boolean user){
                    if(sync||!user)return;
                    values[i]=NasalSpacing.MIN+value;
                    if(link.isChecked())values[1-i]=values[i];
                    render();
                }
            });
            root.addView(bars[i],new LinearLayout.LayoutParams(-1,dp(42)));
        }
        info=text("Simulación. Acercar los inicios puede requerir relleno.",12);
        link.setOnCheckedChangeListener((v,yes)->{
            if(yes)values[0]=values[1]=Math.round((values[0]+values[1])/2f);
            render();
        });
        reset.setOnClickListener(v->{values[0]=values[1]=100;render();});
        ScrollView scroll=new ScrollView(c);scroll.addView(root);
        dialog=new AlertDialog.Builder(c).setView(scroll)
                .setNegativeButton("Cancelar",null).setPositiveButton("Aplicar",null).create();
        dialog.setOnDismissListener(d->overlay.previewSpacing(null));
        Window w=dialog.getWindow();
        if(w!=null&&photo==null){
            w.setGravity(Gravity.BOTTOM);w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(overlay.getSpacing(values)==null||!apply.accept(values.clone())){
                info.setText("No se pudo aplicar. Vuelve de frente o acerca el valor al anterior.");
                info.setTextColor(0xffffcd55);return;
            }
            dialog.dismiss();
        });
        render();
    }
    private void render(){
        sync=true;
        for(int i=0;i<2;i++){
            boolean hide=link.isChecked()&&i!=left;
            String s=(link.isChecked()?"Ambos inicios":i==left?"Izquierda en pantalla":"Derecha en pantalla")+" · "+values[i]+" %";
            labels[i].setText(s);bars[i].setContentDescription(s);
            labels[i].setVisibility(hide?View.GONE:View.VISIBLE);bars[i].setVisibility(hide?View.GONE:View.VISIBLE);
            bars[i].setProgress(values[i]-NasalSpacing.MIN);
        }
        sync=false;
        overlay.previewSpacing(values);
    }
}
