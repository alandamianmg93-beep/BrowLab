package com.browlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.*;
import android.widget.*;
import java.io.*;
import java.util.Arrays;

/** Explicit local snapshots. No face matching, cloud backup or automatic capture. */
final class GrowthJournal {
    private final Activity activity;
    private final File folder;
    private final Bitmap current;
    GrowthJournal(Activity a,Bitmap crop){
        activity=a;current=crop;
        folder=new File(a.getNoBackupFilesDir(),"brow-journal");
    }
    static Bitmap crop(Bitmap image,VisagismMapping.Landmarks lm){
        float l=image.getWidth(),r=0,t=image.getHeight(),b=0;
        for(int[] chain:BrowReference.CHAINS)for(int index:chain){
            float[] p=lm.get(index);
            if(!VisagismMapping.valid(p))return null;
            l=Math.min(l,p[0]);r=Math.max(r,p[0]);t=Math.min(t,p[1]);b=Math.max(b,p[1]);
        }
        float margin=(r-l)*.055f;
        Rect area=new Rect((int)(l-margin),(int)(t-margin),(int)(r+margin),(int)(b+margin));
        if(!area.intersect(0,0,image.getWidth(),image.getHeight())||area.width()<60||area.height()<8||
                area.height()>area.width()*.65f)return null;
        int w=Math.min(960,area.width()),h=Math.round(w*(float)area.height()/area.width());
        Bitmap crop=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        new Canvas(crop).drawBitmap(image,area,new Rect(0,0,w,h),new Paint(Paint.FILTER_BITMAP_FLAG));
        return crop;
    }
    File[] entries(){
        File[] files=folder.listFiles((d,name)->name.matches("[0-9]+[.]jpg"));
        if(files==null)return new File[0];
        Arrays.sort(files,java.util.Collections.reverseOrder());return files;
    }
    boolean save(){
        if(current==null||entries().length>=20||(!folder.isDirectory()&&!folder.mkdirs()))return false;
        File temp=new File(folder,"pending.tmp");
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){
                if(!current.compress(Bitmap.CompressFormat.JPEG,95,out))return false;
            }
            File dest=new File(folder,System.currentTimeMillis()+".jpg");
            return temp.length()>0&&!dest.exists()&&temp.renameTo(dest);
        }catch(IOException e){return false;}finally{temp.delete();}
    }
    private void message(String s){Toast.makeText(activity,s,Toast.LENGTH_LONG).show();}
    private String date(File f){return android.text.format.DateFormat.format("dd/MM/yyyy HH:mm",f.lastModified()).toString();}
    private void photo(LinearLayout box,String text,Bitmap image){
        TextView label=new TextView(activity);label.setText(text);label.setPadding(24,20,24,12);
        box.addView(label);
        ImageView v=new ImageView(activity);v.setAdjustViewBounds(true);v.setImageBitmap(image);
        box.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    void show(){
        if(current==null){message("Se necesita una foto frontal con ambas cejas visibles.");return;}
        File[] files=entries();
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);
        photo(box,"Foto actual · sin guías",current);
        TextView info=new TextView(activity);
        info.setText("Guarda solo este recorte en el teléfono. Compara cada semana con luz y ángulo similares. La fecha indica cuándo lo guardaste. El historial es compartido en este dispositivo. No mide crecimiento.");
        info.setPadding(24,16,24,16);box.addView(info);
        for(File file:files){
            Button button=new Button(activity);button.setText("Comparar · "+date(file));box.addView(button);
            button.setOnClickListener(v->compare(file));
        }
        ScrollView scroll=new ScrollView(activity);scroll.addView(box);
        new AlertDialog.Builder(activity).setTitle("Evolución · "+files.length+"/20").setView(scroll)
            .setPositiveButton("Guardar recorte",(d,w)->message(save()?"Recorte guardado":files.length>=20?"Elimina un recorte para guardar otro.":"No se pudo guardar."))
            .setNegativeButton("Cerrar",null).show();
    }
    private void compare(File file){
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);
        photo(box,date(file),BitmapFactory.decodeFile(file.getPath()));photo(box,"Actual",current);
        ScrollView scroll=new ScrollView(activity);scroll.addView(box);
        new AlertDialog.Builder(activity).setTitle("Comparación visual").setView(scroll)
            .setNegativeButton("Cerrar",null).setNeutralButton("Eliminar anterior",(d,w)->
                new AlertDialog.Builder(activity).setMessage("¿Eliminar el recorte del "+date(file)+"?")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Eliminar",(q,z)->{
                        if(file.delete())show();else message("No se pudo eliminar.");
                    }).show()).show();
    }
}
