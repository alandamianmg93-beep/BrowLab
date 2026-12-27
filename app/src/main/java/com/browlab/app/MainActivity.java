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
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ViewPort;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.view.TransformExperimental;
import androidx.camera.view.transform.CoordinateTransform;
import androidx.camera.view.transform.ImageProxyTransformFactory;
import androidx.camera.view.transform.OutputTransform;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions;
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
import java.util.concurrent.ConcurrentHashMap;

/** First BrowLab prototype: live face landmarks and preliminary eyebrow perimeter guides. */
@OptIn(markerClass = TransformExperimental.class)
public final class MainActivity extends ComponentActivity {
    private static final int CAMERA_PERMISSION_REQUEST = 4101;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService captureExecutor = Executors.newSingleThreadExecutor();
    private static final int MAX_PENDING_FRAME_TRANSFORMS = 16;
    private static final int[] SCAN_STABILITY_LANDMARKS = {
            1, 10, 33, 55, 63, 70, 105, 133, 152,
            234, 263, 276, 282, 293, 300, 334, 362, 454
    };
    private final AtomicLong lastTimestamp = new AtomicLong(0L);
    private final AtomicLong cameraRequestId = new AtomicLong(0L);
    private final AtomicLong previewTransformVersion = new AtomicLong(0L);
    private final ConcurrentHashMap<Long, FrameTransform> frameTransforms = new ConcurrentHashMap<>();

    private static final class FrameTransform {
        final Matrix matrix;
        final long cameraRequestId;
        final int rawImageWidth;
        final int rawImageHeight;
        final int rotationDegrees;
        final String cropRectSummary;
        final long previewTransformVersion;

        FrameTransform(Matrix matrix, long cameraRequestId,
                       int rawImageWidth, int rawImageHeight, int rotationDegrees,
                       String cropRectSummary, long previewTransformVersion) {
            this.matrix = matrix == null ? null : new Matrix(matrix);
            this.cameraRequestId = cameraRequestId;
            this.rawImageWidth = rawImageWidth;
            this.rawImageHeight = rawImageHeight;
            this.rotationDegrees = rotationDegrees;
            this.cropRectSummary = cropRectSummary;
            this.previewTransformVersion = previewTransformVersion;
        }
    }

    private PreviewView previewView;
    private BrowOverlayView overlayView;
    private TextView statusText;
    private FaceLandmarker faceLandmarker;
    private ProcessCameraProvider cameraProvider;
    private ImageCapture imageCapture;
    private Camera activeCamera;
    private Button flashButton;
    private Button cameraSwitchButton;
    private volatile Bitmap lastBrowCapture;
    private View screenFlashView;
    private Button detailCaptureButton;
    private boolean detailCaptureInProgress = false;
    private float previousScreenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    private boolean screenFlashActive = false;
    private boolean frontCameraActive = true;
    private volatile OutputTransform previewOutputTransform;
    private boolean showContours = true;
    private boolean showPoints = true;
    private volatile List<float[]> latestFaceLandmarks = new ArrayList<>();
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
                if (overlayView != null) overlayView.clearFace();
            }
        });
        previewView.addOnLayoutChangeListener((view, left, top, right, bottom,
                                               oldLeft, oldTop, oldRight, oldBottom) -> {
            if (previewView.getPreviewStreamState().getValue() == PreviewView.StreamState.STREAMING) {
                refreshPreviewOutputTransform();
            }
        });
        root.addView(previewView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlayView = new BrowOverlayView(this);
        root.addView(overlayView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(14), dp(18), dp(12));
        header.setBackground(panelBackground(0xD90A1420, 0x5539D9E8, 24));
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("BROWLAB");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setLetterSpacing(0.18f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        brand.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("FACIAL DESIGN STUDIO");
        subtitle.setTextColor(0xFF83A7B8);
        subtitle.setTextSize(9);
        subtitle.setLetterSpacing(0.16f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(2);
        brand.addView(subtitle, subtitleParams);
        header.addView(brand, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        cameraSwitchButton = makeButton("↻  CAMBIAR");
        cameraSwitchButton.setTextSize(12);
        cameraSwitchButton.setOnClickListener(v -> switchCamera());
        header.addView(cameraSwitchButton, new LinearLayout.LayoutParams(dp(116), dp(44)));

        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP);
        headerParams.setMargins(dp(12), dp(10), dp(12), 0);
        root.addView(header, headerParams);

        LinearLayout bottomPanel = new LinearLayout(this);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setPadding(dp(16), dp(16), dp(16), dp(14));
        bottomPanel.setBackground(panelBackground(0xF20A1420, 0x4437D7E8, 28));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionLabel = new TextView(this);
        sectionLabel.setText("ANÁLISIS EN TIEMPO REAL");
        sectionLabel.setTextColor(0xFF65E5EE);
        sectionLabel.setTextSize(10);
        sectionLabel.setLetterSpacing(0.12f);
        sectionLabel.setTypeface(null, android.graphics.Typeface.BOLD);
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
        statusParams.setMargins(dp(14), dp(78), dp(14), 0);
        root.addView(statusText, statusParams);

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

        LinearLayout toolsRow = new LinearLayout(this);
        toolsRow.setOrientation(LinearLayout.HORIZONTAL);
        toolsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams toolsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46));
        toolsParams.topMargin = dp(9);
        bottomPanel.addView(toolsRow, toolsParams);

        flashButton = makeButton("FLASH");
        flashButton.setOnClickListener(v -> toggleFlashMode());
        toolsRow.addView(flashButton, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        // The live viewer is a continuous video-analysis surface, not a photo mode.
        // Still-photo capture belongs only to the dedicated photo-intake flow.
        detailCaptureButton = makeButton("CAPTURAR DETALLE");
        detailCaptureButton.setVisibility(View.GONE);
        detailCaptureButton.setEnabled(false);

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

        Button pointsButton = makeButton("PUNTOS  ON");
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
            boolean deleted = FacialProfileStore.delete(this);
            statusText.setText(deleted ? "Perfil facial eliminado de este dispositivo."
                    : "No se pudo eliminar el perfil facial.");
        });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        deleteParams.leftMargin = dp(8);
        editRow.addView(deleteProfileButton, deleteParams);

        Button diagnosticsButton = makeButton("PRUEBA DE FUNCIONAMIENTO");
        diagnosticsButton.setTextSize(11);
        LinearLayout.LayoutParams diagnosticsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        diagnosticsParams.topMargin = dp(8);
        bottomPanel.addView(diagnosticsButton, diagnosticsParams);
        diagnosticsButton.setOnClickListener(v ->
                startActivity(new Intent(this, DiagnosticsActivity.class)));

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
                {0xFF8C9EFF, 0xFFE8EAFF}
        };
        final String[] paletteNames = {"CIAN", "MAGENTA", "DORADO", "VIOLETA"};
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
        thicknessSeek.setMax(50);
        thicknessSeek.setProgress(14);
        thicknessSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF55E8F2));
        thicknessSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF55E8F2));
        precisionRow.addView(thicknessSeek, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        thicknessSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                overlayView.setStrokeWidthDp(1f + progress * 0.1f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        Button resetGuidesButton = makeButton("REINICIAR");
        resetGuidesButton.setTextSize(9);
        precisionRow.addView(resetGuidesButton, new LinearLayout.LayoutParams(dp(86),
                LinearLayout.LayoutParams.MATCH_PARENT));
        resetGuidesButton.setOnClickListener(v -> {
            overlayView.resetAdjustments();
            statusText.setText("Ajustes de puntos restablecidos a la malla facial detectada.");
        });

        TextView note = new TextView(this);
        note.setText("Arrastra cada punto para ajustar cada ceja por separado. Inicio, arco y cola son guías anatómicas preliminares; todavía no detectamos vello individual.");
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
                FrameLayout.LayoutParams.MATCH_PARENT, panelMaxHeight, Gravity.BOTTOM);
        bottomParams.setMargins(dp(10), dp(8), dp(10), dp(62));
        controlsScroll.setVisibility(View.GONE);
        controlsPanel = controlsScroll;
        root.addView(controlsScroll, bottomParams);

        controlsToggleButton = makeButton("CONTROLES  +");
        controlsToggleButton.setTextSize(11);
        controlsToggleButton.setBackground(panelBackground(0xE610202D, 0xAA39D9E8, 18));
        controlsToggleButton.setOnClickListener(v ->
                setControlsExpanded(controlsPanel.getVisibility() != View.VISIBLE));
        FrameLayout.LayoutParams toggleParams = new FrameLayout.LayoutParams(
                dp(156), dp(46), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        toggleParams.setMargins(0, 0, 0, dp(10));
        root.addView(controlsToggleButton, toggleParams);

        // Keep the primary image-analysis workflow visible without opening controls.
        primaryAnalysisButton = makeButton("NUEVO ANÁLISIS · FOTOS / VÍDEO");
        primaryAnalysisButton.setTextSize(12);
        primaryAnalysisButton.setTypeface(null, android.graphics.Typeface.BOLD);
        primaryAnalysisButton.setTextColor(Color.rgb(4, 17, 25));
        primaryAnalysisButton.setBackground(panelBackground(0xFF55E4E8, 0xFF55E4E8, 18));
        FrameLayout.LayoutParams primaryAnalysisParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(48), Gravity.BOTTOM);
        primaryAnalysisParams.setMargins(dp(14), 0, dp(14), dp(62));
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

                float ovalWidth = width * 0.90f;
                float ovalHeight = height * 0.27f;
                float centerX = width * 0.5f;
                float centerY = height * 0.405f;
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
        screenFlashView.setClickable(true);
        screenFlashView.setOnClickListener(v -> endScreenFlash());
        root.addView(screenFlashView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private void setControlsExpanded(boolean expanded) {
        if (controlsPanel == null || controlsToggleButton == null) return;
        controlsPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        controlsToggleButton.setText(expanded ? "OCULTAR  -" : "CONTROLES  +");
        if (primaryAnalysisButton != null) {
            primaryAnalysisButton.setVisibility(expanded ? View.GONE : View.VISIBLE);
        }
    }

    private void refreshPreviewOutputTransform() {
        OutputTransform transform = previewView.getOutputTransform();
        previewOutputTransform = transform;
        previewTransformVersion.incrementAndGet();
    }

    private void invalidatePreviewOutputTransform() {
        previewOutputTransform = null;
        previewTransformVersion.incrementAndGet();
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
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumFaces(1)
                    .setMinFaceDetectionConfidence(0.55f)
                    .setMinFacePresenceConfidence(0.55f)
                    .setMinTrackingConfidence(0.55f)
                    .setOutputFaceBlendshapes(false)
                    .setOutputFacialTransformationMatrixes(true)
                    .setResultListener(this::onLandmarkerResult)
                    .setErrorListener(error -> runOnUiThread(() ->
                            statusText.setText("Error de seguimiento: " + error.getMessage())))
                    .build();

            faceLandmarker = FaceLandmarker.createFromOptions(this, options);
            startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
        } catch (Exception error) {
            statusText.setText("No se pudo iniciar el modelo: " + error.getMessage());
        }
    }

    private void onLandmarkerResult(FaceLandmarkerResult result, MPImage input) {
        try {
            FrameTransform frameTransform = frameTransforms.remove(result.timestampMs());
            // Results can arrive after a camera switch. Never draw a result from the
            // previous camera session over the new preview.
            if (frameTransform == null
                    || frameTransform.cameraRequestId != cameraRequestId.get()) {
                return;
            }

            List<List<NormalizedLandmark>> faces = result.faceLandmarks();
            List<float[]> facialMatrices = result.facialTransformationMatrixes()
                    .orElse(new ArrayList<>());
            float[] poseMatrix = facialMatrices.isEmpty() ? null : facialMatrices.get(0);
            latestFacePoseMatrix = FacialPoseMatrix.copyIfValid(poseMatrix);
            if (faces == null || faces.isEmpty()) {
                latestFacePoseMatrix = null;
                runOnUiThread(() -> {
                    if (frameTransform.cameraRequestId != cameraRequestId.get()
                            || frameTransform.previewTransformVersion != previewTransformVersion.get()) return;
                    overlayView.clearFace();
                    latestFaceLandmarks = new ArrayList<>();
                    synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
                    statusText.setText(scanMode
                            ? "Busca tu rostro en la cámara trasera."
                            : "Centra el rostro y mira hacia la cámara");
                });
                return;
            }

            List<NormalizedLandmark> face = faces.get(0);
            List<float[]> snapshot = new ArrayList<>(face.size());
            for (NormalizedLandmark landmark : face) {
                snapshot.add(new float[]{landmark.x(), landmark.y(), landmark.z()});
            }
            latestFaceLandmarks = snapshot;
            synchronized (recentLandmarkFrames) {
                recentLandmarkFrames.addLast(snapshot);
                while (recentLandmarkFrames.size() > 8) recentLandmarkFrames.removeFirst();
            }

            // PreviewView can refresh its output transform during layout. Do not
            // discard valid MediaPipe results: the scanner needs them to build its
            // temporal-stability window. Only suppress overlay drawing for stale maps.
            if (frameTransform.previewTransformVersion != previewTransformVersion.get()
                    || frameTransform.matrix == null) {
                runOnUiThread(() -> {
                    if (frameTransform.cameraRequestId == cameraRequestId.get()) {
                        if (!scanMode) {
                            overlayView.clearFace();
                            statusText.setText("Preparando la alineación de cámara…");
                        } else {
                            statusText.setText("Rostro detectado · estabilizando captura…");
                        }
                    }
                });
                return;
            }

            int[] required = {
                    70, 63, 105, 66, 107, 55, 65, 52, 53, 46,
                    300, 293, 334, 296, 336, 285, 295, 282, 283, 276,
                    133, 362, 98, 327, 33, 263, 1, 234, 454, 10, 152
            };
            float[] normalizedCoordinates = new float[required.length * 2];
            for (int i = 0; i < required.length; i++) {
                int index = required[i];
                if (index < 0 || index >= face.size()) {
                    throw new IllegalStateException("Falta el landmark facial " + index);
                }
                NormalizedLandmark landmark = face.get(index);
                normalizedCoordinates[i * 2] = landmark.x();
                normalizedCoordinates[i * 2 + 1] = landmark.y();
            }

            float[] matrixValues = new float[9];
            frameTransform.matrix.getValues(matrixValues);
            float[] previewCoordinates = BrowCoordinateMapper.mapUprightNormalizedPointsToPreview(
                    normalizedCoordinates,
                    frameTransform.rawImageWidth,
                    frameTransform.rawImageHeight,
                    frameTransform.rotationDegrees,
                    matrixValues);

            Map<Integer, PointF> points = new HashMap<>();
            for (int i = 0; i < required.length; i++) {
                points.put(required[i], new PointF(
                        previewCoordinates[i * 2], previewCoordinates[i * 2 + 1]));
            }

            String alignmentRejection = previewAnchorRejectionReason(points);
            if (alignmentRejection != null) {
                String diagnostic = buildAlignmentDiagnostic(
                        alignmentRejection, points, frameTransform, matrixValues);
                long diagnosticNow = SystemClock.uptimeMillis();
                if (diagnosticNow - lastAlignmentDiagnosticLogMs > 1200L) {
                    lastAlignmentDiagnosticLogMs = diagnosticNow;
                    android.util.Log.w("BrowLabAlignment", diagnostic);
                }
                runOnUiThread(() -> {
                    if (frameTransform.cameraRequestId != cameraRequestId.get()
                            || frameTransform.previewTransformVersion != previewTransformVersion.get()) return;
                    overlayView.clearFace();
                    if (!scanMode) {
                        statusText.setText("Guías pausadas: " + alignmentRejection
                                + " · no depiles siguiendo una guía hasta recuperar la alineación.");
                    }
                });
                return;
            }

            runOnUiThread(() -> {
                if (frameTransform.cameraRequestId != cameraRequestId.get()
                        || frameTransform.previewTransformVersion != previewTransformVersion.get()) return;
                overlayView.setFaceMappedToPreview(points);
                if (!scanMode) statusText.setText(
                        "Rostro detectado · referencias preliminares; vello aún no segmentado");
            });
        } finally {
            input.close();
        }
    }

    /**
     * Rejects an overlay frame when essential facial anchors map outside the
     * visible preview or the nose/cheek topology is implausible. Scan landmarks
     * remain available in detector coordinates; only the screen overlay is hidden.
     */
    private long lastAlignmentDiagnosticLogMs = 0L;

    /**
     * Returns the precise reason an overlay frame was rejected. The checks are
     * intentionally conservative: this method never repairs coordinates or
     * relaxes the safety gate; it only makes the failure diagnosable.
     */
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

    private String buildAlignmentDiagnostic(String reason, Map<Integer, PointF> points,
                                            FrameTransform frame, float[] matrixValues) {
        PointF nose = points.get(1);
        PointF cheekA = points.get(234);
        PointF cheekB = points.get(454);
        String noseText = nose == null ? "missing"
                : String.format(java.util.Locale.US, "%.1f,%.1f", nose.x, nose.y);
        String cheekAText = cheekA == null ? "missing"
                : String.format(java.util.Locale.US, "%.1f,%.1f", cheekA.x, cheekA.y);
        String cheekBText = cheekB == null ? "missing"
                : String.format(java.util.Locale.US, "%.1f,%.1f", cheekB.x, cheekB.y);
        return "reason=" + reason
                + " camera=" + (frontCameraActive ? "front" : "back")
                + " raw=" + frame.rawImageWidth + "x" + frame.rawImageHeight
                + " rotation=" + frame.rotationDegrees
                + " crop=" + frame.cropRectSummary
                + " preview=" + previewView.getWidth() + "x" + previewView.getHeight()
                + " nose=" + noseText
                + " cheek234=" + cheekAText
                + " cheek454=" + cheekBText
                + " matrix=" + java.util.Arrays.toString(matrixValues);
    }

    private void beginFacialScan() {
        mainHandler.removeCallbacks(scanProgressMonitor);
        scanMode = true;
        scanStep = 0;
        lastAutomaticScanAttemptMs = 0L;
        synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
        frontalNoseOffset = Double.NaN;
        firstTurnDelta = Double.NaN;
        scanViews = new JSONObject();
        scanPoseMatrices = new JSONObject();
        latestFaceLandmarks = new ArrayList<>();
        latestFacePoseMatrix = null;
        scanButton.setText("GUARDAR VISTA FRONTAL · MANUAL");
        detailCaptureButton.setEnabled(false);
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
            latestFaceLandmarks = new ArrayList<>();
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

        List<float[]> averaged = new ArrayList<>(pointCount);
        for (int pointIndex = 0; pointIndex < pointCount; pointIndex++) {
            double x = 0d, y = 0d, z = 0d;
            for (List<float[]> frame : frames) {
                float[] point = frame.get(pointIndex);
                x += point[0];
                y += point[1];
                z += point[2];
            }
            averaged.add(new float[]{
                    (float) (x / frames.size()),
                    (float) (y / frames.size()),
                    (float) (z / frames.size())
            });
        }
        return averaged;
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
            detailCaptureButton.setEnabled(false);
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
        detailCaptureButton.setEnabled(false);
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
        overlayView.clearFace();
        invalidatePreviewOutputTransform();
        frameTransforms.clear();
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

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setTargetResolution(new android.util.Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor,
                        imageProxy -> analyzeFrame(imageProxy, requestId));
                // Live mode intentionally binds no ImageCapture use case.
                // CameraX streams frames continuously to MediaPipe through ImageAnalysis.
                imageCapture = null;

                if (previewView.getWidth() <= 0 || previewView.getHeight() <= 0) {
                    previewView.post(() -> {
                        if (requestId == cameraRequestId.get()) startCamera(selector);
                    });
                    return;
                }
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
                // every latest frame to FaceLandmarker LIVE_STREAM. No photo use case.
                activeCamera = provider.bindToLifecycle(this, selector, liveVideoGroup);

                final Camera boundCamera = activeCamera;
                frontCameraActive = selector == CameraSelector.DEFAULT_FRONT_CAMERA;
                runOnUiThread(() -> {
                    if (requestId != cameraRequestId.get()) return;
                    cameraSwitchButton.setText(frontCameraActive ? "↻  TRASERA" : "↻  FRONTAL");
                    if (selector == CameraSelector.DEFAULT_BACK_CAMERA
                            && boundCamera != null
                            && boundCamera.getCameraInfo().hasFlashUnit()) {
                        flashButton.setText("FLASH LED TRASERO: APAGADO");
                        flashButton.setEnabled(true);
                    } else if (selector == CameraSelector.DEFAULT_FRONT_CAMERA) {
                        flashButton.setText(screenFlashActive
                                ? "FLASH FRONTAL: ACTIVO · TOCA PARA APAGAR"
                                : "FLASH FRONTAL: PANTALLA");
                        flashButton.setEnabled(true);
                    } else {
                        flashButton.setText("FLASH NO DISPONIBLE");
                        flashButton.setEnabled(false);
                    }
                    detailCaptureButton.setEnabled(false);
                    statusText.setText(selector == CameraSelector.DEFAULT_FRONT_CAMERA
                            ? "Vídeo en vivo · cámara frontal · seguimiento facial activo. No se graba ni se guardan fotogramas."
                            : "Vídeo en vivo · cámara trasera · seguimiento facial activo. No se graba ni se guardan fotogramas.");
                });
            } catch (Exception error) {
                if (requestId != cameraRequestId.get()) return;
                imageCapture = null;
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
                flashButton.setText("LUZ FRONTAL: ÓVALO ACTIVO · TOCA PARA APAGAR");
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
                Integer currentState = camera.getCameraInfo().getTorchState().getValue();
                boolean on = currentState != null && currentState == androidx.camera.core.TorchState.ON;
                flashButton.setText(on ? "FLASH LED TRASERO: ENCENDIDO" : "FLASH LED TRASERO: APAGADO");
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
            flashButton.setText("FLASH FRONTAL: PANTALLA");
        }
    }

    private void captureBrowDetail() {
        if (scanMode || detailCaptureInProgress) return;
        ImageCapture capture = imageCapture;
        if (capture == null) {
            statusText.setText("La cámara todavía se está preparando. Inténtalo de nuevo.");
            return;
        }

        detailCaptureInProgress = true;
        detailCaptureButton.setEnabled(false);
        statusText.setText("Preparando iluminación frontal…");
        beginScreenFlash();
        screenFlashView.postDelayed(() -> capture.takePicture(captureExecutor,
                new ImageCapture.OnImageCapturedCallback() {
                    @Override
                    public void onCaptureSuccess(@NonNull ImageProxy image) {
                        Bitmap source = null;
                        Bitmap upright = null;
                        try {
                            source = image.toBitmap();
                            int rotation = image.getImageInfo().getRotationDegrees();
                            if (rotation == 0) {
                                upright = source;
                            } else {
                                Matrix matrix = new Matrix();
                                matrix.postRotate(rotation);
                                upright = Bitmap.createBitmap(source, 0, 0,
                                        source.getWidth(), source.getHeight(), matrix, true);
                                if (upright != source) source.recycle();
                            }
                            Bitmap captured = upright;
                            runOnUiThread(() -> {
                                Bitmap previous = lastBrowCapture;
                                lastBrowCapture = captured;
                                if (previous != null && previous != captured && !previous.isRecycled()) {
                                    previous.recycle();
                                }
                                screenFlashView.setVisibility(View.GONE);
                                detailCaptureInProgress = false;
                                detailCaptureButton.setEnabled(true);
                                statusText.setText("Detalle capturado en memoria (" + captured.getWidth()
                                        + " × " + captured.getHeight()
                                        + "). No se guardó ninguna foto. El análisis de pelo real sigue pendiente.");
                            });
                        } catch (Exception error) {
                            if (upright != null && upright != source && !upright.isRecycled()) upright.recycle();
                            runOnUiThread(() -> {
                                screenFlashView.setVisibility(View.GONE);
                                detailCaptureInProgress = false;
                                detailCaptureButton.setEnabled(true);
                                statusText.setText("No se pudo procesar la captura: " + error.getMessage());
                            });
                        } finally {
                            image.close();
                        }
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException error) {
                        runOnUiThread(() -> {
                            screenFlashView.setVisibility(View.GONE);
                            detailCaptureInProgress = false;
                            detailCaptureButton.setEnabled(true);
                            statusText.setText("Falló la captura frontal: " + error.getMessage());
                        });
                    }
                }), 120L);
    }

    private void analyzeFrame(@NonNull ImageProxy imageProxy, long frameCameraRequestId) {
        try {
            FaceLandmarker landmarker = faceLandmarker;
            if (landmarker == null || frameCameraRequestId != cameraRequestId.get()) return;

            int rotation = imageProxy.getImageInfo().getRotationDegrees();
            long framePreviewTransformVersion = previewTransformVersion.get();
            OutputTransform targetTransform = previewOutputTransform;
            if (framePreviewTransformVersion != previewTransformVersion.get()) {
                targetTransform = null;
            }

            Matrix frameToPreview = null;
            try {
                ImageProxyTransformFactory transformFactory = new ImageProxyTransformFactory();
                // The detector bitmap is converted from the complete ImageProxy buffer.
                // We therefore map full-buffer coordinates (not crop-local coordinates),
                // while CameraX applies the ImageProxy rotation in this transform.
                transformFactory.setUsingCropRect(false);
                transformFactory.setUsingRotationDegrees(true);
                OutputTransform sourceTransform = transformFactory.getOutputTransform(imageProxy);
                if (targetTransform != null) {
                    Matrix mapping = new Matrix();
                    new CoordinateTransform(sourceTransform, targetTransform).transform(mapping);
                    frameToPreview = mapping;
                }
            } catch (Exception ignored) {
                // A missing transform is represented explicitly for this frame. We
                // don't fall back to an unverified manual crop/mirror calculation.
                frameToPreview = null;
            }

            Bitmap sourceBitmap = imageProxy.toBitmap();
            Bitmap uprightBitmap = sourceBitmap;
            if (rotation != 0) {
                Matrix rotationMatrix = new Matrix();
                rotationMatrix.postRotate(rotation);
                uprightBitmap = Bitmap.createBitmap(sourceBitmap, 0, 0,
                        sourceBitmap.getWidth(), sourceBitmap.getHeight(), rotationMatrix, true);
                if (uprightBitmap != sourceBitmap) sourceBitmap.recycle();
            }

            // The detector receives this exact upright frame. The CameraX transform
            // captured above belongs to this frame and is paired by MediaPipe timestamp.
            MPImage mpImage = new BitmapImageBuilder(uprightBitmap).build();
            ImageProcessingOptions imageOptions = ImageProcessingOptions.builder().build();

            long now = SystemClock.uptimeMillis();
            long timestamp = lastTimestamp.updateAndGet(previous -> Math.max(now, previous + 1));
            frameTransforms.put(timestamp, new FrameTransform(
                    frameToPreview,
                    frameCameraRequestId,
                    imageProxy.getWidth(),
                    imageProxy.getHeight(),
                    rotation,
                    imageProxy.getCropRect().toShortString(),
                    framePreviewTransformVersion));
            trimOldFrameTransforms();
            try {
                landmarker.detectAsync(mpImage, imageOptions, timestamp);
            } catch (Exception detectionError) {
                frameTransforms.remove(timestamp);
                mpImage.close();
                throw detectionError;
            }
        } catch (Exception error) {
            runOnUiThread(() -> statusText.setText("Analizando cámara: " + error.getMessage()));
        } finally {
            imageProxy.close();
        }
    }

    private void trimOldFrameTransforms() {
        while (frameTransforms.size() > MAX_PENDING_FRAME_TRANSFORMS) {
            Long oldestTimestamp = null;
            for (Long timestamp : frameTransforms.keySet()) {
                if (oldestTimestamp == null || timestamp < oldestTimestamp) {
                    oldestTimestamp = timestamp;
                }
            }
            if (oldestTimestamp == null) return;
            frameTransforms.remove(oldestTimestamp);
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
        frameTransforms.clear();
        if (faceLandmarker != null) faceLandmarker.close();
        Bitmap capture = lastBrowCapture;
        if (capture != null && !capture.isRecycled()) capture.recycle();
        cameraExecutor.shutdown();
        captureExecutor.shutdown();
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
