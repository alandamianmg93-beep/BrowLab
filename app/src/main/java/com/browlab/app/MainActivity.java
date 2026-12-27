package com.browlab.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PointF;
import android.util.Rational;
import android.graphics.Matrix;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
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

/** First BrowLab prototype: live face landmarks and preliminary eyebrow perimeter guides. */
@OptIn(markerClass = TransformExperimental.class)
public final class MainActivity extends ComponentActivity {
    private static final int CAMERA_PERMISSION_REQUEST = 4101;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService captureExecutor = Executors.newSingleThreadExecutor();
    private final AtomicLong lastTimestamp = new AtomicLong(0L);
    private final AtomicLong cameraRequestId = new AtomicLong(0L);

    private PreviewView previewView;
    private BrowOverlayView overlayView;
    private TextView statusText;
    private FaceLandmarker faceLandmarker;
    private ProcessCameraProvider cameraProvider;
    private ImageCapture imageCapture;
    private Camera activeCamera;
    private Button flashButton;
    private volatile Bitmap lastBrowCapture;
    private View screenFlashView;
    private Button detailCaptureButton;
    private boolean detailCaptureInProgress = false;
    private float previousScreenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
    private boolean screenFlashActive = false;
    private boolean frontCameraActive = true;
    private volatile int frameWidth = 640;
    private volatile int frameHeight = 480;
    private volatile int frameRawWidth = 640;
    private volatile int frameRawHeight = 480;
    private volatile int frameRotation = 0;
    private volatile Matrix analysisToPreviewMatrix;
    private volatile OutputTransform previewOutputTransform;
    private boolean showContours = true;
    private boolean showPoints = true;
    private volatile List<float[]> latestFaceLandmarks = new ArrayList<>();
    private final ArrayDeque<List<float[]>> recentLandmarkFrames = new ArrayDeque<>();
    private boolean scanMode = false;
    private int scanStep = 0;
    private double frontalNoseOffset = Double.NaN;
    private double firstTurnDelta = Double.NaN;
    private JSONObject scanViews = new JSONObject();
    private Button scanButton;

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
        root.setBackgroundColor(Color.rgb(8, 11, 16));

        previewView = new PreviewView(this);
        previewView.setScaleType(PreviewView.ScaleType.FILL_CENTER);
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        previewView.getPreviewStreamState().observe(this, state -> {
            if (state == PreviewView.StreamState.STREAMING) {
                previewOutputTransform = previewView.getOutputTransform();
            } else {
                previewOutputTransform = null;
            }
        });
        previewView.addOnLayoutChangeListener((view, left, top, right, bottom,
                                               oldLeft, oldTop, oldRight, oldBottom) -> {
            if (previewView.getPreviewStreamState().getValue() == PreviewView.StreamState.STREAMING) {
                previewOutputTransform = previewView.getOutputTransform();
            }
        });
        root.addView(previewView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlayView = new BrowOverlayView(this);
        root.addView(overlayView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(14), dp(18), dp(12));
        header.setBackgroundColor(0xA9080B10);
        TextView title = new TextView(this);
        title.setText("BROWLAB");
        title.setTextColor(Color.WHITE);
        title.setTextSize(21);
        title.setLetterSpacing(0.12f);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title);

        statusText = new TextView(this);
        statusText.setText("Preparando cámara y análisis facial…");
        statusText.setTextColor(0xFFE0E7EF);
        statusText.setTextSize(12);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(3);
        header.addView(statusText, statusParams);
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP);
        root.addView(header, headerParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(14), dp(12), dp(14), dp(12));
        controls.setBackgroundColor(0xE60B111A);

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        Button contourButton = makeButton("CONTORNO: SÍ");
        Button pointsButton = makeButton("PUNTOS: SÍ");
        buttonRow.addView(contourButton, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams pointParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        pointParams.leftMargin = dp(8);
        buttonRow.addView(pointsButton, pointParams);
        controls.addView(buttonRow);

        LinearLayout scanRow = new LinearLayout(this);
        scanRow.setOrientation(LinearLayout.HORIZONTAL);
        scanButton = makeButton("ESCANEAR PERFIL");
        Button deleteProfileButton = makeButton("BORRAR PERFIL");
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        scanParams.topMargin = dp(8);
        scanRow.addView(scanButton, scanParams);
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        deleteParams.leftMargin = dp(8);
        deleteParams.topMargin = dp(8);
        scanRow.addView(deleteProfileButton, deleteParams);
        controls.addView(scanRow);

        detailCaptureButton = makeButton("CAPTURAR DETALLE DE CEJAS · FLASH");
        detailCaptureButton.setEnabled(false);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        detailParams.topMargin = dp(8);
        controls.addView(detailCaptureButton, detailParams);
        detailCaptureButton.setOnClickListener(v -> captureBrowDetail());

        flashButton = makeButton("FLASH TRASERO: APAGADO");
        LinearLayout.LayoutParams flashParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        flashParams.topMargin = dp(6);
        controls.addView(flashButton, flashParams);
        flashButton.setOnClickListener(v -> toggleFlashMode());

        scanButton.setOnClickListener(v -> {
            if (!scanMode) {
                beginFacialScan();
            } else {
                captureScanView();
            }
        });
        deleteProfileButton.setOnClickListener(v -> {
            boolean deleted = FacialProfileStore.delete(this);
            statusText.setText(deleted ? "Perfil facial eliminado del teléfono."
                    : "No se pudo eliminar el perfil facial.");
        });

        contourButton.setOnClickListener(v -> {
            showContours = !showContours;
            contourButton.setText(showContours ? "CONTORNO: SÍ" : "CONTORNO: NO");
            overlayView.setShowContours(showContours);
        });
        pointsButton.setOnClickListener(v -> {
            showPoints = !showPoints;
            pointsButton.setText(showPoints ? "PUNTOS: SÍ" : "PUNTOS: NO");
            overlayView.setShowPoints(showPoints);
        });

        TextView thicknessLabel = new TextView(this);
        thicknessLabel.setText("Grosor de las guías");
        thicknessLabel.setTextColor(0xFFD7E0E9);
        thicknessLabel.setTextSize(12);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(8);
        controls.addView(thicknessLabel, labelParams);
        SeekBar thickness = new SeekBar(this);
        thickness.setMax(30);
        thickness.setProgress(8);
        thickness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                overlayView.setStrokeWidthDp(0.65f + (progress / 10f));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        controls.addView(thickness, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32)));

        TextView caution = new TextView(this);
        caution.setText("GUÍA ANATÓMICA PRELIMINAR · No depiles siguiendo estas líneas todavía.");
        caution.setTextColor(0xFFFFD28A);
        caution.setTextSize(11);
        caution.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams cautionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cautionParams.topMargin = dp(4);
        controls.addView(caution, cautionParams);

        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        root.addView(controls, controlsParams);

        screenFlashView = new View(this);
        screenFlashView.setBackgroundColor(Color.WHITE);
        endScreenFlash();
        screenFlashView.setClickable(true);
        screenFlashView.setOnClickListener(v -> endScreenFlash());
        root.addView(screenFlashView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(11);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF18313B));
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
                    .setOutputFacialTransformationMatrixes(false)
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
            List<List<NormalizedLandmark>> faces = result.faceLandmarks();
            if (faces == null || faces.isEmpty()) {
                runOnUiThread(() -> {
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
            Map<Integer, PointF> points = new HashMap<>();
            int width = frameWidth;
            int height = frameHeight;
            int rawWidth = frameRawWidth;
            int rawHeight = frameRawHeight;
            int rotationDegrees = frameRotation;
            Matrix transform = analysisToPreviewMatrix;
            if (transform != null) transform = new Matrix(transform);
            int[] required = {
                    70, 63, 105, 66, 107, 55, 65, 52, 53, 46,
                    300, 293, 334, 296, 336, 285, 295, 282, 283, 276
            };
            for (int index : required) {
                if (index >= 0 && index < face.size()) {
                    NormalizedLandmark landmark = face.get(index);
                    float normalizedX = landmark.x();
                    float normalizedY = landmark.y();
                    float rawX = normalizedX;
                    float rawY = normalizedY;
                    if (rotationDegrees == 90) {
                        rawX = normalizedY;
                        rawY = 1f - normalizedX;
                    } else if (rotationDegrees == 180) {
                        rawX = 1f - normalizedX;
                        rawY = 1f - normalizedY;
                    } else if (rotationDegrees == 270) {
                        rawX = 1f - normalizedY;
                        rawY = normalizedX;
                    }
                    float[] coordinate = {rawX * rawWidth, rawY * rawHeight};
                    if (transform != null) transform.mapPoints(coordinate);
                    points.put(index, new PointF(coordinate[0], coordinate[1]));
                }
            }

            runOnUiThread(() -> {
                overlayView.setFaceMappedToPreview(points);
                if (!scanMode) statusText.setText("Rostro detectado · Guías faciales en tiempo real");
            });
        } finally {
            input.close();
        }
    }

    private void beginFacialScan() {
        scanMode = true;
        scanStep = 0;
        synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }
        frontalNoseOffset = Double.NaN;
        firstTurnDelta = Double.NaN;
        scanViews = new JSONObject();
        latestFaceLandmarks = new ArrayList<>();
        scanButton.setText("CAPTURAR: ROSTRO FRONTAL");
        detailCaptureButton.setEnabled(false);
        statusText.setText("Escaneo 1/3 · Usa la cámara trasera y mira de frente.");
        startCamera(CameraSelector.DEFAULT_BACK_CAMERA);
    }

    private void captureScanView() {
        List<float[]> face = stableLandmarkSnapshot();
        if (face == null || face.size() < 455) {
            statusText.setText("Estoy analizando el vídeo en vivo. Mantén la cabeza quieta un instante y vuelve a capturar.");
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
            scanViews.put(names[scanStep], points);
            scanStep++;
            latestFaceLandmarks = new ArrayList<>();
            synchronized (recentLandmarkFrames) { recentLandmarkFrames.clear(); }

            if (scanStep == 1) {
                scanButton.setText("CAPTURAR: GIRO A UN LADO");
                statusText.setText("Vista frontal guardada. Gira la cabeza aproximadamente 45° hacia un lado.");
            } else if (scanStep == 2) {
                scanButton.setText("CAPTURAR: LADO CONTRARIO");
                statusText.setText("Primer giro validado. Ahora gira aproximadamente 45° hacia el lado contrario.");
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
        if (standardDeviation > 0.025d) return null;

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
            scanButton.setText("ESCANEAR PERFIL");
            detailCaptureButton.setEnabled(true);
            startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
            return;
        }
        double faceWidth = distance2d(front.getJSONArray(234), front.getJSONArray(454));
        double faceHeight = distance2d(front.getJSONArray(10), front.getJSONArray(152));
        measurements.put("faceWidthNormalized", faceWidth);
        measurements.put("faceHeightNormalized", faceHeight);
        measurements.put("faceHeightWidthRatio", faceWidth > 0d ? faceHeight / faceWidth : 0d);
        measurements.put("frontalNoseOffsetMagnitude", Math.abs(frontalNoseOffset));
        measurements.put("turnAOffsetDeltaMagnitude", Math.abs(firstTurnDelta));

        JSONObject profile = new JSONObject();
        profile.put("views", scanViews);
        profile.put("measurements", measurements);
        boolean saved = FacialProfileStore.save(this, profile);
        scanMode = false;
        scanButton.setText("ESCANEAR PERFIL");
        detailCaptureButton.setEnabled(false);
        startCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
        statusText.setText(saved
                ? "Perfil geométrico guardado en este teléfono. Las imágenes no se almacenaron."
                : "No se pudo guardar el perfil. Repite el escaneo con el rostro bien iluminado.");
    }

    private double distance2d(JSONArray first, JSONArray second) throws JSONException {
        return Math.hypot(first.getDouble(0) - second.getDouble(0),
                first.getDouble(1) - second.getDouble(1));
    }

    private void startCamera(CameraSelector selector) {
        if (screenFlashActive) endScreenFlash();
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
                analysis.setAnalyzer(cameraExecutor, this::analyzeFrame);
                ImageCapture stillCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();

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
                UseCaseGroup fullGroup = new UseCaseGroup.Builder()
                        .setViewPort(viewPort)
                        .addUseCase(preview)
                        .addUseCase(analysis)
                        .addUseCase(stillCapture)
                        .build();

                provider.unbindAll();
                try {
                    // Do not request preview stabilization: it narrows the camera's
                    // supported stream combinations on several multi-camera devices.
                    activeCamera = provider.bindToLifecycle(this, selector, fullGroup);
                    imageCapture = stillCapture;
                } catch (IllegalArgumentException unsupportedThreeStreams) {
                    // Keep the essential live analyzer + preview working. Detail-photo
                    // capture is optional and must never prevent the live camera opening.
                    provider.unbindAll();
                    UseCaseGroup liveGroup = new UseCaseGroup.Builder()
                            .setViewPort(viewPort)
                            .addUseCase(preview)
                            .addUseCase(analysis)
                            .build();
                    activeCamera = provider.bindToLifecycle(this, selector, liveGroup);
                    imageCapture = null;
                    runOnUiThread(() -> statusText.setText(
                            "Cámara activa · captura de detalle no compatible en esta configuración."));
                }

                final Camera boundCamera = activeCamera;
                frontCameraActive = selector == CameraSelector.DEFAULT_FRONT_CAMERA;
                runOnUiThread(() -> {
                    if (requestId != cameraRequestId.get()) return;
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
                    detailCaptureButton.setEnabled(
                            selector == CameraSelector.DEFAULT_FRONT_CAMERA
                                    && !scanMode && imageCapture != null);
                    if (imageCapture != null) {
                        statusText.setText("Cámara activa · análisis facial en tiempo real");
                    }
                });
            } catch (Exception error) {
                if (requestId != cameraRequestId.get()) return;
                imageCapture = null;
                activeCamera = null;
                String detail = error.getClass().getSimpleName() + ": " + error.getMessage();
                runOnUiThread(() -> statusText.setText("No se pudo abrir la cámara: " + detail));
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void toggleFlashMode() {
        if (frontCameraActive) {
            if (screenFlashActive) {
                endScreenFlash();
            } else {
                beginScreenFlash();
                flashButton.setText("FLASH FRONTAL: ACTIVO · TOCA LA PANTALLA PARA APAGAR");
                statusText.setText("Iluminación frontal de pantalla activada.");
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
     * Captures a high-resolution front-camera frame with a brief full-screen white flash.
     * The resulting bitmap stays in memory only; it is never written to disk or uploaded.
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

    private void analyzeFrame(@NonNull ImageProxy imageProxy) {
        try {
            FaceLandmarker landmarker = faceLandmarker;
            if (landmarker == null) return;

            int rotation = imageProxy.getImageInfo().getRotationDegrees();
            try {
                ImageProxyTransformFactory transformFactory = new ImageProxyTransformFactory();
                transformFactory.setUsingCropRect(true);
                transformFactory.setUsingRotationDegrees(true);
                OutputTransform sourceTransform = transformFactory.getOutputTransform(imageProxy);
                OutputTransform targetTransform = previewOutputTransform;
                if (targetTransform != null) {
                    Matrix mapping = new Matrix();
                    new CoordinateTransform(sourceTransform, targetTransform).transform(mapping);
                    analysisToPreviewMatrix = mapping;
                }
            } catch (Exception ignored) {
                analysisToPreviewMatrix = null;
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

            // Feed MediaPipe an already-upright bitmap. This keeps landmark coordinates
            // in the same orientation as PreviewView and avoids applying rotation twice.
            frameWidth = uprightBitmap.getWidth();
            frameHeight = uprightBitmap.getHeight();
            frameRawWidth = imageProxy.getWidth();
            frameRawHeight = imageProxy.getHeight();
            frameRotation = rotation;
            MPImage mpImage = new BitmapImageBuilder(uprightBitmap).build();
            ImageProcessingOptions imageOptions = ImageProcessingOptions.builder().build();

            long now = SystemClock.uptimeMillis();
            long timestamp = lastTimestamp.updateAndGet(previous -> Math.max(now, previous + 1));
            landmarker.detectAsync(mpImage, imageOptions, timestamp);
        } catch (Exception error) {
            runOnUiThread(() -> statusText.setText("Analizando cámara: " + error.getMessage()));
        } finally {
            imageProxy.close();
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
