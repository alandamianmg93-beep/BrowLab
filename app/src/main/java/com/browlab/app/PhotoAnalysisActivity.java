package com.browlab.app;

import android.graphics.Bitmap;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;

import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the same official MediaPipe Face Landmarker model on the three accepted
 * still images. Photos remain local; only normalized landmarks and pose transforms
 * are eligible for the local profile store.
 */
public final class PhotoAnalysisActivity extends ComponentActivity {
    public static final String EXTRA_FRONT_URI = "browlab.front.uri";
    public static final String EXTRA_LEFT_URI = "browlab.left.uri";
    public static final String EXTRA_RIGHT_URI = "browlab.right.uri";

    private final ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();
    private TextView status;
    private LinearLayout resultList;
    private ProgressBar progress;
    private volatile boolean destroyed;
    private float[] proposedOffsets;
    private VisagismDesign.Plan proposedPlan;
    private int proposalTailMode=BrowConstruction.NASAL;
    private int startMode=StartMapping.AUTO;
    private int[] manualSpacing;
    private int browStyle;
    private PhotoFinish[] patches;
    private boolean bridgeAvailable;
    private TextView finishLegend;
    private float proposalDynamic=Float.NaN;
    private boolean recalculating;
    private String proposalBlockReason;
    private boolean frontEligible;
    private Button liveAction,compareAction;
    private BrowPhotoOverlayView frontalPreview;
    private final List<Bitmap> ownedPreviewBitmaps = Collections.synchronizedList(new ArrayList<>());

    private static final class ViewResult {
        final String key;
        final int landmarkCount;
        final JSONArray points;
        final JSONArray pose;
        final float faceWidth;
        final float faceHeight;
        final float eyeDistance;
        final Bitmap previewBitmap;
        final int correctedRotation;
        final FacialAnatomyAnalyzer.Result anatomy;
        final ImageQualityAssessor.Metrics imageQuality;
        final float noseOffset;
        final EyebrowRegionAssessor.Region browARegion;
        final EyebrowRegionAssessor.Region browBRegion;
        final ImageQualityAssessor.Metrics browAQuality;
        final ImageQualityAssessor.Metrics browBQuality;

        ViewResult(String key, int landmarkCount, JSONArray points, JSONArray pose,
                   float faceWidth, float faceHeight, float eyeDistance, Bitmap previewBitmap, int correctedRotation,
                   FacialAnatomyAnalyzer.Result anatomy,
                   ImageQualityAssessor.Metrics imageQuality, float noseOffset,
                   EyebrowRegionAssessor.Region browARegion,
                   EyebrowRegionAssessor.Region browBRegion,
                   ImageQualityAssessor.Metrics browAQuality,
                   ImageQualityAssessor.Metrics browBQuality) {
            this.key = key;
            this.landmarkCount = landmarkCount;
            this.points = points;
            this.pose = pose;
            this.faceWidth = faceWidth;
            this.faceHeight = faceHeight;
            this.eyeDistance = eyeDistance;
            this.previewBitmap = previewBitmap;
            this.correctedRotation=correctedRotation;
            this.anatomy = anatomy;
            this.imageQuality = imageQuality;
            this.noseOffset = noseOffset;
            this.browARegion = browARegion;
            this.browBRegion = browBRegion;
            this.browAQuality = browAQuality;
            this.browBQuality = browBQuality;
        }
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        String front = getIntent().getStringExtra(EXTRA_FRONT_URI);
        String left = getIntent().getStringExtra(EXTRA_LEFT_URI);
        String right = getIntent().getStringExtra(EXTRA_RIGHT_URI);
        if (front == null || left == null || right == null) {
            showFailure("Faltan fotografías. Vuelve a la pantalla anterior y revisa las tres vistas.");
            return;
        }
        status.setText("Preparando el modelo facial…");
        analysisExecutor.execute(() -> analyzeAll(front, left, right));
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(28));
        root.setBackgroundColor(0xFF050910);
        scroll.addView(root);
        EdgeInsets.apply(scroll);
        setContentView(scroll);

        TextView title = makeText("BROWLAB", 25, 0xFFFFFFFF, true);
        root.addView(title);
        TextView subtitle = makeText("ANÁLISIS FACIAL MULTIVISTA", 12, 0xFF55DDE8, true);
        subtitle.setPadding(0, dp(4), 0, dp(16));
        root.addView(subtitle);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        root.addView(progress, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5)));
        status = makeText("Esperando fotografías…", 14, 0xFFD7E2EA, false);
        status.setPadding(0, dp(16), 0, dp(16));
        root.addView(status);
        resultList = new LinearLayout(this);
        resultList.setOrientation(LinearLayout.VERTICAL);
        root.addView(resultList);
    }

    private void analyzeAll(String frontUri, String leftUri, String rightUri) {
        FaceLandmarker landmarker = null;
        try {
            BaseOptions base = BaseOptions.builder().setModelAssetPath("face_landmarker.task").build();
            FaceLandmarker.FaceLandmarkerOptions options =
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                            .setBaseOptions(base)
                            .setRunningMode(RunningMode.IMAGE)
                            .setNumFaces(2)
                            .setMinFaceDetectionConfidence(0.55f)
                            .setMinFacePresenceConfidence(0.55f)
                            .setMinTrackingConfidence(0.55f)
                            .setOutputFaceBlendshapes(false)
                            .setOutputFacialTransformationMatrixes(true)
                            .build();
            landmarker = FaceLandmarker.createFromOptions(this, options);

            List<ViewResult> results = new ArrayList<>();
            String[] keys = {"front", "turnA", "turnB"};
            String[] labels = {"Vista frontal", "Perfil izquierdo", "Perfil derecho"};
            String[] uris = {frontUri, leftUri, rightUri};

            for (int i = 0; i < uris.length; i++) {
                if (destroyed || Thread.currentThread().isInterrupted()) return;
                publishProgress("Analizando " + labels[i] + " (" + (i + 1) + "/3)…");
                Bitmap source = decodeAndScale(Uri.parse(uris[i]));
                if (source == null) throw new IllegalStateException(
                        "No se pudo abrir la fotografía de " + labels[i] + ".");
                UprightFacePhoto upright;
                try {
                    upright=UprightFacePhoto.detect(source,landmarker,labels[i]);
                } catch(Exception error) {
                    source.recycle();
                    throw error;
                }
                Bitmap bitmap=upright.bitmap;
                if(bitmap!=source)source.recycle();
                synchronized (ownedPreviewBitmaps) {
                    if (destroyed) { bitmap.recycle(); return; }
                    ownedPreviewBitmaps.add(bitmap);
                }
                ImageQualityAssessor.Metrics imageQuality = assessImageQuality(bitmap);
                try {
                    FaceLandmarkerResult result=upright.result;
                    List<List<NormalizedLandmark>> faces = result.faceLandmarks();
                    if (faces == null || faces.isEmpty()) {
                        throw new IllegalStateException("No se detectó un rostro en " + labels[i]
                                + ". Reemplaza solo esa fotografía por una más clara y con el rostro visible.");
                    }
                    if (faces.size() != 1) throw new IllegalStateException(
                            "Hay varios rostros en " + labels[i] + ". Selecciona una imagen individual.");
                    List<NormalizedLandmark> face = faces.get(0);
                    if (face.size() < 455) {
                        throw new IllegalStateException("La detección de " + labels[i]
                                + " está incompleta. Repite únicamente esa vista.");
                    }
                    JSONArray points = new JSONArray();
                    float[][] coordinateArray = new float[face.size()][3];
                    float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
                    float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                    for (int landmarkIndex = 0; landmarkIndex < face.size(); landmarkIndex++) {
                        NormalizedLandmark point = face.get(landmarkIndex);
                        coordinateArray[landmarkIndex][0] = point.x();
                        coordinateArray[landmarkIndex][1] = point.y();
                        coordinateArray[landmarkIndex][2] = point.z();
                        points.put(new JSONArray().put(point.x()).put(point.y()).put(point.z()));
                        minX = Math.min(minX, point.x());
                        maxX = Math.max(maxX, point.x());
                        minY = Math.min(minY, point.y());
                        maxY = Math.max(maxY, point.y());
                    }
                    List<float[]> matrices = result.facialTransformationMatrixes()
                            .orElse(Collections.emptyList());
                    if (matrices.isEmpty() || !FacialPoseMatrix.isValid(matrices.get(0))) {
                        throw new IllegalStateException("El modelo detectó el rostro en " + labels[i]
                                + ", pero no produjo una matriz de orientación válida. Revisa esa foto e inténtalo de nuevo.");
                    }
                    JSONArray pose = new JSONArray();
                    for (float value : matrices.get(0)) pose.put(value);

                    float eyeDistance = distance(face.get(133), face.get(362));
                    FacialAnatomyAnalyzer.Result anatomy = "front".equals(keys[i])
                            ? FacialAnatomyAnalyzer.analyze(coordinateArray, bitmap.getWidth(), bitmap.getHeight()) : null;
                    float noseOffset = ViewOrientationAssessor.noseOffset(coordinateArray);
                    EyebrowRegionAssessor.Region browARegion = null;
                    EyebrowRegionAssessor.Region browBRegion = null;
                    ImageQualityAssessor.Metrics browAQuality = null;
                    ImageQualityAssessor.Metrics browBQuality = null;
                    if ("front".equals(keys[i])) {
                        browARegion = EyebrowRegionAssessor.compute(coordinateArray,
                                EyebrowRegionAssessor.BROW_A, bitmap.getWidth(), bitmap.getHeight());
                        browBRegion = EyebrowRegionAssessor.compute(coordinateArray,
                                EyebrowRegionAssessor.BROW_B, bitmap.getWidth(), bitmap.getHeight());
                        browAQuality = assessRegionQuality(bitmap, browARegion);
                        browBQuality = assessRegionQuality(bitmap, browBRegion);
                    }
                    results.add(new ViewResult(keys[i], face.size(), points, pose,
                            Math.max(0f, maxX - minX), Math.max(0f, maxY - minY), eyeDistance,
                            bitmap, upright.clockwiseRotation, anatomy, imageQuality, noseOffset,
                            browARegion, browBRegion, browAQuality, browBQuality));
                } finally {
                    // Retain the analysed pixels for the result overlay; release them in onDestroy.
                }
            }

            JSONObject profile = buildProfile(results);
            if (destroyed || Thread.currentThread().isInterrupted()) return;
            boolean frontOk=ViewOrientationAssessor.classifyFront(results.get(0).noseOffset)
                    == ViewOrientationAssessor.Classification.FRONT_CANDIDATE;
            boolean profilesOk=ViewOrientationAssessor.profilesPointInOppositeImageDirections(
                    results.get(1).noseOffset,results.get(2).noseOffset);
            boolean consistent=PhotoDesignPolicy.canSaveProfile(frontOk,profilesOk);
            String reason=!frontOk?"La vista frontal no supera la comprobación de posición de nariz y mejillas. Repite solo la frontal, mirando recto."
                    :"La geometría ocular o el contorno no son evaluables de forma fiable. Revisa solo la frontal, con luz uniforme y ambas cejas visibles.";
            // Inconsistent candidate views can still be inspected independently.
            // They must not silently replace the previously saved facial profile.
            boolean saved = consistent && FacialProfileStore.save(this, profile);
            // The contour engine uses frontal pixels and landmarks only. The
            // checks on lateral views govern profile storage, not frontal design.
            VisagismDesign.Plan candidate=PhotoDesignPolicy.canDesign(frontOk)
                    ?estimateBrowProposal(results.get(0),BrowConstruction.NASAL,Float.NaN):null;
            runOnUiThread(() -> {
                proposalBlockReason=reason;frontEligible=frontOk;
                proposedPlan=candidate;proposedOffsets=candidate==null?null:candidate.offsets.clone();
                showResults(results,saved,consistent);
            });
        } catch (Exception error) {
            showFailure(error.getMessage() == null ? "Ocurrió un error al analizar las fotografías." : error.getMessage());
        } finally {
            if (landmarker != null) landmarker.close();
        }
    }

    private VisagismMapping.Landmarks photoLandmarks(ViewResult front) {
        return index->{
            JSONArray point=front.points.optJSONArray(index);
            if(point==null)return null;
            return new float[]{(float)point.optDouble(0)*front.previewBitmap.getWidth(),
                    (float)point.optDouble(1)*front.previewBitmap.getHeight()};
        };
    }

    private VisagismDesign.Input photoInput(VisagismMapping.Landmarks lm,int side) {
        VisagismMapping.Side map=VisagismMapping.side(lm,side);
        if(map==null)return null;
        float[] x=new float[10],y=new float[10];
        for(int j=0;j<10;j++){
            float[] p=lm.get(BrowReference.CHAINS[side][j]);
            if(!VisagismMapping.valid(p))return null;
            x[j]=p[0];y[j]=p[1];
        }
        return new VisagismDesign.Input(map,x,y,new float[10]);
    }

    private String individualRationale(ViewResult front,float[] offsets) {
        VisagismMapping.Landmarks lm=photoLandmarks(front);
        VisagismDesign.Input a=photoInput(lm,0),b=photoInput(lm,1);
        if(a==null||b==null)return "\nNo se pudieron medir las referencias de ambos ojos.";
        VisagismMapping.Plane plane=VisagismMapping.plane(lm,a.map,b.map);
        if(plane==null)return "\nLa perspectiva no permite una comparación bilateral fiable.";
        StringBuilder desc=new StringBuilder();
        if(Float.isFinite(plane.aspect)){
            desc.append(String.format(java.util.Locale.US,
                "\nProporción facial visible: alto/ancho %.2f. ",plane.aspect));
            desc.append(plane.aspect>1.35f
                ?"Se favorece suavemente un arco menos elevado sin cambiar la identidad natural."
                :"Se conserva la dirección del arco de cada ceja sin imponer una forma facial fija.");
        }
        VisagismDesign.Input[] input={a,b};
        NaturalBrowContour[] curves=new NaturalBrowContour[2];
        for(int s=0;s<2;s++){
            float[] local=offsets==null?new float[10]:java.util.Arrays.copyOfRange(offsets,s*10,s*10+10);
            NaturalBrowContour c=proposedPlan==null?input[s].curve(local,offsets,s):proposedPlan.curve(s);
            curves[s]=c;
            desc.append("\nCeja ").append(s==0?"A":"B").append(": ")
                    .append(BrowDesignRationale.explain(c));
            if(c==null)continue;
            VisagismMapping.Side ref=input[s].map;
            float head=proposedPlan!=null?Math.abs(c.headLimit-proposedPlan.context.mapping.goal[s]):VisagismMapping.intervalDistance(c.headLimit,ref.headMin(plane,c.center[0]),ref.headMax(plane,c.center[0]));
            float tail=ref.tailAt(c.center[4]),tailDelta=c.u[4]-tail;
            desc.append(String.format(java.util.Locale.US,
                " Inicio: separación %.0f%% del ancho del ojo respecto a la zona de referencia.",
                100*head));
            if(VisagismMapping.lift(c,ref,plane)>=.035f) {
                float peak=VisagismMapping.apex(c,ref.eye,plane)[0];
                desc.append(String.format(java.util.Locale.US,
                    " Arco: %.0f%% del eje ocular (%s).",peak*100,
                    ref.irisUsable?"comparado con limbo y canto externo":"limbo no fiable; referencia lateral aproximada"));
            }else desc.append(" Arco discreto: no forzar un pico.");
            if(tail>.75f&&tail<2.1f)
                desc.append(String.format(java.util.Locale.US,
                    " Cola: %.0f%% del ancho ocular de diferencia respecto a la línea nariz–canto externo.",
                    100*Math.abs(tailDelta)));

        }
        if(curves[0]!=null&&curves[1]!=null){
            float w0=VisagismMapping.width(curves[0]),w1=VisagismMapping.width(curves[1]);
            float levels=Math.abs(plane.vertical(a.map.point(curves[0].u[0],curves[0].center[0]))
                    -plane.vertical(b.map.point(curves[1].u[0],curves[1].center[0])));
            desc.append(String.format(java.util.Locale.US,
                "\nComparación bilateral: diferencia de grosor central %.0f%% del ancho ocular local; "
                +"diferencia de altura de los inicios %.0f%% de la distancia interocular.",
                Math.abs(w0-w1)*100,levels/plane.span*100));
            desc.append(" Se busca equilibrio conservando la asimetría natural, sin reflejar una ceja sobre la otra.");
        }
        return desc.toString();
    }

    private RecoveryDesign recovery,acceptedRecovery;
    private Runnable recoveryRefresh;
    private final androidx.activity.result.ActivityResultLauncher<String> selectPhoto=
        registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(),uri->{
            if(uri==null||destroyed||recalculating||recoveryRefresh==null)return;
            android.app.AlertDialog waiting=new android.app.AlertDialog.Builder(this)
                .setMessage("Comprobando la foto en el teléfono…").setCancelable(false).show();
            analysisExecutor.execute(()->{
                NaturalBrowContour[] found=null;
                try{found=readReference(uri);}catch(Exception ignored){}
                final NaturalBrowContour[] source=found;
                runOnUiThread(()->{
                    if(destroyed)return;
                    waiting.dismiss();
                    if(source==null){
                        new android.app.AlertDialog.Builder(this).setTitle("Referencia insuficiente")
                            .setMessage("Conservamos tu diseño anterior. Elige una foto frontal de una sola persona, con ambas cejas completas, sin filtros y con luz uniforme. Una foto muy recortada puede fallar.")
                            .setPositiveButton("Elegir otra",(d,w)->selectReference())
                            .setNegativeButton("Cerrar",null).show();
                    }else intensity(source);
                });
            });
        });
    private void selectReference(){selectPhoto.launch("image/*");}
    private static float brightness(Bitmap image,float px,float py){
        int x=Math.round(px),y=Math.round(py);
        if(x<0||y<0||x>=image.getWidth()||y>=image.getHeight())return Float.NaN;
        int color=image.getPixel(x,y);
        return .2126f*((color>>16)&255)+.7152f*((color>>8)&255)+.0722f*(color&255);
    }
    private NaturalBrowContour[] readReference(Uri uri)throws Exception{
        Bitmap source=decodeAndScale(uri);
        if(source==null)return null;
        Bitmap rotated=null;
        FaceLandmarker model=null;
        try{
            model=FaceLandmarker.createFromOptions(this,FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                .setRunningMode(RunningMode.IMAGE).setNumFaces(2).setMinFaceDetectionConfidence(.55f)
                .setMinFacePresenceConfidence(.55f).build());
            UprightFacePhoto upright=UprightFacePhoto.detect(source,model,"referencia");
            final Bitmap image=upright.bitmap;rotated=image;
            List<List<NormalizedLandmark>> faces=upright.result.faceLandmarks();
            if(faces.size()!=1||faces.get(0).size()<455)return null;
            List<NormalizedLandmark> face=faces.get(0);
            float[][] coords=new float[face.size()][3];
            for(int i=0;i<coords.length;i++){
                NormalizedLandmark p=face.get(i);
                coords[i]=new float[]{p.x(),p.y(),p.z()};
            }
            if(ViewOrientationAssessor.classifyFront(ViewOrientationAssessor.noseOffset(coords))
                !=ViewOrientationAssessor.Classification.FRONT_CANDIDATE)return null;
            VisagismMapping.Landmarks lm=i->i<0||i>=coords.length?null:
                new float[]{coords[i][0]*image.getWidth(),coords[i][1]*image.getHeight()};
            NaturalBrowContour[] contours=new NaturalBrowContour[2];
            for(int s=0;s<2;s++){
                VisagismDesign.Input r=photoInput(lm,s);
                if(r==null||r.curve(r.observed)==null)return null;
                PhotoBrowEvidence.Luminance lum=(x,y)->brightness(image,x,y);
                BrowTexture t=BrowTexture.read(r.map.eye,r.curve(r.observed),lum);
                if(t==null||t.count<18)return null;
                float[] offsets=t.bands(r.x,r.y);
                if(offsets==null)offsets=PhotoBrowEvidence.estimate(r.map.eye,r.x,r.y,lum);
                contours[s]=r.curve(offsets);
                if(contours[s]==null)return null;
            }
            return contours;
        }finally{
            if(model!=null)model.close();
            if(rotated!=null&&rotated!=source)rotated.recycle();
            source.recycle();
        }
    }
    private void applyRecovery(RecoveryDesign next){
        if(recalculating||recoveryRefresh==null||proposedPlan==null)return;
        recovery=next;browStyle=BrowStyle.NATURAL;
        recoveryRefresh.run();
    }
    private void intensity(NaturalBrowContour[] source){
        int current=recovery==null?50:recovery.intensity;
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22),dp(12),dp(22),dp(6));
        TextView label=new TextView(this);label.setText("Intensidad · "+current+" %");box.addView(label);
        android.widget.SeekBar bar=new android.widget.SeekBar(this);bar.setMax(100);bar.setProgress(current);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(android.widget.SeekBar b,int p,boolean user){label.setText("Intensidad · "+p+" %");}
            public void onStartTrackingTouch(android.widget.SeekBar b){}
            public void onStopTrackingTouch(android.widget.SeekBar b){}
        });
        box.addView(bar);
        TextView note=new TextView(this);
        note.setText("0 % conserva el cuerpo observado. 100 % aplica todo el ajuste permitido. Se mantienen los inicios y las colas del diseño. "+
            (source==null?"Se suavizan estrechamientos locales.":"Se combinan grosor y curva de ambas cejas de tu foto con el visagismo actual. La referencia solo se usa en este análisis.")+
            " Este modo sustituye al estilo activo.");
        box.addView(note);
        new android.app.AlertDialog.Builder(this).setTitle(source==null?"Recuperación natural":"Mi referencia")
            .setView(box).setNegativeButton("Cancelar",null)
            .setPositiveButton("Ver propuesta",(d,w)->applyRecovery(new RecoveryDesign(bar.getProgress(),source))).show();
    }
    private void recoveryMenu(){
        if(recalculating)return;
        if(proposedPlan==null||!proposedPlan.contrastSupported){
            toast("Falta contraste en las cejas actuales. Repite la frontal con luz uniforme y sin filtros.");return;
        }
        String[] choices=recovery==null?new String[]{"Conservar forma natural","Elegir mi foto de referencia"}:
            new String[]{"Conservar forma natural","Elegir mi foto de referencia","Ajustar intensidad","Volver al diseño base"};
        new android.app.AlertDialog.Builder(this).setTitle("Recuperación · foto frontal")
            .setItems(choices,(d,w)->{
                if(w==0)intensity(null);
                if(w==1)selectReference();
                if(w==2)intensity(recovery.reference);
                if(w==3)applyRecovery(null);
            }).setNegativeButton("Cerrar",null).show();
    }

    private VisagismDesign.Plan estimateBrowProposal(ViewResult front,int mode,float dynamic){
        patches=null;
        VisagismMapping.Landmarks lm=photoLandmarks(front);
        VisagismDesign.Input[] raw={photoInput(lm,0),photoInput(lm,1)};
        if(raw[0]==null||raw[1]==null)return null;
        VisagismMapping.Plane plane=VisagismMapping.plane(lm,raw[0].map,raw[1].map);
        if(plane==null)return null;
        bridgeAvailable=true;
        Bitmap image=front.previewBitmap;
        PhotoBrowEvidence.Luminance lum=(px,py)->brightness(image,px,py);
        BrowTexture[] texture=new BrowTexture[2];
        VisagismDesign.Input[] measured=new VisagismDesign.Input[2];
        for(int i=0;i<2;i++){
            VisagismDesign.Input r=raw[i];
            bridgeAvailable&=StartMapping.bridge(lm,i,plane,r.map)!=null;
            texture[i]=BrowTexture.read(r.map.eye,r.curve(r.observed),lum);
            if(texture[i]==null)continue;
            float[] band=PhotoBrowEvidence.estimate(r.map.eye,r.x,r.y,lum);
            if(band==null)band=texture[i].bands(r.x,r.y);
            if(band!=null&&r.curve(band)!=null)measured[i]=new VisagismDesign.Input(r.map,r.x,r.y,band);
        }
        VisagismDesign.Plan plan=VisagismDesign.adaptive(measured[0],measured[1],lm,mode,dynamic,startMode,texture);
        if(plan==null)plan=VisagismDesign.adaptive(raw[0],raw[1],lm,mode,dynamic,startMode,null);
        if(plan!=null&&manualSpacing!=null){
            NasalSpacing adjusted=NasalSpacing.fit(lm,plan.offsets,manualSpacing[0],manualSpacing[1]);
            plan=adjusted==null?null:adjusted.override(plan,lm);
        }
        if(recovery!=null)plan=recovery.apply(plan,raw,lm);
        else if(plan!=null)plan=plan.styled(browStyle,lm);
        if(plan!=null&&plan.contrastSupported){
            PhotoFinish a=PhotoFinish.render(image,plan,0,texture[0]),b=PhotoFinish.render(image,plan,1,texture[1]);
            if(a!=null&&b!=null)patches=new PhotoFinish[]{a,b};
        }
        return plan;
    }
    private boolean canUseLive(){
        return PhotoDesignPolicy.canTransfer(proposedPlan!=null,proposedPlan!=null&&proposedPlan.contrastSupported);
    }
    private String liveLabel(){
        return canUseLive()?"REVISAR PROPUESTA Y ABRIR VISOR":"ABRIR VISOR SIN PROPUESTA";
    }
    private String photoGuideLabel(){
        return proposedPlan==null?"REFERENCIA ANATÓMICA · TOCA PARA AMPLIAR":
                proposedPlan.contrastSupported?"PROPUESTA FRONTAL · TOCA PARA AMPLIAR":
                "SIMULACIÓN GEOMÉTRICA · NO USAR PARA DEPILAR";
    }
    private String referenceLabel(){
        return proposedPlan!=null&&proposedPlan.contrastSupported?"bandas observadas":"referencia anatómica estimada";
    }
    private String proposalText(ViewResult front){
        if(recalculating)return "Recalculando las referencias y el contorno…";
        if(proposedPlan==null)return "Aún no hay una propuesta automática. "
                +(proposalBlockReason==null?"No se pudo evaluar el contorno.":proposalBlockReason)
                +" Se muestra solo la referencia anatómica."
                +individualRationale(front,null);
        boolean measured=proposedPlan.contrastSupported;
        return (measured?"Señal local en ambas cejas · contraste estimado, no precisión clínica.\n":"Señal insuficiente · revisa la luz y el enfoque.\n")
                +(recovery==null?"":recovery.label()+" · se conserva el grosor observado en tres puntos por ceja. El azul sugiere dónde esperar o probar relleno, sin predecir el crecimiento.\n")
                +(measured?"PROPUESTA FRONTAL · "+BrowStyle.NAMES[browStyle]+"\n":
                "SIMULACIÓN GEOMÉTRICA FRONTAL · solo vista previa\nNo se confirmó el contorno de vello con contraste local. Esta alternativa se calcula desde los puntos anatómicos; no puede trasladarse al visor como diseño de trabajo ni utilizarse para decidir qué pelo retirar.\n")
                +proposedPlan.after.measured()+" de 15 referencias evaluables. "
                +(manualSpacing==null?"El contorno se calcula con las referencias visibles. ":"Elegiste la separación de los inicios. Se volvieron a medir las referencias con tu ajuste. ")
                +"El diseño usa ambos ojos y referencias nasales. El puente se estima sobre la malla facial. "
                +"Consulta la auditoría para ver mejoras, discrepancias conservadas y límites."
                +individualRationale(front,proposedOffsets)
                +"\n"+proposedPlan.changes()
                +(measured?"\nEl contraste puede incluir sombras y pigmentación.":"")
                +"\nEl diseño se calcula sobre la vista frontal; no es una reconstrucción fusionada de los perfiles.";
    }
    private void recalculateProposal(ViewResult front,BrowPhotoOverlayView view,int mode,float dynamic,Runnable refresh){
        if(recalculating||destroyed)return;
        VisagismDesign.Plan prior=proposedPlan;
        PhotoFinish[] previousPatches=patches;
        int oldTail=proposalTailMode;
        float oldDynamic=proposalDynamic;
        recalculating=true;proposalTailMode=mode;proposalDynamic=dynamic;
        proposedPlan=null;proposedOffsets=null;
        view.setPatches(null);view.setStartMode(startMode);
        view.setReferenceOffsets(null);view.showProposal(null);
        refresh.run();
        analysisExecutor.execute(()->{
            VisagismDesign.Plan plan;
            try{plan=estimateBrowProposal(front,mode,dynamic);}catch(RuntimeException error){plan=null;}
            final VisagismDesign.Plan ready=plan;
            runOnUiThread(()->{
                if(destroyed)return;
                proposedPlan=ready;
                if(ready!=null)acceptedRecovery=recovery;
                else recovery=acceptedRecovery;
                if(ready==null&&prior!=null){
                    proposedPlan=prior;patches=previousPatches;
                    browStyle=prior.style;manualSpacing=prior.context.mapping.manual;
                    startMode=prior.context.mapping.mode;
                    proposalTailMode=oldTail;proposalDynamic=oldDynamic;
                    view.setTailMode(oldTail);view.setStartMode(startMode);
                    toast("No se pudo aplicar el cambio. Se conservó el diseño anterior.");
                }
                proposedOffsets=proposedPlan==null?null:proposedPlan.offsets.clone();
                recalculating=false;
                view.setReferenceOffsets(proposedPlan==null||!proposedPlan.contrastSupported?null:proposedPlan.observedOffsets);
                view.setPatches(patches);view.showProposal(proposedOffsets,browStyle);
                view.setViewMode(0);
                refresh.run();
            });
        });
    }

    private Bitmap decodeAndScale(Uri uri) throws Exception {
        return LocalImage.decode(this, uri, 1600);
    }

    private JSONObject buildProfile(List<ViewResult> results) throws Exception {
        JSONObject views = new JSONObject();
        JSONObject poses = new JSONObject();
        for (ViewResult result : results) {
            views.put(result.key, result.points);
            poses.put(result.key, result.pose);
        }
        ViewResult front = results.get(0);
        JSONObject measurements = new JSONObject();
        measurements.put("faceWidthNormalized", front.faceWidth);
        measurements.put("faceHeightNormalized", front.faceHeight);
        measurements.put("eyeDistanceNormalized", front.eyeDistance);
        measurements.put("frontLandmarkCount", front.landmarkCount);
        // Profile measurements are numeric-only; explanatory units stay in the UI/docs.
        if (front.anatomy != null && front.anatomy.isValid()) {
            for (java.util.Map.Entry<String, Float> entry : front.anatomy.getRatios().entrySet()) {
                measurements.put("anatomy_" + entry.getKey(), entry.getValue());
            }
            measurements.put("facialBilateralDeviationIndex",
                    front.anatomy.getFacialBilateralDeviationIndex());
            measurements.put("browAnchorDeviationIndex",
                    front.anatomy.getBrowAnchorDeviationIndex());
        }
        for (ViewResult result : results) {
            if (Float.isFinite(result.noseOffset)) {
                // Schema 2 measurements are non-negative numbers. Store magnitude
                // separately from a 0/1 direction flag; UI retains the signed value.
                measurements.put("noseOffsetMagnitude_" + result.key,
                        Math.abs(result.noseOffset));
                measurements.put("noseOffsetPositiveDirection_" + result.key,
                        result.noseOffset >= 0f ? 1 : 0);
            }
            String prefix = "quality_" + result.key + "_";
            measurements.put(prefix + "meanLuminance", result.imageQuality.meanLuminance);
            measurements.put(prefix + "luminanceStdDev", result.imageQuality.luminanceStdDev);
            measurements.put(prefix + "clippedPixelFraction", result.imageQuality.clippedPixelFraction);
            measurements.put(prefix + "laplacianVariance", result.imageQuality.laplacianVariance);
            measurements.put(prefix + "sourceWidthPx", result.imageQuality.sourceWidth);
            measurements.put(prefix + "sourceHeightPx", result.imageQuality.sourceHeight);
        }
        if (front.browARegion != null && front.browAQuality != null) {
            putRegionQuality(measurements, "browA", front.browARegion, front.browAQuality);
        }
        if (front.browBRegion != null && front.browBQuality != null) {
            putRegionQuality(measurements, "browB", front.browBRegion, front.browBQuality);
        }
        JSONObject profile = new JSONObject();
        profile.put("views", views);
        profile.put("measurements", measurements);
        profile.put("poseMatrices", poses);
        return profile;
    }

    /** Samples the full bitmap into a small grid; image indicators remain advisory. */
    private ImageQualityAssessor.Metrics assessImageQuality(Bitmap bitmap) {
        int sampleWidth = Math.max(3, Math.min(160, bitmap.getWidth()));
        int sampleHeight = Math.max(3, Math.min(160, bitmap.getHeight()));
        int[] pixels = new int[sampleWidth * sampleHeight];
        for (int y = 0; y < sampleHeight; y++) {
            int sourceY = Math.min(bitmap.getHeight() - 1,
                    Math.round(y * (bitmap.getHeight() - 1f) / Math.max(1, sampleHeight - 1)));
            for (int x = 0; x < sampleWidth; x++) {
                int sourceX = Math.min(bitmap.getWidth() - 1,
                        Math.round(x * (bitmap.getWidth() - 1f) / Math.max(1, sampleWidth - 1)));
                pixels[y * sampleWidth + x] = bitmap.getPixel(sourceX, sourceY);
            }
        }
        return ImageQualityAssessor.analyze(bitmap.getWidth(), bitmap.getHeight(),
                sampleWidth, sampleHeight, pixels);
    }

    private ImageQualityAssessor.Metrics assessRegionQuality(
            Bitmap bitmap, EyebrowRegionAssessor.Region region) {
        if (bitmap == null || region == null || !region.isUsable()) return null;
        int sampleWidth = Math.max(3, Math.min(96, region.width()));
        int sampleHeight = Math.max(3, Math.min(48, region.height()));
        int[] pixels = new int[sampleWidth * sampleHeight];
        for (int y = 0; y < sampleHeight; y++) {
            int sourceY = region.top + Math.min(region.height() - 1,
                    Math.round(y * (region.height() - 1f) / Math.max(1, sampleHeight - 1)));
            for (int x = 0; x < sampleWidth; x++) {
                int sourceX = region.left + Math.min(region.width() - 1,
                        Math.round(x * (region.width() - 1f) / Math.max(1, sampleWidth - 1)));
                pixels[y * sampleWidth + x] = bitmap.getPixel(sourceX, sourceY);
            }
        }
        return ImageQualityAssessor.analyzePatch(region.width(), region.height(),
                sampleWidth, sampleHeight, pixels);
    }

    private void putRegionQuality(JSONObject measurements, String prefix,
                                   EyebrowRegionAssessor.Region region,
                                   ImageQualityAssessor.Metrics metrics) throws Exception {
        measurements.put(prefix + "_regionWidthPx", region.width());
        measurements.put(prefix + "_regionHeightPx", region.height());
        measurements.put(prefix + "_meanLuminance", metrics.meanLuminance);
        measurements.put(prefix + "_luminanceStdDev", metrics.luminanceStdDev);
        measurements.put(prefix + "_clippedPixelFraction", metrics.clippedPixelFraction);
        measurements.put(prefix + "_laplacianVariance", metrics.laplacianVariance);
    }

    private String eyebrowRegionDescription(String label,
                                             EyebrowRegionAssessor.Region region,
                                             ImageQualityAssessor.Metrics metrics) {
        if (region == null || metrics == null) {
            return label + ": no evaluable con los anclajes actuales.";
        }
        return label + " · zona aproximada " + region.width() + "×" + region.height()
                + " px · brillo " + String.format(java.util.Locale.US, "%.1f", metrics.meanLuminance)
                + " · contraste " + String.format(java.util.Locale.US, "%.1f", metrics.luminanceStdDev)
                + " · detalle " + String.format(java.util.Locale.US, "%.1f", metrics.laplacianVariance)
                + " · " + metrics.summary();
    }

    private float distance(NormalizedLandmark a, NormalizedLandmark b) {
        float dx = a.x() - b.x(), dy = a.y() - b.y();
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private void publishProgress(String message) {
        runOnUiThread(() -> {
            if (!destroyed) status.setText(message);
        });
    }

    private void showResults(List<ViewResult> results, boolean saved, boolean consistent) {
        if (destroyed) return;
        progress.setVisibility(android.view.View.GONE);
        status.setText(saved
                ? "Análisis facial completado. El perfil derivado quedó guardado localmente."
                : !frontEligible ? proposalBlockReason+" El perfil anterior se conserva."
                : !consistent ? "Frontal evaluable. Las vistas laterales quedan como observaciones y no se guarda un nuevo perfil multivista. El diseño frontal se calcula por separado."
                : "Se detectaron las tres vistas, pero el perfil no superó la validación de almacenamiento. El diseño frontal se calcula por separado.");
        if(!consistent || proposedPlan==null){
            Button retry=new Button(this);
            retry.setText("Revisar fotografías");
            retry.setAllCaps(false);
            retry.setOnClickListener(v->finish());
            resultList.addView(retry,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        String[] labels = {"Frontal", "Izquierda", "Derecha"};
        for (int i = 0; i < results.size(); i++) {
            ViewResult result = results.get(i);
            TextView item = makeText(labels[i] + "\n" + result.landmarkCount
                    + " puntos faciales detectados"
                    + (result.correctedRotation==0?"":"\nOrientación de foto corregida: "+result.correctedRotation+"° en sentido horario.")
                    + "\nAncho facial normalizado: "
                    + String.format(java.util.Locale.US, "%.3f", result.faceWidth)
                    + "\nAltura facial normalizada: "
                    + String.format(java.util.Locale.US, "%.3f", result.faceHeight)
                    + "\nDistancia ocular normalizada: "
                    + String.format(java.util.Locale.US, "%.3f", result.eyeDistance)
                    + "\nCobertura facial aproximada: "
                    + String.format(java.util.Locale.US, "%.1f%% × %.1f%%",
                            result.faceWidth * 100f, result.faceHeight * 100f)
                    + "\nDesplazamiento nasal relativo (heurística 2D): "
                    + (Float.isFinite(result.noseOffset)
                            ? String.format(java.util.Locale.US, "%.3f", result.noseOffset)
                            : "no disponible")
                    + "\nIndicadores visuales orientativos: brillo "
                    + String.format(java.util.Locale.US, "%.1f/255", result.imageQuality.meanLuminance)
                    + " · contraste "
                    + String.format(java.util.Locale.US, "%.1f", result.imageQuality.luminanceStdDev)
                    + " · detalle "
                    + String.format(java.util.Locale.US, "%.1f", result.imageQuality.laplacianVariance)
                    + "\n" + result.imageQuality.summary()
                    + "\nRevisión de vista: " + orientationDescription(i, result.noseOffset),
                    13, 0xFFE1EDF4, false);
            item.setPadding(dp(14), dp(14), dp(14), dp(14));
            item.setBackgroundColor(0xFF111D29);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(10);
            resultList.addView(item, params);

            if ("front".equals(result.key) && result.anatomy != null && result.anatomy.isValid()) {
                TextView anatomySummary = makeText(
                        "DESVIACIÓN BILATERAL FACIAL (2D): "
                                + String.format(java.util.Locale.US, "%.4f",
                                result.anatomy.getFacialBilateralDeviationIndex())
                                + "\nDESVIACIÓN ENTRE DOS ANCLAJES DE CEJA: "
                                + String.format(java.util.Locale.US, "%.4f",
                                result.anatomy.getBrowAnchorDeviationIndex())
                                + "\nEl primer índice usa cinco pares faciales y excluye las cejas. "
                                + "El segundo compara solo dos landmarks; no representa la forma completa "
                                + "ni la asimetría del vello.",
                        12, 0xFFB7C9D5, false);
                anatomySummary.setPadding(dp(13), dp(11), dp(13), dp(11));
                anatomySummary.setBackgroundColor(0xFF111D29);
                LinearLayout.LayoutParams anatomyParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                anatomyParams.topMargin = dp(7);
                resultList.addView(anatomySummary, anatomyParams);
            }

            if ("front".equals(result.key)) {
                TextView browQuality = makeText(
                        "CALIDAD VISUAL DE LAS ZONAS DE REFERENCIA\n"
                                + eyebrowRegionDescription("Zona de ceja A",
                                        result.browARegion, result.browAQuality)
                                + "\n" + eyebrowRegionDescription("Zona de ceja B",
                                        result.browBRegion, result.browBQuality)
                                + "\nEstas regiones son recuadros aproximados derivados de landmarks; "
                                + "incluyen piel circundante y no detectan ni delimitan pelos individuales.",
                        12, 0xFFB7C9D5, false);
                browQuality.setPadding(dp(13), dp(11), dp(13), dp(11));
                browQuality.setBackgroundColor(0xFF111D29);
                LinearLayout.LayoutParams browQualityParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                browQualityParams.topMargin = dp(7);
                resultList.addView(browQuality, browQualityParams);
            }

            TextView guideTitle = makeText(i==0?photoGuideLabel():"TOCA LA FOTO PARA AMPLIAR CADA CEJA", 11,
                    0xFF55DDE8, true);
            LinearLayout.LayoutParams guideTitleParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            guideTitleParams.topMargin = dp(10);
            resultList.addView(guideTitle, guideTitleParams);

            FrameLayout imageFrame = new FrameLayout(this);
            imageFrame.setBackgroundColor(0xFF09121B);
            BrowPhotoOverlayView photoView=new BrowPhotoOverlayView(this,result.previewBitmap,result.points);
            imageFrame.addView(photoView,new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            if (i==0) frontalPreview=photoView;
            LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(260));
            imageParams.topMargin = dp(6);
            resultList.addView(imageFrame, imageParams);
            if (i==0) {
                TextView rationale=makeText(proposalText(result),13,0xFFD7E2EA,false);
                rationale.setPadding(0,dp(12),0,dp(8));
                photoView.setPatches(patches);
                photoView.setStartMode(startMode);
                Button recover=action("Recuperación · mi referencia");
                recover.setOnClickListener(v->recoveryMenu());
                Button journal=action("Evolución · guardar o comparar fotos");
                journal.setEnabled(frontEligible);
                journal.setOnClickListener(v->new GrowthJournal(this,GrowthJournal.crop(result.previewBitmap,photoLandmarks(result))).show());
                Button style=action("Tipo de ceja · "+BrowStyle.NAMES[browStyle]);
                style.setEnabled(frontEligible&&proposedPlan!=null);
                Button spacing=action("Ajustar entrecejo");
                spacing.setEnabled(frontEligible&&proposedPlan!=null);
                Button method=action("Inicio · "+StartMapping.NAMES[startMode]);
                Button finish=action("Original, acabado y zonas");
                Button history=action("Guardar o comparar diseños");
                finishLegend=makeText("",12,0xFFDFEAF4,false);
                finishLegend.setVisibility(android.view.View.GONE);
                resultList.addView(finishLegend);
                resultList.addView(rationale);
                method.setEnabled(frontEligible);
                finish.setText(patches==null?"Comparar con foto original":"Original, acabado y zonas");
                history.setEnabled(frontEligible);
                finish.setOnClickListener(v->effects(photoView));
                history.setOnClickListener(v->history(photoView));
                photoView.setReferenceOffsets(proposedPlan==null||!proposedPlan.contrastSupported?null:proposedPlan.observedOffsets);
                if(proposedPlan!=null&&!proposedPlan.contrastSupported)photoView.setPalette(0xFFFFD166,0xFFFFFFFF);
                if(proposedOffsets!=null)photoView.showProposal(proposedOffsets,browStyle);
                Button compare=new Button(this);
                compareAction=compare;
                compare.setText(proposedPlan==null?"Vista de referencia":"Vista: propuesta · tocar para comparar");
                compare.setAllCaps(false);compare.setEnabled(proposedPlan!=null);
                compare.setOnClickListener(v->{
                    clearEffect(photoView);
                    int next=(photoView.viewMode()+1)%3;
                    photoView.setViewMode(next);
                    compare.setText(next==0?"Vista: propuesta · tocar para comparar":
                        next==1?"Vista: "+referenceLabel()+" · tocar para comparar":
                        "Vista: ambas · blanco referencia, color propuesta");
                });
                resultList.addView(compare,new LinearLayout.LayoutParams(-1,dp(48)));
                Button audit=new Button(this);audit.setText("Auditoría de las 15 referencias");audit.setAllCaps(false);
                audit.setEnabled(proposedPlan!=null);
                audit.setOnClickListener(v->{
                    if(proposedPlan==null)return;
                    new android.app.AlertDialog.Builder(this).setTitle("Por qué se eligió este diseño")
                        .setMessage(proposedPlan.audit()).setPositiveButton("Cerrar",null).show();
                });
                resultList.addView(audit,new LinearLayout.LayoutParams(-1,dp(48)));
                Button anatomyLines=new Button(this);
                photoView.setMappingGroups(BrowConstruction.AXES|BrowConstruction.LEVELS);
                anatomyLines.setText("Visagismo · capas");
                anatomyLines.setAllCaps(false);
                anatomyLines.setOnClickListener(v->BrowMappingControls.choose(this,photoView,()->{
                    anatomyLines.setText(photoView.mappingGroups()==0?"Solo perímetro":
                            "Visagismo · "+Integer.bitCount(photoView.mappingGroups())+" capas");
                }));
                resultList.addView(anatomyLines,new LinearLayout.LayoutParams(-1,dp(48)));
                Button tailReference=new Button(this);
                tailReference.setText("Referencia de cola");tailReference.setAllCaps(false);
                Button dynamicButton=new Button(this);
                dynamicButton.setText("Incluir comparación de ojos");dynamicButton.setAllCaps(false);
                dynamicButton.setEnabled(frontEligible);
                Runnable refresh=()->{
                    recover.setEnabled(!recalculating);
                    recover.setText(recovery==null?"Recuperación · mi referencia":recovery.label());
                    style.setEnabled(proposedPlan!=null&&!recalculating);
                    style.setText(recovery==null?"Tipo de ceja · "+BrowStyle.NAMES[browStyle]:"Cambiar a un estilo clásico");
                    spacing.setEnabled(proposedPlan!=null&&!recalculating);
                    spacing.setText(manualSpacing==null?"Ajustar entrecejo":"Ajustar entrecejo · manual");
                    method.setText((manualSpacing==null?"Inicio · ":"Restaurar inicio · ")+StartMapping.NAMES[startMode]);
                    method.setEnabled(frontEligible&&!recalculating);finish.setEnabled(!recalculating);
                    finish.setText(patches==null?"Comparar con foto original":"Original, acabado y zonas");
                    history.setEnabled(frontEligible&&!recalculating);
                    clearEffect(photoView);
                    rationale.setText(proposalText(result));guideTitle.setText(photoGuideLabel());
                    photoView.setPalette(proposedPlan!=null&&!proposedPlan.contrastSupported?0xFFFFD166:0xFF55E8F2,0xFFFFD166);
                    compare.setText(proposedPlan==null?"Vista de referencia":"Vista: propuesta · tocar para comparar");
                    compare.setEnabled(proposedPlan!=null&&!recalculating);audit.setEnabled(proposedPlan!=null&&!recalculating);
                    tailReference.setEnabled(!recalculating);dynamicButton.setEnabled(frontEligible&&!recalculating);
                    if(liveAction!=null)liveAction.setText(liveLabel());
                    dynamicButton.setText(Float.isFinite(proposalDynamic)?"Quitar comparación de ojos":"Incluir comparación de ojos");
                };
                recoveryRefresh=()->recalculateProposal(result,photoView,photoView.tailMode(),proposalDynamic,refresh);
                style.setOnClickListener(v->BrowStylePicker.show(this,recovery==null?browStyle:-1,mode->{
                    if((mode==browStyle&&recovery==null)||recalculating||proposedPlan==null)return;
                    recovery=null;
                    browStyle=mode;
                    recalculateProposal(result,photoView,photoView.tailMode(),proposalDynamic,refresh);
                }));
                spacing.setOnClickListener(v->{
                    if(recalculating||proposedPlan==null)return;
                    showActive(photoView);
                    photoView.showProposal(proposedOffsets,browStyle);
                    BrowPhotoOverlayView picture=new BrowPhotoOverlayView(this,result.previewBitmap,result.points);
                    picture.showProposal(proposedOffsets,browStyle);
                    picture.spacingCrop();
                    SpacingControls.open(this,photoView,picture,manualSpacing,values->{
                        manualSpacing=values;
                        recalculateProposal(result,photoView,photoView.tailMode(),proposalDynamic,refresh);
                        return true;
                    });
                });
                method.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
                    .setTitle("Inicio de cejas · recalcular")
                    .setSingleChoiceItems(StartMapping.NAMES,startMode,(d,which)->{
                        if(which==StartMapping.BRIDGE&&!bridgeAvailable){
                            toast("No se distinguen ambos lados del puente en esta foto.");return;
                        }
                        d.dismiss();if(which==startMode&&manualSpacing==null)return;
                        manualSpacing=null;
                        startMode=which;
                        recalculateProposal(result,photoView,photoView.tailMode(),proposalDynamic,refresh);
                    }).setNegativeButton("Cancelar",null).show());
                tailReference.setOnClickListener(v->BrowMappingControls.tail(this,photoView,()->{
                    if(frontEligible&&photoView.tailMode()!=proposalTailMode)
                        recalculateProposal(result,photoView,photoView.tailMode(),proposalDynamic,refresh);
                }));
                resultList.addView(tailReference,new LinearLayout.LayoutParams(-1,dp(48)));
                dynamicButton.setOnClickListener(v->{
                    if(Float.isFinite(proposalDynamic)){
                        recalculateProposal(result,photoView,photoView.tailMode(),Float.NaN,refresh);return;
                    }
                    long now=android.os.SystemClock.uptimeMillis();
                    if(!BrowRelaxationCheck.hasVariation(now)){
                        new android.app.AlertDialog.Builder(this).setTitle("Comparación no disponible")
                            .setMessage("En el visor, realiza Controles → Comparar ojos abiertos/cerrados y reserva el resultado. Luego analiza fotos del mismo rostro antes de diez minutos.")
                            .setPositiveButton("Entendido",null).show();return;
                    }
                    new android.app.AlertDialog.Builder(this).setTitle("¿Es el mismo rostro?")
                        .setMessage("La variabilidad reservada solo se puede aplicar si corresponde a la persona de estas fotos. Modera la simetría y no distingue hueso de músculo.")
                        .setNegativeButton("Cancelar",null)
                        .setPositiveButton("Confirmar",(d,w)->{
                            float variation=BrowRelaxationCheck.consumeVariation(android.os.SystemClock.uptimeMillis());
                            if(Float.isFinite(variation))recalculateProposal(result,photoView,photoView.tailMode(),variation,refresh);
                            else android.widget.Toast.makeText(this,"La comparación expiró.",android.widget.Toast.LENGTH_SHORT).show();
                        }).show();
                });
                resultList.addView(dynamicButton,new LinearLayout.LayoutParams(-1,dp(48)));
                Button measurement=new Button(this);
                measurement.setText("Medidas y escala");measurement.setAllCaps(false);
                measurement.setOnClickListener(v->BrowMappingControls.measures(this,photoView));
                resultList.addView(measurement,new LinearLayout.LayoutParams(-1,dp(48)));
                Button ruler=action("Calibrar con regla visible en la foto");
                ruler.setOnClickListener(v->PhotoScale.show(this,result.previewBitmap,photoView,photoLandmarks(result)));
                TextView legend=makeText("Ejes: centro, nariz, ojos y cola. Niveles: inicios, arcos y proporciones 61.8% / 66.7%. "
                        +"Cruces: simetría, seis puntos, transiciones y nivel de cola. Espina: centro geométrico, no dirección real de vello.",12,0xFFB7C9D5,false);
                resultList.addView(legend);
            }
        }
        ViewResult leftProfile = results.get(1);
        ViewResult rightProfile = results.get(2);
        boolean oppositeProfiles = ViewOrientationAssessor.profilesPointInOppositeImageDirections(
                leftProfile.noseOffset, rightProfile.noseOffset);
        TextView orientationReview = makeText(
                oppositeProfiles
                        ? "COMPROBACIÓN MULTIVISTA: las dos imágenes laterales muestran desplazamientos nasales opuestos en la proyección 2D. Esto solo respalda una revisión manual; no certifica el ángulo ni la identidad del lado."
                        : PhotoDesignPolicy.oppositeSigns(leftProfile.noseOffset,rightProfile.noseOffset)
                        ? "COMPROBACIÓN MULTIVISTA: se observan desplazamientos nasales de signo opuesto, pero fuera del rango fiable de esta comprobación 2D. Las fotos de perfil completo son útiles para inspección visual. Para validar el perfil almacenado, usa también vistas de tres cuartos (giro moderado); la propuesta frontal no depende de ellas."
                        : "COMPROBACIÓN MULTIVISTA: no se pudo confirmar que los dos perfiles tengan desplazamientos nasales opuestos. Revisa las etiquetas y fotografías antes de usar estas vistas para conclusiones anatómicas. Esto no invalida por sí solo un diseño frontal.",
                12, oppositeProfiles ? 0xFFB7C9D5 : 0xFFFFD18A, false);
        orientationReview.setPadding(dp(13), dp(12), dp(13), dp(12));
        orientationReview.setBackgroundColor(0xFF111D29);
        LinearLayout.LayoutParams orientationParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        orientationParams.topMargin = dp(12);
        resultList.addView(orientationReview, orientationParams);

        if (ViewOrientationAssessor.classifyFront(results.get(0).noseOffset)
                == ViewOrientationAssessor.Classification.FRONT_CANDIDATE) {
            addMeshInspection(results.get(0));
        }
        TextView scope = makeText(
                "Este resultado contiene referencias faciales y orientación estimada. "
                + "El motor evalúa las construcciones y contraste experimental; no es segmentación de vello validada, escala métrica ni una evaluación universal de belleza.",
                12, 0xFF91A8B8, false);
        scope.setPadding(0, dp(18), 0, 0);
        resultList.addView(scope);

        Button revise = new Button(this);
        revise.setText("REVISAR O REEMPLAZAR UNA VISTA");
        revise.setAllCaps(false);
        resultList.addView(revise,new LinearLayout.LayoutParams(-1,dp(48)));
        revise.setOnClickListener(v -> finish());

        Button liveButton = new Button(this);
        liveAction=liveButton;
        liveButton.setText(liveLabel());
        liveButton.setTextSize(14);
        liveButton.setTextColor(0xFF06131A);
        liveButton.setAllCaps(false);
        liveButton.setTypeface(null, android.graphics.Typeface.BOLD);
        liveButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF55DDE8));
        LinearLayout.LayoutParams liveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        liveParams.topMargin = dp(20);
        resultList.addView(liveButton, liveParams);
        liveButton.setOnClickListener(v -> {
            if(recalculating){android.widget.Toast.makeText(this,"Espera a que termine el cálculo.",android.widget.Toast.LENGTH_SHORT).show();return;}
            if(canUseLive()&&frontalPreview!=null&&(frontalPreview.alternate()||frontalPreview.viewMode()!=0)){
                showActive(frontalPreview);
                toast("Revisa el diseño activo sobre la foto y vuelve a pulsar para confirmarlo.");return;
            }
            if(canUseLive() && (frontalPreview==null || !frontalPreview.isProposalInstalled())){
                android.widget.Toast.makeText(this,"No se pudo mostrar el contorno propuesto: no se trasladará al visor.",android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            if (canUseLive() && proposedOffsets!=null) {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("¿Usar esta propuesta en el visor?")
                        .setMessage("Confirma que las líneas que viste coinciden con tus cejas y que la persona en el visor será la misma. "
                                + "El diseño es frontal, no una fusión de perfiles. Es una simulación estética, no una guía validada para retirar vello.")
                        .setNegativeButton("Seguir revisando",null)
                        .setPositiveButton("Usar propuesta",(dialog,which)->openLive(proposedOffsets)).show();
            } else openLive(null);
        });

        TextView liveNote = makeText(
                "La propuesta aprobada intenta fijarse a triángulos de la malla de ambas cejas al alinearse de frente. "
                + "Se vuelve a proyectar al girar y se oculta si no resulta evaluable. No es seguimiento 3D de vello validado.",
                11, 0xFF91A8B8, false);
        liveNote.setPadding(0, dp(10), 0, 0);
        resultList.addView(liveNote);
    }

    private Button action(String label){
        Button b=new Button(this);
        b.setAllCaps(false);b.setText(label);b.setTextColor(0xffecf9fc);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff193747));
        resultList.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));
        return b;
    }
    private void toast(String s){android.widget.Toast.makeText(this,s,android.widget.Toast.LENGTH_LONG).show();}
    private void clearEffect(BrowPhotoOverlayView view){
        view.setEffect(0);finishLegend.setVisibility(android.view.View.GONE);
    }
    private void showActive(BrowPhotoOverlayView view){
        clearEffect(view);
        view.setViewMode(0);
        compareAction.setText(proposedPlan==null?"Vista de referencia":"Vista: propuesta · tocar para comparar");
    }
    private void effects(BrowPhotoOverlayView view){
        String[] options=patches==null?new String[]{"Contorno y guías","Foto original"}:
                new String[]{"Contorno y guías","Zonas estimadas","Acabado estimado","Foto original"};
        new android.app.AlertDialog.Builder(this).setTitle("Comparar sobre la misma foto")
            .setItems(options,(d,which)->{
                showActive(view);if(which==0)return;
                int i=patches==null?3:which;
                view.setEffect(i);
                finishLegend.setVisibility(android.view.View.VISIBLE);
                finishLegend.setText(i==1?"Verde · conservar. Azul · posible falta de cobertura, dejar crecer o probar relleno. Amarillo · incierto. Rojo · revisar contraste exterior. Sin color · sin datos. No identifica pelos ni indica qué retirar."
                        :i==2?"Acabado aproximado. Se atenúa el contraste exterior y se realza el interior, sin añadir vello.":"Fotografía original sin guías.");
            }).show();
    }
    private void history(BrowPhotoOverlayView view){
        try{
            List<SavedBrow> list=SavedBrow.read(this);
            String[] labels=new String[list.size()+2];
            labels[0]="Guardar el diseño activo";labels[1]="Ocultar comparación";
            for(int i=0;i<list.size();i++)labels[i+2]=list.get(i).label();
            new android.app.AlertDialog.Builder(this).setTitle("Diseños locales · "+list.size()+" de 20")
                .setItems(labels,(d,index)->{
                    if(index==1){clearEffect(view);return;}
                    if(index==0){
                        if(proposedPlan==null||!view.isProposalInstalled()){toast("No hay diseño visible para guardar.");return;}
                        if(list.size()>=20){toast("Elimina un diseño antes de guardar otro.");return;}
                        if(view.alternate()||view.viewMode()!=0){
                            showActive(view);toast("Ya se ve el diseño activo. Revísalo antes de guardarlo.");return;
                        }
                        list.add(0,new SavedBrow(proposedPlan));writeHistory(list,"Diseño guardado localmente sin fotografía.");return;
                    }
                    SavedBrow old=list.get(index-2);
                    new android.app.AlertDialog.Builder(this).setTitle(old.label())
                        .setMessage("Compara únicamente con la misma persona y orientación de cámara. Se ajusta la curva al tamaño de los ojos actuales. El diseño anterior queda en violeta para revisión visual.")
                        .setPositiveButton("Comparar",(a,b)->{
                            showActive(view);view.compareSaved(old);
                            finishLegend.setText("Violeta · diseño guardado. El diseño activo se conserva. "+old.label());
                            finishLegend.setVisibility(android.view.View.VISIBLE);
                        }).setNeutralButton("Eliminar",(a,b)->{
                            list.remove(old);clearEffect(view);writeHistory(list,"Diseño eliminado.");
                        }).setNegativeButton("Cancelar",null).show();
                }).setNegativeButton("Cerrar",null).show();
        }catch(Exception error){toast("No se pudo leer el historial local. Se conserva sin cambios.");}
    }
    private void writeHistory(List<SavedBrow> list,String message){
        try{SavedBrow.write(this,list);toast(message);}
        catch(Exception error){toast("No se pudo guardar el cambio en el historial.");}
    }

    private void openLive(float[] offsets) {
        BrowDesignHandoff.publish(canUseLive()?offsets:null,proposalTailMode,startMode,browStyle,manualSpacing);
        Intent intent=new Intent(this,MainActivity.class);
        intent.putExtra("browlab.clear_review",offsets==null);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    private void addMeshInspection(ViewResult front) {
        try {
            float[][] xyz=new float[front.points.length()][3];
            for (int i=0;i<xyz.length;i++) {
                JSONArray p=front.points.getJSONArray(i);
                for (int a=0;a<3;a++) xyz[i][a]=(float)p.getDouble(a);
            }
            RelativeFaceMesh mesh=new RelativeFaceMesh(xyz,front.previewBitmap.getWidth(),
                    front.previewBitmap.getHeight());
            TextView title=makeText("SUPERFICIE FACIAL ESTIMADA",17,0xFFFFFFFF,true);
            title.setPadding(0,dp(20),0,dp(8));
            resultList.addView(title);
            resultList.addView(makeText("Gira y amplía la geometría de la vista frontal. "
                    + "La profundidad es la estimación de MediaPipe. La textura procede de esta foto; "
                    + "las regiones invisibles quedan sin representar. Las líneas cian son referencias "
                    + "anatómicas del modelo. No es una fusión de las tres vistas.",
                    12,0xFFB7C9D5,false));
            MeshInspectionView view=new MeshInspectionView(this,mesh,front.previewBitmap);
            resultList.addView(view,new LinearLayout.LayoutParams(-1,dp(320)));
            LinearLayout buttons=new LinearLayout(this);
            Button mode=new Button(this);
            mode.setText("Ver textura");
            mode.setAllCaps(false);
            mode.setOnClickListener(v -> {
                boolean textured=!mode.isSelected();
                mode.setSelected(textured);
                mode.setText(textured?"Ver anatomía":"Ver textura");
                view.setTextured(textured);
            });
            buttons.addView(mode,new LinearLayout.LayoutParams(0,dp(48),1));
            Button reset=new Button(this);
            reset.setText("Centrar");
            reset.setAllCaps(false);
            reset.setOnClickListener(v -> view.reset());
            buttons.addView(reset,new LinearLayout.LayoutParams(0,dp(48),1));
            resultList.addView(buttons);
        } catch(Exception invalid) {
            resultList.addView(makeText("La superficie estimada no se pudo construir con esta vista.",
                    12,0xFFFFD18A,false));
        }
    }

    private String orientationDescription(int viewIndex, float offset) {
        ViewOrientationAssessor.Classification classification = viewIndex == 0
                ? ViewOrientationAssessor.classifyFront(offset)
                : ViewOrientationAssessor.classifyProfile(offset);
        switch (classification) {
            case FRONT_CANDIDATE:
                return "desplazamiento compatible con una vista frontal; estimación 2D, no prueba de pose";
            case PROFILE_CANDIDATE:
                return "desplazamiento compatible con un giro lateral; no equivale a grados de yaw";
            case TOO_FRONTAL:
                return viewIndex == 0
                        ? "la nariz no queda dentro del margen frontal estimado"
                        : "el giro lateral parece insuficiente";
            case EXCESSIVE_TURN:
                return "giro lateral aparente excesivo para esta comprobación";
            default:
                return "no evaluable: las anclas nasales/de mejilla no son fiables";
        }
    }

    private void showFailure(String message) {
        runOnUiThread(() -> {
            if (destroyed) return;
            progress.setVisibility(android.view.View.GONE);
            status.setText("No se pudo completar el análisis:\n" + message);
            TextView hint = makeText("Vuelve a la captura y reemplaza únicamente la vista indicada. "
                    + "Las otras dos fotografías se conservan mientras esta pantalla siga abierta.",
                    12, 0xFF91A8B8, false);
            resultList.addView(hint);
        });
    }

    private TextView makeText(String value, float size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(null, android.graphics.Typeface.BOLD);
        return text;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        analysisExecutor.shutdownNow();
        // An in-flight decoder may still be reading these bitmaps. Let Android
        // reclaim them once the view and worker have both released them.
        ownedPreviewBitmaps.clear();
        super.onDestroy();
    }
}
