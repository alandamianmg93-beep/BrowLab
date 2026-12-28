package com.browlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import android.text.InputType;

/** Optional two-point scale in source pixels. */
final class PhotoScale extends View {
    private final Bitmap image;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF rect=new RectF();
    private final PointF[] marks=new PointF[2];
    private int n;
    private PhotoScale(Context c,Bitmap b){super(c);image=b;}
    @Override protected void onDraw(Canvas canvas){
        float scale=Math.min(getWidth()/(float)image.getWidth(),getHeight()/(float)image.getHeight());
        float x=(getWidth()-image.getWidth()*scale)/2,y=(getHeight()-image.getHeight()*scale)/2;
        rect.set(x,y,getWidth()-x,getHeight()-y);canvas.drawBitmap(image,null,rect,paint);
        paint.setColor(0xffffcc55);paint.setStrokeWidth(4);
        if(n==2)canvas.drawLine(marks[0].x,marks[0].y,marks[1].x,marks[1].y,paint);
        for(int i=0;i<n;i++)canvas.drawCircle(marks[i].x,marks[i].y,9,paint);
    }
    @Override public boolean onTouchEvent(MotionEvent ev){
        if(ev.getActionMasked()==MotionEvent.ACTION_UP&&rect.contains(ev.getX(),ev.getY())){
            if(n==2)n=0;marks[n++]=new PointF(ev.getX(),ev.getY());invalidate();
        }
        return true;
    }
    static void show(Context c,Bitmap b,BrowPhotoOverlayView photo,VisagismMapping.Landmarks lm){
        VisagismMapping.Side a=VisagismMapping.side(lm,0),d=VisagismMapping.side(lm,1);
        VisagismMapping.Plane p=VisagismMapping.plane(lm,a,d);
        if(p==null){Toast.makeText(c,"Se necesita una vista frontal.",Toast.LENGTH_SHORT).show();return;}
        float gap=Math.abs(p.horizontal(a.point(0,0))-p.horizontal(d.point(0,0)));
        LinearLayout root=new LinearLayout(c);root.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*c.getResources().getDisplayMetrics().density);root.setPadding(pad,0,pad,0);
        TextView text=new TextView(c);
        text.setText("Toca dos marcas de una regla visible en la foto, a la altura y profundidad de las cejas. Un tercer toque reinicia. La perspectiva limita la precisión.");
        root.addView(text);
        PhotoScale scale=new PhotoScale(c,b);root.addView(scale,new LinearLayout.LayoutParams(-1,(int)(c.getResources().getDisplayMetrics().heightPixels*.36)));
        EditText mm=new EditText(c);mm.setHint("Distancia real entre marcas (mm)");
        mm.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);root.addView(mm);
        AlertDialog dialog=new AlertDialog.Builder(c).setTitle("Escala con regla en foto").setView(root)
                .setNegativeButton("Cancelar",null).setPositiveButton("Calibrar",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            try{
                if(scale.n!=2)throw new IllegalArgumentException();
                float dist=android.graphics.PointF.length(scale.marks[1].x-scale.marks[0].x,scale.marks[1].y-scale.marks[0].y);
                float length=Float.parseFloat(mm.getText().toString().replace(',','.'));
                float reference=gap*length*scale.rect.width()/b.getWidth()/dist;
                if(dist<scale.rect.width()*.08f||!Float.isFinite(reference)||reference<10||reference>80)throw new IllegalArgumentException();
                photo.setCalibrationMm(reference);dialog.dismiss();BrowMappingControls.measures(c,photo);
            }catch(IllegalArgumentException err){mm.setError("Revisa los dos puntos, su separación y los milímetros.");}
        });
    }
}
