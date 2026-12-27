package com.browlab.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.core.content.ContextCompat;

import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * On-device self-checks for essential BrowLab foundations.
 *
 * A successful self-check proves model initialization and basic numerical
 * components only. It does not certify camera alignment, face-analysis quality,
 * eyebrow segmentation, 3D reconstruction, or depilation guidance.
 */
public final class DiagnosticsActivity extends ComponentActivity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private LinearLayout results;
    private Button runButton;
    private TextView summary;
    private volatile boolean destroyed;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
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

        TextView title = text("BROWLAB · AUTOPRUEBA", 22, 0xFFFFFFFF, true);
        root.addView(title);
        TextView description = text(
                "Comprueba que los componentes locales básicos se pueden inicializar. "
                + "No sustituye la prueba física de cámara ni valida un diseño de cejas.",
                13, 0xFFB7C9D5, false);
        description.setPadding(0, dp(10), 0, dp(16));
        root.addView(description);

        runButton = new Button(this);
        runButton.setText("INICIAR AUTOPRUEBA");
        runButton.setAllCaps(false);
        root.addView(runButton, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));
        summary = text("Todavía no se ha ejecutado ninguna prueba.", 13, 0xFFE1EDF4, true);
        summary.setPadding(0, dp(16), 0, dp(12));
        root.addView(summary);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        root.addView(results);

        TextView limits = text(
                "LÍMITES: esta prueba no puede confirmar la alineación de la cámara en tu "
                + "teléfono, la estabilidad en perfiles, la segmentación de vello, el modelo "
                + "3D fusionado ni la seguridad del modo Depilación.",
                12, 0xFF91A8B8, false);
        limits.setPadding(0, dp(20), 0, 0);
        root.addView(limits);

        Button back = new Button(this);
        back.setText("VOLVER AL ESTUDIO");
        back.setAllCaps(false);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        backParams.topMargin = dp(18);
        root.addView(back, backParams);
        back.setOnClickListener(v -> finish());
        runButton.setOnClickListener(v -> runSelfChecks());
    }

    private void runSelfChecks() {
        runButton.setEnabled(false);
        runButton.setText("EJECUTANDO…");
        summary.setText("Ejecutando comprobaciones locales…");
        results.removeAllViews();

        executor.execute(() -> {
            int passed = 0;
            int failed = 0;
            try {
                checkModelInitialization();
                passed++;
                publish("Modelo Face Landmarker", true,
                        "Se pudo inicializar y cerrar el modelo local.");
            } catch (Exception error) {
                failed++;
                publish("Modelo Face Landmarker", false, safeMessage(error));
            }

            try {
                checkAnatomyEngine();
                passed++;
                publish("Motor geométrico anatómico", true,
                        "Calculó proporciones finitas y conservó una geometría asimétrica.");
            } catch (Exception error) {
                failed++;
                publish("Motor geométrico anatómico", false, safeMessage(error));
            }

            try {
                checkImageQualityEngine();
                passed++;
                publish("Indicadores de calidad visual", true,
                        "Diferenció una imagen uniforme de una muestra con detalle.");
            } catch (Exception error) {
                failed++;
                publish("Indicadores de calidad visual", false, safeMessage(error));
            }

            try {
                checkViewOrientationEngine();
                passed++;
                publish("Consistencia de vistas", true,
                        "Calculó una pista nasal 2D, reconoció candidato frontal y detectó perfiles opuestos.");
            } catch (Exception error) {
                failed++;
                publish("Consistencia de vistas", false, safeMessage(error));
            }

            try {
                if (!getFilesDir().exists() || !getFilesDir().canWrite()) {
                    throw new IllegalStateException("El directorio local de la aplicación no es escribible.");
                }
                getSharedPreferences("browlab_diagnostics", MODE_PRIVATE);
                passed++;
                publish("Acceso a almacenamiento local", true,
                        "El directorio privado y las preferencias locales están disponibles.");
            } catch (Exception error) {
                failed++;
                publish("Acceso a almacenamiento local", false, safeMessage(error));
            }

            boolean cameraGranted = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
            publish("Permiso de cámara", cameraGranted,
                    cameraGranted ? "Permiso concedido." : "Permiso aún no concedido; se solicita al abrir el visor.");

            final int passCount = passed;
            final int failCount = failed;
            runOnUiThread(() -> {
                if (destroyed) return;
                summary.setText(String.format(Locale.getDefault(),
                        "Autoprueba terminada: %d comprobaciones correctas · %d con errores.",
                        passCount, failCount));
                runButton.setEnabled(true);
                runButton.setText("REPETIR AUTOPRUEBA");
            });
        });
    }

    private void checkModelInitialization() throws Exception {
        BaseOptions base = BaseOptions.builder()
                .setModelAssetPath("face_landmarker.task")
                .build();
        FaceLandmarker.FaceLandmarkerOptions options =
                FaceLandmarker.FaceLandmarkerOptions.builder()
                        .setBaseOptions(base)
                        .setRunningMode(RunningMode.IMAGE)
                        .setNumFaces(1)
                        .build();
        FaceLandmarker model = FaceLandmarker.createFromOptions(this, options);
        model.close();
    }

    private void checkAnatomyEngine() {
        float[][] points = new float[478][3];
        for (int i = 0; i < points.length; i++) {
            points[i] = new float[]{0.5f, 0.5f, 0f};
        }
        points[1] = new float[]{0.50f, 0.48f, 0f};
        points[10] = new float[]{0.50f, 0.12f, 0f};
        points[152] = new float[]{0.50f, 0.88f, 0f};
        points[234] = new float[]{0.20f, 0.50f, 0f};
        points[454] = new float[]{0.80f, 0.50f, 0f};
        points[133] = new float[]{0.42f, 0.43f, 0f};
        points[33] = new float[]{0.34f, 0.43f, 0f};
        points[362] = new float[]{0.58f, 0.43f, 0f};
        points[263] = new float[]{0.66f, 0.43f, 0f};
        points[105] = new float[]{0.40f, 0.34f, 0f};
        points[334] = new float[]{0.60f, 0.34f, 0f};
        points[98] = new float[]{0.46f, 0.58f, 0f};
        points[327] = new float[]{0.54f, 0.58f, 0f};
        points[61] = new float[]{0.43f, 0.70f, 0f};
        points[291] = new float[]{0.57f, 0.70f, 0f};

        FacialAnatomyAnalyzer.Result symmetric = FacialAnatomyAnalyzer.analyze(points);
        if (!symmetric.isValid()
                || !Float.isFinite(symmetric.getFacialBilateralDeviationIndex())
                || !Float.isFinite(symmetric.getBrowAnchorDeviationIndex())) {
            throw new IllegalStateException("La geometría sintética simétrica no pasó la validación.");
        }
        points[334][0] = 0.63f;
        FacialAnatomyAnalyzer.Result browOnly = FacialAnatomyAnalyzer.analyze(points);
        if (!browOnly.isValid()
                || Math.abs(browOnly.getFacialBilateralDeviationIndex()) > 1e-5f
                || !(browOnly.getBrowAnchorDeviationIndex() > 0f)) {
            throw new IllegalStateException("La desviación de ceja contaminó el índice facial.");
        }
        points[334][0] = 0.60f;
        points[454][1] = 0.54f;
        FacialAnatomyAnalyzer.Result faceOnly = FacialAnatomyAnalyzer.analyze(points);
        if (!faceOnly.isValid()
                || !(faceOnly.getFacialBilateralDeviationIndex() > 0f)
                || Math.abs(faceOnly.getBrowAnchorDeviationIndex()) > 1e-5f) {
            throw new IllegalStateException("La desviación facial contaminó el índice de ceja.");
        }
    }

    private void checkImageQualityEngine() {
        int width = 48;
        int height = 48;
        int[] flat = new int[width * height];
        int[] textured = new int[width * height];
        Arrays.fill(flat, 0xFF808080);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = ((x + y) & 1) == 0 ? 70 : 180;
                textured[y * width + x] =
                        0xFF000000 | (value << 16) | (value << 8) | value;
            }
        }
        ImageQualityAssessor.Metrics flatMetrics =
                ImageQualityAssessor.analyze(960, 960, width, height, flat);
        ImageQualityAssessor.Metrics texturedMetrics =
                ImageQualityAssessor.analyze(960, 960, width, height, textured);
        if (!(texturedMetrics.laplacianVariance > flatMetrics.laplacianVariance)) {
            throw new IllegalStateException("El indicador de detalle no responde a la textura.");
        }
    }

    private void checkViewOrientationEngine() {
        float[][] points = new float[478][3];
        points[1] = new float[]{0.56f, 0.5f, 0f};
        points[234] = new float[]{0.2f, 0.5f, 0f};
        points[454] = new float[]{0.8f, 0.5f, 0f};
        float frontOffset = ViewOrientationAssessor.noseOffset(points);
        if (ViewOrientationAssessor.classifyFront(frontOffset)
                != ViewOrientationAssessor.Classification.FRONT_CANDIDATE) {
            throw new IllegalStateException("No se reconoció la vista frontal sintética.");
        }
        points[1][0] = 0.68f;
        float sideA = ViewOrientationAssessor.noseOffset(points);
        points[1][0] = 0.32f;
        float sideB = ViewOrientationAssessor.noseOffset(points);
        if (ViewOrientationAssessor.classifyProfile(sideA)
                        != ViewOrientationAssessor.Classification.PROFILE_CANDIDATE
                || ViewOrientationAssessor.classifyProfile(sideB)
                        != ViewOrientationAssessor.Classification.PROFILE_CANDIDATE
                || !ViewOrientationAssessor.profilesPointInOppositeImageDirections(sideA, sideB)) {
            throw new IllegalStateException("No se reconocieron los perfiles sintéticos opuestos.");
        }
    }

    private void publish(String name, boolean success, String details) {
        runOnUiThread(() -> {
            if (destroyed) return;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(13), dp(11), dp(13), dp(11));
            item.setBackgroundColor(0xFF111D29);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(8);
            results.addView(item, params);
            item.addView(text((success ? "✓  " : "✕  ") + name, 14,
                    success ? 0xFF8DE9B7 : 0xFFFF8B8B, true));
            TextView note = text(details, 12, 0xFFC2D0D9, false);
            note.setPadding(0, dp(4), 0, 0);
            item.addView(note);
        });
    }

    private String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    @Override protected void onDestroy() {
        destroyed = true;
        executor.shutdownNow();
        super.onDestroy();
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
