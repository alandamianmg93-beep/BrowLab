package com.browlab.app;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;
import java.util.List;

/** Correct the decoded pixels before any pose, image evidence or measurements.
 * A successful result uses a fresh detection in exactly the displayed bitmap.
 * Caller owns source; it also owns returned bitmap if different from source.
 */
final class UprightFacePhoto {
    final Bitmap bitmap;
    final FaceLandmarkerResult result;
    final int clockwiseRotation;
    private UprightFacePhoto(Bitmap bitmap,FaceLandmarkerResult result,int rotation){
        this.bitmap=bitmap;this.result=result;this.clockwiseRotation=rotation;
    }

    static UprightFacePhoto detect(Bitmap source,FaceLandmarker model,String label)
            throws InterruptedException {
        FaceLandmarkerResult first=detectPixels(source,model);
        int count=first.faceLandmarks().size();
        if(count>1)throw multiple(label);
        int suggested=count==1?orientation(first,source):PhotoOrientation.UNKNOWN;
        if(suggested==0)return new UprightFacePhoto(source,first,0);
        // For a recognized quarter-turn, test that rotation first; otherwise
        // try alternatives for a detector which missed an incorrectly stored image.
        int[] turns=suggested>0?new int[]{suggested}:new int[]{90,270,180};
        for(int turn:turns){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            Matrix matrix=new Matrix();
            matrix.setRotate(turn);
            Bitmap rotated=Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),matrix,true);
            boolean retained=false;
            try {
                FaceLandmarkerResult next=detectPixels(rotated,model);
                int n=next.faceLandmarks().size();
                if(n>1)throw multiple(label);
                if(n==1&&orientation(next,rotated)==0){
                    retained=true;
                    return new UprightFacePhoto(rotated,next,turn);
                }
            } finally {
                if(!retained&&rotated!=source)rotated.recycle();
            }
        }
        throw new IllegalStateException(count==0
                ?"No se detectó un rostro en "+label+", incluso tras probar las rotaciones. Reemplaza solo esa vista."
                :"No se pudo confirmar que el rostro está orientado hacia arriba en "+label+". Revisa solo esa fotografía.");
    }

    private static IllegalStateException multiple(String label){
        return new IllegalStateException("Hay varios rostros en "+label+". Selecciona una imagen individual.");
    }

    private static int orientation(FaceLandmarkerResult r,Bitmap bitmap){
        List<NormalizedLandmark> face=r.faceLandmarks().get(0);
        if(face.size()<=152)return PhotoOrientation.UNKNOWN;
        NormalizedLandmark top=face.get(10),chin=face.get(152);
        return PhotoOrientation.clockwise(top.x(),top.y(),chin.x(),chin.y(),bitmap.getWidth(),bitmap.getHeight());
    }

    private static FaceLandmarkerResult detectPixels(Bitmap pixels,FaceLandmarker model){
        // MPImage owns this copy, not the displayed bitmap.
        MPImage image=new BitmapImageBuilder(pixels.copy(Bitmap.Config.ARGB_8888,false)).build();
        try{return model.detect(image);}finally{image.close();}
    }
}
