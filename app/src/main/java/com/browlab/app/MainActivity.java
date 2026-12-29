package com.browlab.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.PointF;
import android.util.Rational;
import android.graphics.Matrix;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ViewPort;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.view.TransformExperimental;
import androidx.camera.view.transform.OutputTransform;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** First BrowLab prototype: live face landmarks and preliminary eyebrow perimeter guides. */
@OptIn(markerClass = TransformExperimental.class)
public final class MainActivity extends ComponentActivity {
    private static final int CAMERA_PERMISSION_REQUEST = 4101;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private static final int[] SCAN_STABILITY_LANDMARKS = {
            1, 10, 33, 55, 63, 70, 105, 133, 152,
            234, 263, 276, 282, 293, 300, 334, 362, 454
    };
    private long lastTimestamp;
    private final AtomicLong cameraRequestId = new AtomicLong();
    private volatile PreviewTarget previewTarget;
    private int boundWidth, boundHeight, boundRotation;
    private boolean started;
    private final Runnable refreshTarget = this::refreshPreviewOutputTransform;
    private final Runnable rebind = this::rebindIfNeeded;

    private static final class PreviewTarget {
        final OutputTransform output;
        final long request;
        final int width, height;
        final boolean front;
        PreviewTarget(OutputTransform output, long request, int width, int height, boolean front) {
            this.output = output;
            this.request = request;
            this.width = width;
            this.height = height;
            this.front = front;
        }
    }

    private PreviewView previewView;
    private BrowOverlayView overlayView;
    private TextView statusText;
    private FaceLandmarker faceLandmarker;
    private ProcessCameraProvider cameraProvider;
    private Camera activeCamera;
    private Button flashButton;
    private Button cameraSwitchButton;
    private View screenFlashView;
    private float previousScreenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    private boolean screenFlashActive = false;
    private boolean frontCameraActive = true;
    private boolean showContours = true;
    private boolean showPoints = false;

    private final BrowRelaxationCheck relaxation=new BrowRelaxationCheck();
    private BrowDesignHandoff.Reviewed pendingReviewedProposal;
    private long proposalDeadline;
    private volatile float[] latestFacePoseMatrix;
    private final ArrayDeque<List<float[]>> recentLandmarkFrames = new ArrayDeque<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private long lastAutomaticScanAttemptMs = 0L;
    private boolean scanMode = false;
    private final Runnable scanProgressMonitor = new Runnable() {
        @Override public void run() {
            if (!scanMode || isFinishing() || isDestroyed()) return;

            int frameCount;
            synchronized (recentLandmarkFrames) {
                frameCount = recentLandmarkFrames.size();
            }
            if (activeCamera == null) {
                statusText.setText("Escaneo " + (scanStep + 1) + "/3 · preparando cámara trasera…");
            } else if (frameCount < 5) {
                statusText.setText("Escaneo " + (scanStep + 1) + "/3 · buscando rostro y estabilidad ("
                        + frameCount + "/5 fotogramas). Mantén el rostro visible.");
            } else {
                long now = SystemClock.uptimeMillis();
                if (now - lastAutomaticScanAttemptMs >= 1200L) {
                    lastAutomaticScanAttemptMs = now;
                    if (stableLandmarkSnapshot() != null) {
                        captureScanView();
                    } else {
                        statusText.setText("Escaneo " + (scanStep + 1)
                                + "/3 · estabilizando seguimiento facial…");
                    }
                }
            }

            if (scanMode) mainHandler.postDelayed(this, 250L);
        }
    };
    private int scanStep = 0;
    private double frontalNoseOffset = Double.NaN;
    private double firstTurnDelta = Double.NaN;
    private JSONObject scanViews = new JSONObject();
    private JSONObject scanPoseMatrices = new JSONObject();
    private Button scanButton;
    private Button primaryAnalysisButton;
    private View controlsPanel;
    private Button controlsToggleButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(8, 11, 16));
        getWindow().setNavigationBarColor(Color.rgb(8, 11, 16));
        buildInterface();
        BrowDesignHandoff.Reviewed reviewed=BrowDesignHandoff.take();
        pendingReviewedProposal=reviewed;
        if(reviewed!=null){overlayView.setTailMode(reviewed.tailMode);overlayView.setStartMode(reviewed.startMode);}
        proposalDeadline=SystemClock.uptimeMillis()+30_000L;

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            initializeTracking();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
        }
    }

    private void buildInterface() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(5, 9, 16));

        previewView = new PreviewView(this);
        previewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        previewView.getPreviewStreamState().observe(this, state -> {
            if (state == PreviewView.StreamState.STREAMING) {
                refreshPreviewOutputTransform();
            } else {
                invalidatePreviewOutputTransform();
            }
        });
        previewView.addOnLayoutChangeListener((view, left, top, right, bottom,
                                               oldLeft, oldTop, oldRight, oldBottom) -> {
            if (configurationChanged()) scheduleRebind();
        });
        root.addView(previewView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlayView = new BrowOverlayView(this);
        root.addView(overlayView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        flashButton = makeButton("Luz");
        flashButton.setEnabled(false);
        flashButton.setOnClickListener(v -> toggleFlashMode());
        cameraSwitchButton = makeButton("↻  Cámara");
        cameraSwitchButton.setTextSize(12);
        cameraSwitchButton.setOnClickListener(v -> switchCamera());
        FrameLayout.LayoutParams swap = new FrameLayout.LayoutParams(dp(104), dp(48),
                Gravity.BOTTOM | Gravity.END);
        swap.setMargins(dp(10),0,dp(10),dp(10));
        root.addView(cameraSwitchButton, swap);

        android.widget.ImageView logo = new android.widget.ImageView(this);
        logo.setImageResource(com.browlab.app.R.drawable.ic_browlab);
        logo.setAlpha(.72f);
        logo.setContentDescription("BrowLab");
        LinearLayout bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setPadding(dp(16), dp(16), dp(16), dp(14));
        bottomPanel.setBackground(panelBackground(0xF20A1420, 0x4437D7E8, 28));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionLabel = new TextView(this);
        String version="";
        try{
            version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        sectionLabel.setText("BrowLab · "+version);
        sectionLabel.setTextColor(0xFF65E5EE);
        sectionLabel.setTextSize(10);
        sectionLabel.setLetterSpacing(0.12f);
        sectionLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(26),dp(26));
        logoParams.setMarginEnd(dp(6));
        statusRow.addView(logo,logoParams);
        statusRow.addView(sectionLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView liveLabel = new TextView(this);
        liveLabel.setText("● LIVE");
        liveLabel.setTextColor(0xFF8DE9B7);
        liveLabel.setTextSize(10);
        liveLabel.setTypeface(null, android.graphics.Typeface.BOLD);
        statusRow.addView(liveLabel);
        bottomPanel.addView(statusRow);

        statusText = new TextView(this);
        statusText.setText("Centra tu rostro para iniciar el análisis.");
        statusText.setTextColor(0xFFE4EDF5);
        statusText.setTextSize(13);
        statusText.setPadding(dp(12), dp(8), dp(12), dp(8));
        statusText.setBackground(panelBackground(0xCC0A1420, 0x5539D9E8, 14));
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP);
        statusText.setGravity(Gravity.CENTER);
        statusText.setTextSize(12);
        statusText.setMaxLines(3);
        statusText.setContentDescription(null);
        statusParams.setMargins(dp(12), dp(62), dp(12), 0);
        root.addView(statusText, statusParams);
        Button resume=makeButton("RETOMAR DISEÑO");
        resume.setVisibility(View.GONE);
        bottomPanel.addView(resume,new LinearLayout.LayoutParams(-1,dp(48)));
        resume.setOnClickListener(v->resumeDesign(null));
        overlayView.onPauseChanged(()->{
            boolean paused=overlayView.hasSuspendedEdits();
            resume.setText("RETOMAR DISEÑO"+overlayView.spacingLabel());
            resume.setVisibility(paused?View.VISIBLE:View.GONE);
            statusText.setBackground(panelBackground(paused?0xff83420c:0xCC0A1420,0x5539D9E8,14));
            if(paused&&controlsPanel instanceof ScrollView)((ScrollView)controlsPanel).scrollTo(0,0);
        });
        statusText.setOnClickListener(v -> {
            if(overlayView.hasSuspendedEdits()){resumeDesign(null);return;}
            new android.app.AlertDialog.Builder(this)
                .setTitle("Alineación del vídeo")
                .setMessage(diagnostic + "\n\nEl recorte y la rotación son comprobaciones técnicas. "
                        + "Verifica los puntos con ambos ojos y la nariz visibles.")
                .setPositiveButton("Cerrar", null).show();
        });

        scanButton = makeButton("REGISTRAR VISTAS DEL ROSTRO");
        scanButton.setTextSize(13);
        scanButton.setTypeface(null, android.graphics.Typeface.BOLD);
        scanButton.setTextColor(Color.rgb(4, 17, 25));
        scanButton.setBackground(panelBackground(0xFF55E4E8, 0xFF55E4E8, 18));
        bottomPanel.addView(scanButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));
        scanButton.setOnClickListener(v -> {
            if (!scanMode) {
                beginFacialScan();
            } else {
                captureScanView();
            }
            setControlsExpanded(false);
        });

        LinearLayout editRow = new LinearLayout(this);
        editRow.setOrientation(LinearLayout.HORIZONTAL);
        editRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        editParams.topMargin = dp(8);
        bottomPanel.addView(editRow, editParams);

        Button contourButton = makeButton("GUÍAS  ON");
        contourButton.setOnClickListener(v -> {
            showContours = !showContours;
            contourButton.setText(showContours ? "GUÍAS  ON" : "GUÍAS  OFF");
            overlayView.setShowContours(showContours);
        });
        editRow.addView(contourButton, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        Button pointsButton = makeButton("PUNTOS  OFF");
        pointsButton.setOnClickListener(v -> {
            showPoints = !showPoints;
            pointsButton.setText(showPoints ? "PUNTOS  ON" : "PUNTOS  OFF");
            overlayView.setShowPoints(showPoints);
        });
        LinearLayout.LayoutParams pointsParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        pointsParams.leftMargin = dp(8);
        editRow.addView(pointsButton, pointsParams);

        Button deleteProfileButton = makeButton("BORRAR PERFIL");
        deleteProfileButton.setOnClickListener(v -> {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("¿Borrar el perfil facial?")
                    .setMessage("La sesión de fotos se conserva por separado.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Borrar", (dialog, which) -> android.widget.Toast.makeText(this,
                            FacialProfileStore.delete(this) ? "Perfil eliminado" : "No se pudo eliminar",
                            android.widget.Toast.LENGTH_LONG).show()).show();
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        deleteParams.leftMargin = dp(8);
        editRow.addView(deleteProfileButton, deleteParams);

        LinearLayout adjustments = new LinearLayout(this);
        Button edit = makeButton("EDITAR PUNTOS");
        edit.setOnClickListener(v -> {
            if(overlayView.hasSuspendedEdits()){resumeDesign(null);return;}
            boolean enabled = !edit.isSelected();
            edit.setSelected(enabled);
            edit.setText(enabled ? "BLOQUEAR PUNTOS" : "EDITAR PUNTOS");
            overlayView.setEditing(enabled);
            if (enabled) {
                verifyAnchors = false;
                overlayView.showAlignmentCheck(false);
                showPoints = true;
                overlayView.setShowPoints(true);
                pointsButton.setText("PUNTOS  ON");
                setControlsExpanded(false);
            }
        });
        adjustments.addView(edit,new LinearLayout.LayoutParams(0,dp(48),1));
        Button undo = makeButton("DESHACER AJUSTE");
        undo.setOnClickListener(v -> overlayView.undo());
        adjustments.addView(undo,new LinearLayout.LayoutParams(0,dp(48),1));
        bottomPanel.addView(adjustments);
        Button styleButton=makeButton("TIPO DE CEJA");
        styleButton.setOnClickListener(v->{
            setControlsExpanded(false);
            if(overlayView.hasSuspendedEdits()){
                resumeDesign(()->styleButton.performClick());return;
            }
            if(pendingReviewedProposal!=null){
                android.widget.Toast.makeText(this,"Espera a que se alinee el diseño.",android.widget.Toast.LENGTH_SHORT).show();return;
            }
            BrowStylePicker.show(this,overlayView.browStyle(),mode->{
                if(!overlayView.chooseStyle(mode)){
                    android.widget.Toast.makeText(this,"Se conserva el diseño anterior. Mira de frente con ambas cejas visibles y vuelve a probar.",android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                showContours=true;overlayView.setShowContours(true);contourButton.setText("GUÍAS  ON");
                verifyAnchors=false;overlayView.showAlignmentCheck(false);
            });
        });
        bottomPanel.addView(styleButton,new LinearLayout.LayoutParams(-1,dp(48)));
        Button spacingButton=makeButton("AJUSTAR ENTRECEJO");
        spacingButton.setOnClickListener(v->{
            setControlsExpanded(false);
            if(pendingReviewedProposal!=null){
                android.widget.Toast.makeText(this,"Espera a que se alinee la propuesta.",android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            if(overlayView.hasSuspendedEdits()){
                resumeDesign(()->spacingButton.performClick());return;
            }
            int[] target=overlayView.targetSpacing();
            SpacingControls.open(this,overlayView,null,target!=null?target:overlayView.hasDesign()?overlayView.currentSpacing():null,values->{
                if(!overlayView.applySpacing(values))return false;
                showContours=true;contourButton.setText("GUÍAS  ON");verifyAnchors=false;
                android.widget.Toast.makeText(this,"Inicio ajustado. Puedes usar Deshacer ajuste.",android.widget.Toast.LENGTH_SHORT).show();
                return true;
            });
        });
        bottomPanel.addView(spacingButton,new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout workRow=new LinearLayout(this);
        Button fixButton=makeButton("FIJAR / LIBERAR DISEÑO");
        fixButton.setOnClickListener(v->{
            setControlsExpanded(false);
            if(overlayView.hasSuspendedEdits()){
                resumeDesign(()->android.widget.Toast.makeText(this,
                    "Diseño recuperado"+overlayView.spacingLabel()+". Revísalo antes de fijar o liberar.",
                    android.widget.Toast.LENGTH_LONG).show());
                return;
            }
            if(overlayView.hasLock()){
                overlayView.unfixDesign();
                android.widget.Toast.makeText(this,"Diseño liberado; vuelven las medidas del contorno actual.",android.widget.Toast.LENGTH_SHORT).show();
            }else new android.app.AlertDialog.Builder(this)
                .setTitle("Fijar diseño"+overlayView.spacingLabel())
                .setMessage("Se ancla el contorno a la malla de ambas cejas para proyectarlo durante giros. Fíjalo de frente y solo tras revisar qué quieres conservar. El registro sigue siendo estimado; no detecta pelos ni garantiza una depilación exacta.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Fijar",(d,w)->{
                    if(overlayView.fixDesign()){
                        edit.setSelected(false);edit.setText("EDITAR PUNTOS");
                        setControlsExpanded(false);
                        android.widget.Toast.makeText(this,"Diseño fijado; gira lentamente para revisarlo.",android.widget.Toast.LENGTH_SHORT).show();
                    }else if(overlayView.hasSuspendedEdits()){
                        resumeDesign(null);
                    }else android.widget.Toast.makeText(this,"Sin fijar. Aleja un poco el teléfono y muestra ambas cejas de frente.",android.widget.Toast.LENGTH_LONG).show();
                }).show();
        });
        workRow.addView(fixButton,new LinearLayout.LayoutParams(0,dp(49),1));
        Button viewButton=makeButton("VISTA DE CONTORNO");
        viewButton.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
                .setTitle("Qué contorno mostrar")
                .setSingleChoiceItems(new String[]{"Diseño o referencia si no existe","Referencia anatómica actual","Ambos (actual en blanco)"},overlayView.viewMode(),(d,which)->{
                    overlayView.setViewMode(which);d.dismiss();setControlsExpanded(false);
                }).setNegativeButton("Cancelar",null).show());
        workRow.addView(viewButton,new LinearLayout.LayoutParams(0,dp(49),1));
        bottomPanel.addView(workRow);

        Button mappingButton=makeButton("VISAGISMO · CAPAS");
        mappingButton.setOnClickListener(v->BrowMappingControls.choose(this,overlayView,()->{
            mappingButton.setText(overlayView.mappingGroups()==0?"VISAGISMO · SOLO PERÍMETRO":
                    "VISAGISMO · "+Integer.bitCount(overlayView.mappingGroups())+" CAPAS");
            showContours=overlayView.isShowingContours();showPoints=overlayView.isShowingPoints();
            contourButton.setText(showContours?"GUÍAS  ON":"GUÍAS  OFF");
            pointsButton.setText(showPoints?"PUNTOS  ON":"PUNTOS  OFF");
            edit.setSelected(overlayView.isEditing());
            edit.setText(overlayView.isEditing()?"BLOQUEAR PUNTOS":"EDITAR PUNTOS");
            if(overlayView.mappingGroups()==0) {verifyAnchors=false;overlayView.showAlignmentCheck(false);}
            setControlsExpanded(false);
        }));
        bottomPanel.addView(mappingButton,new LinearLayout.LayoutParams(-1,dp(44)));
        Button startGuide=makeButton("VERTICALES DE INICIO");
        startGuide.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
            .setTitle("Guías de inicio en vivo")
            .setSingleChoiceItems(StartMapping.NAMES,overlayView.startMode(),(d,i)->{
                overlayView.setStartMode(i);
                overlayView.setMappingGroups(overlayView.mappingGroups()|BrowConstruction.AXES);
                mappingButton.setText("VISAGISMO · "+Integer.bitCount(overlayView.mappingGroups())+" CAPAS");
                d.dismiss();setControlsExpanded(false);
                android.widget.Toast.makeText(this,"Guías visuales. Para recalcular el diseño, elige el método en la foto frontal.",android.widget.Toast.LENGTH_LONG).show();
            }).setNegativeButton("Cerrar",null).show());
        bottomPanel.addView(startGuide,new LinearLayout.LayoutParams(-1,dp(44)));
        LinearLayout constructionRow=new LinearLayout(this);
        Button tailButton=makeButton("REFERENCIA DE COLA");
        tailButton.setOnClickListener(v->BrowMappingControls.tail(this,overlayView,()->{
            if(overlayView.hasDesign())android.widget.Toast.makeText(this,"Referencia visual cambiada; vuelve al análisis de fotos para recalcular la propuesta.",android.widget.Toast.LENGTH_LONG).show();
            setControlsExpanded(false);
        }));
        constructionRow.addView(tailButton,new LinearLayout.LayoutParams(0,dp(44),1));
        Button measureButton=makeButton("MEDIDAS Y ESCALA");
        measureButton.setOnClickListener(v->BrowMappingControls.measures(this,overlayView));
        constructionRow.addView(measureButton,new LinearLayout.LayoutParams(0,dp(44),1));
        bottomPanel.addView(constructionRow);
        Button relaxButton=makeButton("COMPARAR OJOS ABIERTOS / CERRADOS");
        relaxButton.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
                .setTitle("Comparación con frente relajada")
                .setMessage("Mira de frente sin levantar las cejas. Cuando la app registre ojos abiertos, cierra ambos párpados suavemente y mantén la posición hasta oír la confirmación. No necesita fotos adicionales; mide referencias del vídeo.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Iniciar",(dialog,which)->startRelaxation()).show());
        bottomPanel.addView(relaxButton,new LinearLayout.LayoutParams(-1,dp(44)));
        
        Button diagnosticsButton = makeButton("PRUEBA DE FUNCIONAMIENTO");
        diagnosticsButton.setTextSize(11);
        LinearLayout.LayoutParams diagnosticsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        diagnosticsParams.topMargin = dp(8);
        bottomPanel.addView(diagnosticsButton, diagnosticsParams);
        diagnosticsButton.setOnClickListener(v ->
                startActivity(new Intent(this, DiagnosticsActivity.class)));

        Button check = makeButton("PROBAR ALINEACIÓN · OJOS Y NARIZ");
        check.setOnClickListener(v -> {
            verifyAnchors = !verifyAnchors;
            overlayView.showAlignmentCheck(verifyAnchors);
            check.setText(verifyAnchors ? "VOLVER A LAS CEJAS" : "PROBAR ALINEACIÓN · OJOS Y NARIZ");
            setControlsExpanded(false);
        });
        bottomPanel.addView(check, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout precisionRow = new LinearLayout(this);
        precisionRow.setOrientation(LinearLayout.HORIZONTAL);
        precisionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams precisionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        precisionParams.topMargin = dp(7);
        bottomPanel.addView(precisionRow, precisionParams);

        Button colorButton = makeButton("COLOR: CIAN");
        precisionRow.addView(colorButton, new LinearLayout.LayoutParams(dp(118),
                LinearLayout.LayoutParams.MATCH_PARENT));
        final int[][] palettes = {
                {0xFF55E8F2, 0xFFFFFFFF},
                {0xFFFF75D5, 0xFFFFE6F7},
                {0xFFFFC857, 0xFFFFFFFF},
                {0xFF8C9EFF, 0xFFE8EAFF},
                {0xFFFFFFFF, 0xFFFFFFFF},
                {0xFF000000, 0xFF000000}
        };
        final String[] paletteNames = {"CIAN", "MAGENTA", "DORADO", "VIOLETA", "BLANCO", "NEGRO"};
        final int[] paletteIndex = {0};
        colorButton.setOnClickListener(v -> {
            paletteIndex[0] = (paletteIndex[0] + 1) % palettes.length;
            overlayView.setPalette(palettes[paletteIndex[0]][0], palettes[paletteIndex[0]][1]);
            colorButton.setText("COLOR: " + paletteNames[paletteIndex[0]]);
        });

        TextView thicknessLabel = new TextView(this);
        thicknessLabel.setText("GROSOR");
        thicknessLabel.setTextColor(0xFFB7C9D5);
        thicknessLabel.setTextSize(10);
        thicknessLabel.setPadding(dp(9), 0, dp(4), 0);
        precisionRow.addView(thicknessLabel);
        SeekBar thicknessSeek = new SeekBar(this);
        thicknessSeek.setMax(22);
        thicknessSeek.setProgress(3);
        thicknessSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF55E8F2));
        thicknessSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF55E8F2));
        precisionRow.addView(thicknessSeek, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        thicknessSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                overlayView.setStrokeWidthDp(.55f + progress * 0.1f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        Button resetGuidesButton = makeButton("REINICIAR");
        resetGuidesButton.setTextSize(9);
        precisionRow.addView(resetGuidesButton, new LinearLayout.LayoutParams(dp(86),
                LinearLayout.LayoutParams.MATCH_PARENT));
        resetGuidesButton.setOnClickListener(v -> {
            pendingReviewedProposal=null;
            overlayView.resetAdjustments();
            statusText.setText("Ajustes de puntos restablecidos a la malla facial detectada.");
        });

        TextView note = new TextView(this);
        note.setText("Fija un diseño de frente y compara con la referencia actual. En perfil se proyecta solo la ceja visible; las medidas bilaterales requieren vista frontal. No delimita vello real.");
        note.setTextColor(0xFF8FA4B5);
        note.setTextSize(10);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(9);
        bottomPanel.addView(note, noteParams);

        // Keep the camera/face as the primary surface. The full tool panel is
        // opened on demand and constrained to a scrollable portion of the screen.
        ScrollView controlsScroll = new ScrollView(this);
        controlsScroll.setFillViewport(false);
        controlsScroll.setClipToPadding(false);
        controlsScroll.addView(bottomPanel, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        int panelMaxHeight = Math.round(getResources().getDisplayMetrics().heightPixels * 0.58f);
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, panelMaxHeight, Gravity.TOP);
        bottomParams.setMargins(dp(10), dp(62), dp(10), dp(66));
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int max = Math.round((b-t) * .62f);
            if (bottomParams.height != max) {
                bottomParams.height = max;
                controlsScroll.setLayoutParams(bottomParams);
            }
        });
        controlsScroll.setVisibility(View.GONE);
        controlsPanel = controlsScroll;
        root.addView(controlsScroll, bottomParams);

        controlsToggleButton = makeButton("Controles  ▾");
        controlsToggleButton.setTextSize(11);
        controlsToggleButton.setBackground(panelBackground(0xE610202D, 0xAA39D9E8, 18));
        controlsToggleButton.setOnClickListener(v ->
                setControlsExpanded(controlsPanel.getVisibility() != View.VISIBLE));
        Button styleShortcut=makeButton("Tipo de ceja");
        styleShortcut.setBackground(panelBackground(0xff55e4e8,0xff55e4e8,16));
        styleShortcut.setOnClickListener(v->styleButton.performClick());
        CameraHeader header=new CameraHeader(this,flashButton,controlsToggleButton,styleShortcut,dp(6));
        FrameLayout.LayoutParams headerParams=new FrameLayout.LayoutParams(-1,dp(48),Gravity.TOP);
        headerParams.setMargins(dp(10),dp(8),dp(10),0);
        root.addView(header,headerParams);

        // Keep the primary image-analysis workflow visible without opening controls.
        primaryAnalysisButton = makeButton("Diseñar con fotos o vídeo");
        primaryAnalysisButton.setTextSize(12);
        primaryAnalysisButton.setTypeface(null, android.graphics.Typeface.BOLD);
        primaryAnalysisButton.setTextColor(Color.rgb(4, 17, 25));
        primaryAnalysisButton.setBackground(panelBackground(0xFF55E4E8, 0xFF55E4E8, 18));
        FrameLayout.LayoutParams primaryAnalysisParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(48), Gravity.BOTTOM);
        primaryAnalysisParams.setMargins(dp(10), 0, dp(122), dp(10));
        root.addView(primaryAnalysisButton, primaryAnalysisParams);
        primaryAnalysisButton.setOnClickListener(v ->
                startActivity(new Intent(this, CaptureIntakeActivity.class)));

        // Front-screen fill light: the bright perimeter illuminates the face while
        // a transparent horizontal oval keeps the eyebrows and eyes visible to the camera.
        screenFlashView = new View(this) {
            private final Paint cutoutPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float width = getWidth();
                float height = getHeight();
                if (width <= 0f || height <= 0f) return;

                canvas.saveLayer(0f, 0f, width, height, null);
                canvas.drawColor(0xFFFFF8EE);

                float ovalWidth = width * 0.95f;
                float ovalHeight = height * (height > width ? .62f : .87f);
                float centerX = width * 0.5f;
                float centerY = height * .49f;
                RectF viewingWindow = new RectF(
                        centerX - ovalWidth * 0.5f,
                        centerY - ovalHeight * 0.5f,
                        centerX + ovalWidth * 0.5f,
                        centerY + ovalHeight * 0.5f);

                cutoutPaint.setStyle(Paint.Style.FILL);
                cutoutPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                canvas.drawOval(viewingWindow, cutoutPaint);
                cutoutPaint.setXfermode(null);

                // A subtle boundary makes the clear viewing window easy to identify
                // without placing an opaque layer over the eyes or eyebrow area.
                edgePaint.setStyle(Paint.Style.STROKE);
                edgePaint.setStrokeWidth(dp(2f));
                edgePaint.setColor(0x66FFFFFF);
                canvas.drawOval(viewingWindow, edgePaint);
                canvas.restore();
            }
        };
        screenFlashView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        screenFlashView.setVisibility(View.GONE);
        // Light behind the controls, with gestures still reaching the overlay.
        root.addView(screenFlashView, 1, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        EdgeInsets.apply(root);
        setContentView(root);
    }

    private float gestureStartX, gestureStartY;
    private boolean canOpen;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            gestureStartX = event.getX();
            gestureStartY = event.getY();
            canOpen = gestureStartY < dp(105) && controlsPanel.getVisibility() != View.VISIBLE;
        } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && canOpen
                && event.getY() - gestureStartY > dp(44)
                && Math.abs(event.getX() - gestureStartX) < dp(60)) {
            canOpen = false;
            android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
            cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            setControlsExpanded(true);
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void resumeDesign(Runnable next){
        setControlsExpanded(false);
        new android.app.AlertDialog.Builder(this)
            .setTitle("Retomar diseño"+overlayView.spacingLabel())
            .setMessage("Se interrumpió el seguimiento. Mira de frente y confirma que eres la misma persona para recuperar tus ajustes.")
            .setPositiveButton("Soy yo · retomar",(dialog,which)->{
                if(!overlayView.resumeEdits()){
                    android.widget.Toast.makeText(this,"Coloca ambas cejas de frente y vuelve a tocar el aviso.",android.widget.Toast.LENGTH_LONG).show();
                    return;
                }
                verifyAnchors=false;overlayView.showAlignmentCheck(false);
                statusText.setText(overlayView.referenceStatus());
                if(next!=null)next.run();
            })
            .setNegativeButton("Mantener en pausa",null).show();
    }

    private void setControlsExpanded(boolean expanded) {
        if (controlsPanel == null || controlsToggleButton == null) return;
        if(expanded&&overlayView.hasSuspendedEdits())controlsPanel.scrollTo(0,0);
        controlsPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        controlsToggleButton.setText(expanded ? "Cerrar  ▴" : "Controles  ▾");
        statusText.setVisibility(expanded ? View.GONE : View.VISIBLE);
    }

    private void invalidatePreviewOutputTransform() {
        previewTarget = null;
        resetTracking();
    }

    private void refreshPreviewOutputTransform() {
        mainHandler.removeCallbacks(refreshTarget);
        if (!started || activeCamera == null || previewView.getDisplay() == null
                || previewView.getPreviewStreamState().getValue() != PreviewView.StreamState.STREAMING) return;
        if (configurationChanged()) {
            scheduleRebind();
            return;
        }
        OutputTransform output = previewView.getOutputTransform();
        if (output == null) {
            invalidatePreviewOutputTransform();
            mainHandler.postDelayed(refreshTarget, 100);
            return;
        }
        resetTracking();
        previewTarget = new PreviewTarget(output, cameraRequestId.get(), boundWidth, boundHeight,
                frontCameraActive);
    }

    private boolean configurationChanged() {
        return previewView.getDisplay() != null && (previewView.getDisplay().getRotation() != boundRotation
                || previewView.getWidth() != boundWidth || previewView.getHeight() != boundHeight);
    }

    private void scheduleRebind() {
        if (activeCamera == null || !started) return;
        invalidatePreviewOutputTransform();
        mainHandler.removeCallbacks(rebind);
        mainHandler.postDelayed(rebind, 100);
    }

    private void rebindIfNeeded() {
        if (activeCamera == null || !started) return;
        if (configurationChanged()) {
            startCamera(frontCameraActive ? CameraSelector.DEFAULT_FRONT_CAMERA
                    : CameraSelector.DEFAULT_BACK_CAMERA);
        } else {
            refreshPreviewOutputTransform();
        }
    }

    private final android.hardware.display.DisplayManager.DisplayListener displayListener =
            new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) {}
        @Override public void onDisplayRemoved(int id) {}
        @Override public void onDisplayChanged(int id) {
            if (previewView.getDisplay() != null && previewView.getDisplay().getDisplayId() == id
                    && configurationChanged()) scheduleRebind();
        }
    };

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        BrowDesignHandoff.Reviewed reviewed=BrowDesignHandoff.take();
        if(intent.getBooleanExtra("browlab.clear_review",false)){
            pendingReviewedProposal=null;overlayView.resetAdjustments();
        }
        if(reviewed!=null) {
            overlayView.resetAdjustments();
            overlayView.setTailMode(reviewed.tailMode);
            overlayView.setStartMode(reviewed.startMode);
            pendingReviewedProposal=reviewed;
            proposalDeadline=SystemClock.uptimeMillis()+30_000L;
        }
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        getSystemService(android.hardware.display.DisplayManager.class)
                .registerDisplayListener(displayListener, mainHandler);
        previewView.post(refreshTarget);
    }

    @Override protected void onStop() {
        relaxation.cancel();
        mainHandler.removeCallbacks(relaxationTimer);
        started = false;
        getSystemService(android.hardware.display.DisplayManager.class)
                .unregisterDisplayListener(displayListener);
        mainHandler.removeCallbacks(rebind);
        mainHandler.removeCallbacks(refreshTarget);
        if (screenFlashActive) endScreenFlash();
        invalidatePreviewOutputTransform();
        super.onStop();
    }

    private android.graphics.drawable.GradientDrawable panelBackground(int fill, int stroke, int radiusDp) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(10);
        button.setAllCaps(false);
        button.setTextColor(0xFFE8F4F7);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setBackground(panelBackground(0xE6152634, 0x5539D9E8, 14));
        if (android.os.Build.VERSION.SDK_INT >= 21) button.setStateListAnimator(null);
        return button;
    }

    private void initializeTracking() {
        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setModelAssetPath("face_landmarker.task")
                    .build();

            FaceLandmarker.FaceLandmarkerOptions options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumFaces(2)
                    .setMinFaceDetectionConfidence(0.55f)
                    .setMinFacePresenceConfidence(0.55f)
                    .setMinTrackingConfidence(0.55f)
                    .setOutputFaceBlendshapes(false)
                    .setOutputFacialTransformationMatrixes(true)
                    .build();

            faceLandmarker = FaceLandmarker.createFromOptions(this, options);
            startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
        } catch (Exception error) {
            statusText.setText("No se pudo iniciar el modelo: " + error.getMessage());
        }
    }

    private final LiveContinuity continuity = new LiveContinuity();
    private long lastGoodTime;
    private String diagnostic = "Aún no hay vídeo";
    private boolean verifyAnchors;
    private final Runnable expireOverlay = () -> {
        resetTracking();
        if (!scanMode && started) statusText.setText("Seguimiento en pausa · centra el rostro");
    };

    private void clearSamples() {
        latestFacePoseMatrix = null;
        recentLandmarkFrames.clear();
    }

    private void resetTracking() {
        lastGoodTime=0;
        relaxation.cancel();
        mainHandler.removeCallbacks(relaxationTimer);
        mainHandler.removeCallbacks(expireOverlay);
        clearSamples();
        continuity.clear();
        overlayView.clearFace();
    }

    private void pauseFrame(PreviewTarget target, String message) {
        if (target != previewTarget || !started) return;
        resetTracking();
        diagnostic = message;
        if (!scanMode) statusText.setText(message);
    }

    private boolean briefLiveUncertainty(long now,String reason){
        if(scanMode||lastGoodTime<=0||now-lastGoodTime>=LiveContinuity.MAX_AGE_MS)return false;
        relaxation.discardUnstable();clearSamples();
        overlayView.hideUncertain(); // never display stale cutting boundaries
        mainHandler.removeCallbacks(expireOverlay);
        mainHandler.postAtTime(expireOverlay,lastGoodTime+LiveContinuity.MAX_AGE_MS);
        statusText.setText("Referencia en pausa · "+reason+" · diseño conservado");
        return true;
    }

    // The worker delivers a complete observation. Pose, scanner window, view
    // dimensions and displayed points only change together on the UI thread.
    private void presentFrame(PreviewTarget target, long captured, String info,
                              FaceLandmarkerResult result, Map<Integer, PointF> points) {
        if (!started || target != previewTarget || target.request != cameraRequestId.get()) return;
        long now = SystemClock.uptimeMillis();
        if (now - captured >= LiveContinuity.MAX_AGE_MS) {
            pauseFrame(target, "Fotograma atrasado · esperando vídeo");
            return;
        }
        diagnostic = info + "\nRetraso de análisis: " + (now - captured) + " ms";
        if (result.faceLandmarks().size() != 1) {
            if(result.faceLandmarks().isEmpty()&&briefLiveUncertainty(now,"esperando señal"))return;
            clearSamples();
            relaxation.discardUnstable();
            if (result.faceLandmarks().isEmpty()
                    && continuity.missing(now) == LiveContinuity.State.FADED) {
                overlayView.setFaded(true);
                mainHandler.removeCallbacks(expireOverlay);
                mainHandler.postAtTime(expireOverlay, lastGoodTime + LiveContinuity.GHOST_MS);
                if (!scanMode) statusText.setText("Señal perdida · referencia anterior");
            } else {
                resetTracking();
                if (!scanMode) statusText.setText(result.faceLandmarks().isEmpty()
                        ? "Centra el rostro en el visor" : "Hay varios rostros · deja solo uno en el visor");
            }
            return;
        }
        int mask=BrowTrackingPose.BOTH;
        String reason=null;
        PointF nose=points.get(1),a,b,left,right;
        if(scanMode){
            reason=previewAnchorRejectionReason(points);
            a=points.get(234);b=points.get(454);left=points.get(33);right=points.get(263);
        }else{
            List<NormalizedLandmark> nativeFace=result.faceLandmarks().get(0);
            float span=nativeFace.size()>263?Math.abs(nativeFace.get(33).x()-nativeFace.get(263).x()):Float.NaN;
            mask=BrowTrackingPose.visible(index->{
                PointF p=points.get(index);return p==null?null:new float[]{p.x,p.y};
            },i->i<nativeFace.size()?nativeFace.get(i).z():Float.NaN,span);
            if(mask==BrowTrackingPose.NONE)reason="ángulo o referencias de ceja no evaluables";
            else reason=visibleBrowRejectionReason(points,mask);
            // Face height and vertical axis remain meaningful under yaw.
            // Unlike cheek width and both outer canthi, they do not collapse
            // just because the far eye becomes foreshortened.
            a=points.get(10);b=points.get(152);left=a;right=b;
        }
        if(reason!=null||nose==null||a==null||b==null||left==null||right==null){
            if(briefLiveUncertainty(now,reason==null?"referencias incompletas":reason))return;
            pauseFrame(target,"Guías en pausa · "+(reason==null?"referencias incompletas":reason));
            diagnostic=info+"\n"+reason;return;
        }
        LiveContinuity.State state=continuity.observe(captured,now,nose.x,nose.y,
                (float)Math.hypot(b.x-a.x,b.y-a.y),left.x,left.y,right.x,right.y);
        if (state != LiveContinuity.State.TRACKING) {
            if(state==LiveContinuity.State.CHECKING&&briefLiveUncertainty(now,"comprobando posición"))return;
            relaxation.discardUnstable();
            clearSamples();
            mainHandler.removeCallbacks(expireOverlay);
            lastGoodTime=0;overlayView.clearFace();
            if (!scanMode) statusText.setText("Comprobando posición…");
            return;
        }
        if (scanMode) {
            List<float[]> matrices = result.facialTransformationMatrixes()
                    .orElse(java.util.Collections.emptyList());
            latestFacePoseMatrix = matrices.isEmpty() ? null : FacialPoseMatrix.copyIfValid(matrices.get(0));
            List<float[]> sample = new ArrayList<>();
            for (NormalizedLandmark p : result.faceLandmarks().get(0)) {
                sample.add(new float[]{p.x(), p.y(), p.z()});
            }
            recentLandmarkFrames.addLast(sample);
            while (recentLandmarkFrames.size() > 8) recentLandmarkFrames.removeFirst();
        }
        lastGoodTime = captured;
        mainHandler.removeCallbacks(expireOverlay);
        mainHandler.postAtTime(expireOverlay, captured + LiveContinuity.MAX_AGE_MS);
        overlayView.setFaded(false);
        overlayView.setFaceMappedToPreview(points,mask);
        if(!scanMode&&overlayView.hasSuspendedEdits()&&pendingReviewedProposal==null){
            statusText.setText(overlayView.referenceStatus());return;
        }
        if (!scanMode && pendingReviewedProposal!=null) {
            if (now>proposalDeadline) {
                pendingReviewedProposal=null;
                android.widget.Toast.makeText(this,"No se pudo alinear la propuesta; vuelve a revisarla en la foto.",
                        android.widget.Toast.LENGTH_LONG).show();
            } else if (mask==BrowTrackingPose.BOTH && overlayView.applyReviewedProposal(pendingReviewedProposal)) {
                pendingReviewedProposal=null;
                if(!overlayView.fixDesign())android.widget.Toast.makeText(this,"Propuesta alineada pero no fijada: revisa de frente antes de usarla.",android.widget.Toast.LENGTH_LONG).show();
            }
        }
        if (!scanMode && relaxation.active() && mask==BrowTrackingPose.BOTH) {
            observeRelaxation(points,now);
        } else if (!scanMode) statusText.setText(verifyAnchors
                ? "Prueba · comprueba nariz y esquinas de los ojos"
                : overlayView.referenceStatus());
    }

    private final Runnable relaxationTimer=new Runnable(){
        @Override public void run(){
            if(!relaxation.active())return;
            BrowRelaxationCheck.State state=relaxation.tick(SystemClock.uptimeMillis());
            if(state==BrowRelaxationCheck.State.EXPIRED){
                signalRelaxation();
                statusText.setText("Comparación incompleta · vuelve a intentarlo de frente");
                android.widget.Toast.makeText(MainActivity.this,"No se obtuvo una comparación estable.",android.widget.Toast.LENGTH_LONG).show();
            }else mainHandler.postDelayed(this,500);
        }
    };
    private void startRelaxation(){
        if(scanMode){android.widget.Toast.makeText(this,"Termina el escaneo primero.",android.widget.Toast.LENGTH_SHORT).show();return;}
        relaxation.start(SystemClock.uptimeMillis());
        setControlsExpanded(false);
        statusText.setText("Comparación · ojos abiertos, frente relajada");
        mainHandler.removeCallbacks(relaxationTimer);mainHandler.postDelayed(relaxationTimer,500);
    }
    private void signalRelaxation(){
        // An audible acknowledgement helps when the eyes are closed. Silent
        // devices can still use the result dialog and the visual state.
        try{
            android.media.ToneGenerator tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,65);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_ACK,150);
            mainHandler.postDelayed(tone::release,250);
        }catch(RuntimeException ignored){}
    }
    private void observeRelaxation(Map<Integer,PointF> points,long now){
        BrowRelaxationCheck.State before=relaxation.state();
        BrowRelaxationCheck.Sample sample=BrowRelaxationCheck.Sample.from(index->{
            PointF p=points.get(index);return p==null?null:new float[]{p.x,p.y};
        });
        BrowRelaxationCheck.State state=relaxation.offer(sample,now);
        if(state==BrowRelaxationCheck.State.CLOSED){
            if(before!=state)signalRelaxation();
            statusText.setText("Comparación · cierra ambos ojos suavemente");
        }else if(state==BrowRelaxationCheck.State.OPEN)statusText.setText("Comparación · ojos abiertos, frente relajada");
        else if(state==BrowRelaxationCheck.State.DONE){
            mainHandler.removeCallbacks(relaxationTimer);signalRelaxation();
            float variation=relaxation.variation();
            new android.app.AlertDialog.Builder(this).setTitle("Comparación abierta / cerrada")
                    .setMessage(relaxation.result()+"\n\nPuedes reservar esta variabilidad para el próximo análisis de fotos del MISMO rostro en los siguientes diez minutos. Solo modera el peso de la simetría, no modifica el diseño por sí sola.")
                    .setNegativeButton("Cerrar",null)
                    .setPositiveButton("Reservar para análisis",(d,w)->{
                        if(BrowRelaxationCheck.publishVariation(variation,SystemClock.uptimeMillis()))
                            android.widget.Toast.makeText(this,"Comparación reservada para el mismo rostro.",android.widget.Toast.LENGTH_SHORT).show();
                    }).show();
        }else if(state==BrowRelaxationCheck.State.EXPIRED){
            mainHandler.removeCallbacks(relaxationTimer);signalRelaxation();
            statusText.setText("Comparación incompleta · vuelve a probar de frente");
        }
    }

    private String visibleBrowRejectionReason(Map<Integer,PointF> points,int mask){
        if(previewView==null||previewView.getWidth()<=0||previewView.getHeight()<=0)return "visor no disponible";
        for(int i:new int[]{1,10,152}){
            PointF p=points.get(i);if(p==null||!Float.isFinite(p.x)||!Float.isFinite(p.y))return "eje facial incompleto";
        }
        PointF top=points.get(10),bottom=points.get(152);
        float height=(float)Math.hypot(top.x-bottom.x,top.y-bottom.y);
        if(height<dp(55)||height>previewView.getHeight()*2.2f)return "distancia facial no evaluable";
        for(int s=0;s<2;s++){
            if((mask&(1<<s))==0)continue;
            int[] chain=BrowReference.CHAINS[s];
            for(int i:chain){
                PointF p=points.get(i);
                if(p==null||!Float.isFinite(p.x)||!Float.isFinite(p.y)||p.x<0||p.y<0
                    ||p.x>=previewView.getWidth()||p.y>=previewView.getHeight())return "ceja visible fuera del visor";
            }
            for(int i:new int[]{BrowReference.INNER[s],BrowReference.OUTER[s]}){
                PointF p=points.get(i);
                if(p==null||!Float.isFinite(p.x)||!Float.isFinite(p.y)||p.x<0||p.y<0
                    ||p.x>=previewView.getWidth()||p.y>=previewView.getHeight())return "canto ocular fuera del visor";
            }
        }
        return null;
    }

    private String previewAnchorRejectionReason(Map<Integer, PointF> points) {
        if (points == null) return "faltan puntos faciales";
        if (previewView == null || previewView.getWidth() <= 0 || previewView.getHeight() <= 0) {
            return "el visor todavía no tiene dimensiones válidas";
        }

        int[] critical = {1, 33, 133, 234, 263, 362, 454};
        String[] names = {"nariz", "ojo exterior izquierdo", "ojo interior izquierdo",
                "mejilla izquierda", "ojo exterior derecho", "ojo interior derecho",
                "mejilla derecha"};
        float margin = dp(18f);
        float maxX = previewView.getWidth() + margin;
        float maxY = previewView.getHeight() + margin;
        for (int i = 0; i < critical.length; i++) {
            PointF point = points.get(critical[i]);
            if (point == null) return "no se recibió la referencia de " + names[i];
            if (!Float.isFinite(point.x) || !Float.isFinite(point.y)) {
                return "la referencia de " + names[i] + " produjo coordenadas no válidas";
            }
            if (point.x < -margin || point.y < -margin || point.x > maxX || point.y > maxY) {
                return "la referencia de " + names[i] + " quedó fuera del visor";
            }
        }

        PointF nose = points.get(1);
        PointF cheekA = points.get(234);
        PointF cheekB = points.get(454);
        float cheekMinX = Math.min(cheekA.x, cheekB.x);
        float cheekMaxX = Math.max(cheekA.x, cheekB.x);
        float cheekSpan = cheekMaxX - cheekMinX;
        if (cheekSpan < dp(35f)) {
            return "las referencias de ambas mejillas quedaron demasiado juntas";
        }

        float noseMargin = cheekSpan * 0.18f;
        if (nose.x < cheekMinX - noseMargin || nose.x > cheekMaxX + noseMargin) {
            return "la nariz quedó fuera del intervalo de las mejillas; puede ser un giro lateral o un mapeo incorrecto";
        }

        float eyeMargin = cheekSpan * 0.15f;
        int[] eyeAnchors = {33, 133, 263, 362};
        for (int index : eyeAnchors) {
            float x = points.get(index).x;
            if (x < cheekMinX - eyeMargin || x > cheekMaxX + eyeMargin) {
                return "una referencia ocular no coincide con el intervalo de las mejillas";
            }
        }
        return null;
    }

    private void beginFacialScan() {
        relaxation.cancel();mainHandler.removeCallbacks(relaxationTimer);
        mainHandler.removeCallbacks(scanProgressMonitor);
        scanMode = true;
        scanStep = 0;
        lastAutomaticScanAttemptMs = 0L;
        synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
        frontalNoseOffset = Double.NaN;
        firstTurnDelta = Double.NaN;
        scanViews = new JSONObject();
        scanPoseMatrices = new JSONObject();
        latestFacePoseMatrix = null;
        scanButton.setText("GUARDAR VISTA FRONTAL · MANUAL");
        statusText.setText("Registro multivista 1/3 · cámara trasera. El sistema guardará automáticamente al detectar 5 fotogramas estables. También puedes tocar el botón para intentar guardar la vista.");
        startCamera(CameraSelector.DEFAULT_BACK_CAMERA);
        mainHandler.postDelayed(scanProgressMonitor, 350L);
    }

    private void captureScanView() {
        List<float[]> face = stableLandmarkSnapshot();
        if (face == null || face.size() < 455) {
            statusText.setText("Aún no hay 5 fotogramas estables. Mantén el rostro visible y quieto; todavía no se ha guardado esta vista.");
            return;
        }

        float[] poseMatrix = latestFacePoseMatrix;
        if (!isValidFacialPoseMatrix(poseMatrix)) {
            statusText.setText("El modelo todavía no entregó una matriz facial 4×4 válida para esta vista. Mantén el rostro visible y vuelve a intentar; la vista no se guardó.");
            return;
        }

        double noseOffset = noseOffset(face);
        if (!Double.isFinite(noseOffset)) {
            statusText.setText("No puedo estimar la orientación. Mantén visibles nariz y ambos lados del rostro.");
            return;
        }

        final double minTurn = 0.12d;
        final double maxTurn = 0.60d;
        if (scanStep == 0) {
            if (Math.abs(noseOffset) > 0.18d) {
                statusText.setText("Vista frontal: mira directamente a la cámara y coloca la nariz centrada.");
                return;
            }
            frontalNoseOffset = noseOffset;
        } else {
            double delta = noseOffset - frontalNoseOffset;
            double magnitude = Math.abs(delta);
            if (magnitude < minTurn) {
                statusText.setText("Gira un poco más la cabeza; todavía parece una vista frontal.");
                return;
            }
            if (magnitude > maxTurn) {
                statusText.setText("Giro excesivo. Vuelve un poco hacia la cámara, aproximadamente 45°.");
                return;
            }
            if (scanStep == 1) {
                firstTurnDelta = delta;
            } else if (delta * firstTurnDelta >= 0d) {
                statusText.setText("Ahora gira hacia el lado contrario al de la captura anterior.");
                return;
            }
        }

        String[] names = {"front", "turnA", "turnB"};
        try {
            JSONArray points = new JSONArray();
            for (float[] point : face) {
                JSONArray xyz = new JSONArray();
                xyz.put(point[0]);
                xyz.put(point[1]);
                xyz.put(point[2]);
                points.put(xyz);
            }
            JSONArray poseValues = new JSONArray();
            for (float value : poseMatrix) poseValues.put(value);
            scanViews.put(names[scanStep], points);
            scanPoseMatrices.put(names[scanStep], poseValues);
            scanStep++;
            latestFacePoseMatrix = null;
            synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }

            if (scanStep == 1) {
                scanButton.setText("GUARDAR GIRO A · MANUAL");
                statusText.setText("Vista 1/3 registrada. Gira aproximadamente 45° hacia un lado y mantén la posición; la siguiente vista se guardará automáticamente cuando el seguimiento esté estable.");
            } else if (scanStep == 2) {
                scanButton.setText("GUARDAR GIRO B · MANUAL");
                statusText.setText("Vista 2/3 registrada. Gira hacia el lado contrario y mantén la posición; el sistema comprobará que sea una vista distinta.");
            } else {
                finishFacialScan();
            }
        } catch (JSONException exception) {
            statusText.setText("No se pudo preparar el perfil facial: " + exception.getMessage());
        }
    }

    /**
     * Builds one scan sample from recent live-video frames. A low temporal variance
     * rejects frames captured while the user is still turning or the tracker is jittering.
     */
    private List<float[]> stableLandmarkSnapshot() {
        List<List<float[]>> frames;
        synchronized (recentLandmarkFrames) {
            if (recentLandmarkFrames.size() < 5) return null;
            frames = new ArrayList<>(recentLandmarkFrames);
        }
        int pointCount = frames.get(frames.size() - 1).size();
        if (pointCount < 455) return null;

        // Nose yaw alone is not enough: key eye, cheek, brow and face-outline
        // landmarks must also remain steady across the sampled live frames.
        if (!LandmarkStability.isStable(frames, SCAN_STABILITY_LANDMARKS, 0.018f)) {
            return null;
        }

        double meanOffset = 0d;
        for (List<float[]> frame : frames) {
            if (frame.size() != pointCount) return null;
            double offset = noseOffset(frame);
            if (!Double.isFinite(offset)) return null;
            meanOffset += offset;
        }
        meanOffset /= frames.size();

        double variance = 0d;
        for (List<float[]> frame : frames) {
            double delta = noseOffset(frame) - meanOffset;
            variance += delta * delta;
        }
        double standardDeviation = Math.sqrt(variance / frames.size());
        if (standardDeviation > 0.035d) return null;

        // Keep the observation and the pose from the very same frame.
        return frames.get(frames.size() - 1);
    }

    /**
     * Estimates yaw direction from the nose tip relative to the midpoint of the cheek
     * contour landmarks. This is a lightweight 2D proxy, not a calibrated head-pose angle.
     */
    private double noseOffset(List<float[]> face) {
        if (face == null || face.size() <= 454) return Double.NaN;
        float[] nose = face.get(1);
        float[] leftCheek = face.get(234);
        float[] rightCheek = face.get(454);
        double width = Math.abs(rightCheek[0] - leftCheek[0]);
        if (width < 0.05d) return Double.NaN;
        double midpoint = (leftCheek[0] + rightCheek[0]) / 2d;
        return (nose[0] - midpoint) / width;
    }

    private void finishFacialScan() throws JSONException {
        JSONObject measurements = new JSONObject();
        JSONArray front = scanViews.optJSONArray("front");
        if (front == null || front.length() <= 454) {
            statusText.setText("Escaneo incompleto. Repite las capturas.");
            scanMode = false;
            mainHandler.removeCallbacks(scanProgressMonitor);
            scanButton.setText("REGISTRAR VISTAS DEL ROSTRO");
            startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
            return;
        }
        double faceWidth = distance2d(front.getJSONArray(234), front.getJSONArray(454));
        double faceHeight = distance2d(front.getJSONArray(10), front.getJSONArray(152));
        JSONArray turnB = scanViews.optJSONArray("turnB");
        double turnBOffsetDelta = Double.NaN;
        if (turnB != null && turnB.length() > 454) {
            turnBOffsetDelta = noseOffsetJson(turnB) - frontalNoseOffset;
        }
        measurements.put("faceWidthNormalized", faceWidth);
        measurements.put("faceHeightNormalized", faceHeight);
        measurements.put("faceHeightWidthRatio", faceWidth > 0d ? faceHeight / faceWidth : 0d);
        measurements.put("frontalNoseOffsetMagnitude", Math.abs(frontalNoseOffset));
        measurements.put("turnAOffsetDeltaMagnitude", Math.abs(firstTurnDelta));
        measurements.put("turnBOffsetDeltaMagnitude",
                Double.isFinite(turnBOffsetDelta) ? Math.abs(turnBOffsetDelta) : 0d);
        measurements.put("turnDirectionsOpposite",
                Double.isFinite(turnBOffsetDelta) && turnBOffsetDelta * firstTurnDelta < 0d ? 1d : 0d);
        measurements.put("scanIsMetric3d", 0d);
        measurements.put("poseMatrixCount", scanPoseMatrices.length());
        measurements.put("poseMatrixColumnMajor", 1d);
        measurements.put("poseTransformCanonicalToObserved", 1d);

        JSONObject profile = new JSONObject();
        profile.put("views", scanViews);
        profile.put("measurements", measurements);
        profile.put("poseMatrices", scanPoseMatrices);
        boolean saved = FacialProfileStore.save(this, profile);
        scanMode = false;
        mainHandler.removeCallbacks(scanProgressMonitor);
        scanButton.setText("REGISTRAR VISTAS DEL ROSTRO");
        startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
        statusText.setText(saved
                ? "Perfil multivista guardado con landmarks 3D estimados y matrices faciales 4×4 por vista. No es una reconstrucción 3D métrica ni una malla fusionada. No se guardaron imágenes ni vídeo."
                : "No se pudo guardar el perfil multivista. Revisa la iluminación y repite el escaneo.");
    }

    private double distance2d(JSONArray first, JSONArray second) throws JSONException {
        return Math.hypot(first.getDouble(0) - second.getDouble(0),
                first.getDouble(1) - second.getDouble(1));
    }

    /**
     * MediaPipe returns a 4x4 column-major transform from its canonical face
     * model to the observed face. It is a pose transform, not a metric scan
     * or a fused 3D reconstruction.
     */
    private boolean isValidFacialPoseMatrix(float[] matrix) {
        return FacialPoseMatrix.isValid(matrix);
    }

    private double noseOffsetJson(JSONArray face) throws JSONException {
        if (face == null || face.length() <= 454) return Double.NaN;
        JSONArray nose = face.getJSONArray(1);
        JSONArray leftCheek = face.getJSONArray(234);
        JSONArray rightCheek = face.getJSONArray(454);
        double width = Math.abs(rightCheek.getDouble(0) - leftCheek.getDouble(0));
        if (width < 0.05d) return Double.NaN;
        double midpoint = (leftCheek.getDouble(0) + rightCheek.getDouble(0)) / 2d;
        return (nose.getDouble(0) - midpoint) / width;
    }

    private void startCamera(CameraSelector selector) {
        if (screenFlashActive) endScreenFlash();
        Camera previousCamera = activeCamera;
        if (previousCamera != null && previousCamera.getCameraInfo().hasFlashUnit()) {
            // Scanner transitions use startCamera directly, so torch shutdown
            // belongs here rather than only in the manual camera-switch button.
            previousCamera.getCameraControl().enableTorch(false);
        }
        activeCamera = null;
        mainHandler.removeCallbacks(rebind);
        invalidatePreviewOutputTransform();
        final long requestId = cameraRequestId.incrementAndGet();
        statusText.setText(selector == CameraSelector.DEFAULT_BACK_CAMERA
                ? "Preparando cámara trasera…" : "Preparando cámara frontal…");
        ListenableFuture<ProcessCameraProvider> cameraFuture =
                ProcessCameraProvider.getInstance(this);
        cameraFuture.addListener(() -> {
            if (requestId != cameraRequestId.get() || isFinishing() || isDestroyed()) return;
            try {
                ProcessCameraProvider provider = cameraFuture.get();
                if (!provider.hasCamera(selector)) {
                    throw new IllegalStateException("La cámara solicitada no está disponible.");
                }
                cameraProvider = provider;

                if (previewView.getWidth() <= 0 || previewView.getHeight() <= 0) {
                    previewView.post(() -> {
                        if (requestId == cameraRequestId.get()) startCamera(selector);
                    });
                    return;
                }
                boundWidth = previewView.getWidth();
                boundHeight = previewView.getHeight();
                boundRotation = previewView.getDisplay() != null
                        ? previewView.getDisplay().getRotation() : android.view.Surface.ROTATION_0;
                Preview preview = new Preview.Builder().setTargetRotation(boundRotation).build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setTargetRotation(boundRotation)
                        .setTargetResolution(new android.util.Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, image -> analyzeFrame(image, requestId));
                ViewPort viewPort = previewView.getViewPort();
                if (viewPort == null) {
                    int rotation = previewView.getDisplay() != null
                            ? previewView.getDisplay().getRotation()
                            : getWindowManager().getDefaultDisplay().getRotation();
                    viewPort = new ViewPort.Builder(
                            new Rational(previewView.getWidth(), previewView.getHeight()), rotation)
                            .setScaleType(ViewPort.FILL_CENTER)
                            .build();
                }
                UseCaseGroup liveVideoGroup = new UseCaseGroup.Builder()
                        .setViewPort(viewPort)
                        .addUseCase(preview)
                        .addUseCase(analysis)
                        .build();

                provider.unbindAll();
                // Preview displays the continuous camera stream; ImageAnalysis feeds
                // the latest available frame into FaceLandmarker in video mode.
                activeCamera = provider.bindToLifecycle(this, selector, liveVideoGroup);

                final Camera boundCamera = activeCamera;
                frontCameraActive = selector == CameraSelector.DEFAULT_FRONT_CAMERA;
                previewView.post(refreshTarget);
                runOnUiThread(() -> {
                    if (requestId != cameraRequestId.get()) return;
                    cameraSwitchButton.setText(frontCameraActive ? "↻  TRASERA" : "↻  FRONTAL");
                    if (selector == CameraSelector.DEFAULT_BACK_CAMERA
                            && boundCamera != null
                            && boundCamera.getCameraInfo().hasFlashUnit()) {
                        flashButton.setText("LED · off");
                        flashButton.setEnabled(true);
                    } else if (selector == CameraSelector.DEFAULT_FRONT_CAMERA) {
                        flashButton.setText(screenFlashActive
                                ? "Luz · on"
                                : "Luz · off");
                        flashButton.setEnabled(true);
                    } else {
                        flashButton.setText("Sin LED");
                        flashButton.setEnabled(false);
                    }
                    statusText.setText(selector == CameraSelector.DEFAULT_FRONT_CAMERA
                            ? "Vídeo en vivo · cámara frontal · seguimiento facial activo. No se graba ni se guardan fotogramas."
                            : "Vídeo en vivo · cámara trasera · seguimiento facial activo. No se graba ni se guardan fotogramas.");
                });
            } catch (Exception error) {
                if (requestId != cameraRequestId.get()) return;
                activeCamera = null;
                String detail = error.getClass().getSimpleName() + ": " + error.getMessage();
                runOnUiThread(() -> {
                    if (requestId != cameraRequestId.get()) return;
                    if (scanMode) {
                        scanMode = false;
                        mainHandler.removeCallbacks(scanProgressMonitor);
                        scanButton.setText("REGISTRAR VISTAS DEL ROSTRO");
                        synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
                    }
                    statusText.setText("No se pudo abrir la cámara: " + detail
                            + ". El registro multivista se detuvo y no guardó esta vista.");
                });
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void switchCamera() {
        relaxation.cancel();mainHandler.removeCallbacks(relaxationTimer);
        if (scanMode) {
            scanMode = false;
            scanStep = 0;
            mainHandler.removeCallbacks(scanProgressMonitor);
            synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
            scanButton.setText("INICIAR ESCANEO MULTIVISTA");
            statusText.setText("Escaneo cancelado. Cambiando cámara…");
        }
        if (screenFlashActive) endScreenFlash();
        if (activeCamera != null && activeCamera.getCameraInfo().hasFlashUnit()) {
            activeCamera.getCameraControl().enableTorch(false);
        }
        startCamera(frontCameraActive
                ? CameraSelector.DEFAULT_BACK_CAMERA
                : CameraSelector.DEFAULT_FRONT_CAMERA);
    }

    private void toggleFlashMode() {
        if (frontCameraActive) {
            if (screenFlashActive) {
                endScreenFlash();
            } else {
                beginScreenFlash();
                flashButton.setText("Luz · on");
                statusText.setText("Luz frontal periférica activada · óvalo central despejado para ver cejas y ojos.");
            }
            return;
        }
        toggleRearTorch();
    }

    private void toggleRearTorch() {
        Camera camera = activeCamera;
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            statusText.setText("El flash LED no está disponible en esta cámara.");
            return;
        }
        Integer torchState = camera.getCameraInfo().getTorchState().getValue();
        boolean enable = torchState == null || torchState != androidx.camera.core.TorchState.ON;
        ListenableFuture<Void> torchOperation = camera.getCameraControl().enableTorch(enable);
        torchOperation.addListener(() -> runOnUiThread(() -> {
            try {
                torchOperation.get();
                if (camera != activeCamera) return;
                Integer currentState = camera.getCameraInfo().getTorchState().getValue();
                boolean on = currentState != null && currentState == androidx.camera.core.TorchState.ON;
                flashButton.setText(on ? "LED · on" : "LED · off");
                statusText.setText(on ? "Iluminación LED trasera activada." : "Iluminación LED trasera desactivada.");
            } catch (Exception error) {
                statusText.setText("No se pudo cambiar el flash LED: " + error.getMessage());
            }
        }), ContextCompat.getMainExecutor(this));
    }

    /**
     * Activates a front-screen fill light with a transparent oval over the brow/eye area.
     * The camera preview remains visible through the oval; this does not capture or save a photo.
     */
    private void beginScreenFlash() {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        previousScreenBrightness = attributes.screenBrightness;
        attributes.screenBrightness = 1.0f;
        getWindow().setAttributes(attributes);
        screenFlashActive = true;
        screenFlashView.setVisibility(View.VISIBLE);
    }

    private void endScreenFlash() {
        screenFlashView.setVisibility(View.GONE);
        if (screenFlashActive) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.screenBrightness = previousScreenBrightness;
            getWindow().setAttributes(attributes);
            screenFlashActive = false;
        }
        if (flashButton != null && frontCameraActive) {
            flashButton.setText("Luz · off");
        }
    }

    private static final int[] DISPLAY_POINTS = {
            70,63,105,66,107,55,65,52,53,46,300,293,334,296,336,285,295,282,283,276,
            133,362,98,327,245,188,465,412,33,263,1,234,454,10,152,168,0,159,145,386,374,468,469,470,471,472,473,474,475,476,477
    };

    private void analyzeFrame(@NonNull ImageProxy image, long request) {
        PreviewTarget target = previewTarget;
        try {
            if (target == null || target.request != request || request != cameraRequestId.get()) return;
            long captured = SystemClock.uptimeMillis();
            int rotation = image.getImageInfo().getRotationDegrees();
            int width = image.getWidth(), height = image.getHeight();
            android.graphics.Rect crop = image.getCropRect();
            float[] matrix = CameraFrameMapping.rawToPreview(image, target.output);
            String info = (target.front ? "Frontal" : "Trasera") + " · " + width + "×" + height
                    + " · " + rotation + "°\nRecorte " + crop.toShortString()
                    + " · visor " + target.width + "×" + target.height;
            if (!BrowCoordinateMapper.matchesViewport(matrix, rotation, target.front,
                    crop.left, crop.top, crop.right, crop.bottom, target.width, target.height)) {
                runOnUiThread(() -> {
                    if (target != previewTarget) return;
                    pauseFrame(target, "Revisando giro y recorte · toca para ver detalles");
                    diagnostic = info + "\nLas esquinas del recorte no coinciden con el visor.";
                    invalidatePreviewOutputTransform();
                    mainHandler.postDelayed(refreshTarget, 150);
                });
                return;
            }

            Bitmap raw = image.toBitmap();
            Bitmap upright = raw;
            try {
                if (raw.getWidth() != width || raw.getHeight() != height) {
                    throw new IllegalStateException("Tamaño inesperado de imagen");
                }
                if (rotation != 0) {
                    Matrix turn = new Matrix();
                    turn.postRotate(rotation);
                    upright = Bitmap.createBitmap(raw, 0, 0, width, height, turn, true);
                }
                MPImage input = new BitmapImageBuilder(upright).build();
                FaceLandmarkerResult result;
                try {
                    // One in-flight frame, on the analysis executor. CameraX drops
                    // intermediate images. The transform cannot outlive its frame.
                    long timestamp = Math.max(captured, lastTimestamp + 1);
                    lastTimestamp = timestamp;
                    result = faceLandmarker.detectForVideo(input, timestamp);
                } finally {
                    input.close();
                }
                if (target != previewTarget) return;
                Map<Integer, PointF> points = new HashMap<>();
                if (result.faceLandmarks().size() == 1) {
                    List<NormalizedLandmark> face = result.faceLandmarks().get(0);
                    // Iris landmarks are optional on older models. Missing iris
                    // suppresses only the limbus guide, not the camera observation.
                    int count=0;
                    for(int index:DISPLAY_POINTS) if(index<face.size()) count++;
                    if(count>0){
                        int[] ids=new int[count];
                        float[] normalized=new float[count*2];
                        int i=0;
                        for(int index:DISPLAY_POINTS){
                            if(index>=face.size())continue;
                            NormalizedLandmark landmark=face.get(index);
                            ids[i]=index;normalized[2*i]=landmark.x();normalized[2*i+1]=landmark.y();i++;
                        }
                        float[] mapped=BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                                normalized,width,height,rotation,matrix);
                        for(i=0;i<count;i++)points.put(ids[i],new PointF(mapped[2*i],mapped[2*i+1]));
                    }
                }
                runOnUiThread(() -> presentFrame(target, captured, info, result, points));
            } finally {
                if (!upright.isRecycled()) upright.recycle();
                if (!raw.isRecycled()) raw.recycle();
            }
        } catch (Exception error) {
            runOnUiThread(() -> pauseFrame(target, "Error de cámara · " + error.getMessage()));
        } finally {
            image.close();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            initializeTracking();
        } else if (requestCode == CAMERA_PERMISSION_REQUEST) {
            statusText.setText("BrowLab necesita permiso de cámara para mostrar el espejo en vivo.");
        }
    }

    @Override
    protected void onDestroy() {
        if (screenFlashActive) endScreenFlash();
        if (cameraProvider != null) cameraProvider.unbindAll();
        mainHandler.removeCallbacks(scanProgressMonitor);
        cameraRequestId.incrementAndGet();
        invalidatePreviewOutputTransform();
        mainHandler.removeCallbacksAndMessages(null);
        if (faceLandmarker != null) cameraExecutor.execute(faceLandmarker::close);
        cameraExecutor.shutdown();
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
