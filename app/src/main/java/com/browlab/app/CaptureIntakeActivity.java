package com.browlab.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * First native intake screen: captures/imports the three required views and accepts
 * video as a source of manually reviewable frame candidates. No face-analysis result
 * is inferred here; the analysis pipeline consumes the accepted session in a later step.
 */
public final class CaptureIntakeActivity extends ComponentActivity {
    private static final String SESSION_PREFERENCES = "browlab_capture_session";
    private static final String SESSION_SNAPSHOT_KEY = "active_snapshot_v1";
    private static final int[] VIEW_LABELS = {0, 1, 2};
    private final CaptureSession session = new CaptureSession();
    private final CaptureSession.View[] views = {
            CaptureSession.View.FRONT, CaptureSession.View.LEFT, CaptureSession.View.RIGHT
    };
    private final String[] labels = {"Frontal", "Lado izquierdo", "Lado derecho"};
    private final Uri[] pendingCameraUris = new Uri[3];
    private final ImageView[] previews = new ImageView[3];
    private final TextView[] states = new TextView[3];
    private final ActivityResultLauncher<Intent>[] cameraLaunchers = new ActivityResultLauncher[3];
    private final ActivityResultLauncher<Intent>[] photoLaunchers = new ActivityResultLauncher[3];
    private ActivityResultLauncher<Intent> videoLauncher;
    private LinearLayout root;
    private TextView summary;
    private Button analyzeButton;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            cameraLaunchers[i] = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> onCameraResult(slot, result.getResultCode() == Activity.RESULT_OK));
            photoLaunchers[i] = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> onPhotoResult(slot, result.getResultCode(), result.getData()));
        }
        videoLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null
                            && result.getData().getData() != null) {
                        Uri video = result.getData().getData();
                        try {
                            getContentResolver().takePersistableUriPermission(video,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) { }
                        extractVideoCandidates(video);
                    }
                });
        buildUi();
        restoreSession();
        refreshUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(24));
        root.setBackgroundColor(Color.rgb(5, 9, 16));
        scroll.addView(root);
        EdgeInsets.apply(scroll);
        setContentView(scroll);

        TextView brand = text("BROWLAB", 25, Color.WHITE, true);
        brand.setLetterSpacing(0.16f);
        root.addView(brand);
        TextView intro = text("PREPARACIÓN DEL ANÁLISIS", 12, 0xFF55DDE8, true);
        intro.setPadding(0, dp(4), 0, dp(8));
        root.addView(intro);
        TextView explanation = text(
                "Añade tres vistas del rostro. Puedes tomarlas con la cámara del teléfono, "
                + "importarlas de la galería o elegir fotogramas de un vídeo. Revisa cada vista "
                + "antes de aceptarla.", 14, 0xFFD7E2EA, false);
        root.addView(explanation);

        summary = text("", 13, 0xFF9EB4C3, true);
        summary.setPadding(0, dp(16), 0, dp(12));
        root.addView(summary);

        for (int i = 0; i < 3; i++) addViewCard(i);

        analyzeButton = button("CONTINUAR AL ANÁLISIS FACIAL");
        analyzeButton.setEnabled(false);
        analyzeButton.setAlpha(0.45f);
        analyzeButton.setOnClickListener(v -> launchPhotoAnalysis());
        LinearLayout.LayoutParams analyzeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        analyzeParams.topMargin = dp(14);
        root.addView(analyzeButton, analyzeParams);

        Button video = button("IMPORTAR VÍDEO");
        video.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("video/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            videoLauncher.launch(intent);
        });
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        videoParams.topMargin = dp(14);
        root.addView(video, videoParams);

        Button clearSession = button("BORRAR SESIÓN DE CAPTURA");
        clearSession.setTextColor(0xFFFFC0B8);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        clearParams.topMargin = dp(10);
        root.addView(clearSession, clearParams);
        clearSession.setOnClickListener(v -> confirmClearSession());

        TextView privacy = text(
                "Las imágenes se seleccionan desde el almacenamiento del teléfono. "
                + "BrowLab no las sube a ningún servidor desde esta pantalla.", 11, 0xFF8298A8, false);
        privacy.setPadding(0, dp(14), 0, 0);
        root.addView(privacy);
    }

    private void addViewCard(int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        card.setBackgroundColor(0xFF111D29);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(10);
        root.addView(card, cardParams);

        TextView title = text((index + 1) + ". " + labels[index], 16, Color.WHITE, true);
        card.addView(title);
        previews[index] = new ImageView(this);
        previews[index].setScaleType(ImageView.ScaleType.CENTER_CROP);
        previews[index].setBackgroundColor(0xFF09121B);
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(116));
        imageParams.topMargin = dp(8);
        card.addView(previews[index], imageParams);
        states[index] = text("Todavía no hay fotografía", 12, 0xFF9EB4C3, false);
        states[index].setPadding(0, dp(7), 0, dp(8));
        card.addView(states[index]);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button camera = button("CÁMARA");
        camera.setOnClickListener(v -> launchCamera(index));
        actions.addView(camera, new LinearLayout.LayoutParams(0, dp(44), 1f));
        Button gallery = button("GALERÍA");
        LinearLayout.LayoutParams galleryParams = new LinearLayout.LayoutParams(0, dp(44), 1f);
        galleryParams.leftMargin = dp(8);
        gallery.setOnClickListener(v -> launchPhotoPicker(index));
        actions.addView(gallery, galleryParams);
        card.addView(actions);

        Button accept = button("ACEPTAR ESTA VISTA");
        accept.setOnClickListener(v -> {
            try {
                session.accept(views[index]);
                persistSession();
                refreshUi();
            } catch (Exception error) {
                Toast.makeText(this, error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams acceptParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        acceptParams.topMargin = dp(7);
        card.addView(accept, acceptParams);
    }

    private void launchCamera(int slot) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME,
                    "BrowLab_" + views[slot].name().toLowerCase() + "_" + System.currentTimeMillis() + ".jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            Uri output = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (output == null) throw new IllegalStateException("No se pudo crear el destino de la foto.");
            pendingCameraUris[slot] = output;
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, output);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            cameraLaunchers[slot].launch(intent);
        } catch (Exception error) {
            Toast.makeText(this, "No se pudo abrir la cámara: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void onCameraResult(int slot, boolean success) {
        Uri uri = pendingCameraUris[slot];
        pendingCameraUris[slot] = null;
        if (!success || uri == null) {
            if (uri != null) getContentResolver().delete(uri, null, null);
            return;
        }
        try {
            Bitmap bitmap = decodeUri(uri);
            if (bitmap == null) throw new IllegalStateException("La cámara no devolvió una imagen legible.");
            session.putUnassessed(views[slot], uri.toString(), CaptureSession.Source.PHONE_CAMERA,
                    "Indicadores visuales: " + assessBitmap(bitmap));
            previews[slot].setImageBitmap(bitmap);
            persistSession();
            refreshUi();
        } catch (Exception error) {
            getContentResolver().delete(uri, null, null);
            Toast.makeText(this, "No se pudo leer la fotografía: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void launchPhotoPicker(int slot) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        photoLaunchers[slot].launch(intent);
    }

    private void onPhotoResult(int slot, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
        try {
            Bitmap bitmap = decodeUri(uri);
            if (bitmap == null) throw new IllegalStateException("No se pudo decodificar la imagen.");
            session.putUnassessed(views[slot], uri.toString(), CaptureSession.Source.GALLERY_PHOTO,
                    "Indicadores visuales: " + assessBitmap(bitmap));
            previews[slot].setImageBitmap(bitmap);
            persistSession();
            refreshUi();
        } catch (Exception error) {
            Toast.makeText(this, "No se pudo importar la imagen: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void extractVideoCandidates(Uri videoUri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        List<Bitmap> frames = new ArrayList<>();
        try {
            retriever.setDataSource(this, videoUri);
            String durationValue = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = durationValue == null ? 0L : Long.parseLong(durationValue);
            if (durationMs <= 0L) throw new IllegalStateException("El vídeo no tiene duración válida.");
            if (durationMs > 10_000L) {
                throw new IllegalStateException(
                        "El vídeo debe durar 10 segundos o menos. Recorta el clip y vuelve a importarlo.");
            }
            long sampleCount = 12L;
            for (int i = 0; i < sampleCount; i++) {
                long timeMs = Math.min(durationMs - 1, (durationMs * (i + 1)) / (sampleCount + 1));
                Bitmap frame = retriever.getFrameAtTime(timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame != null) frames.add(frame);
            }
            if (frames.isEmpty()) throw new IllegalStateException("No se pudieron extraer fotogramas.");
            showVideoFrames(frames);
        } catch (Exception error) {
            for (Bitmap frame : frames) if (!frame.isRecycled()) frame.recycle();
            Toast.makeText(this, "No se pudo analizar el vídeo: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
    }

    private void showVideoFrames(List<Bitmap> frames) {
        android.app.Dialog dialog = new android.app.Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));
        content.setBackgroundColor(0xFF101B27);
        TextView heading = text("ELIGE UN FOTOGRAMA", 17, Color.WHITE, true);
        content.addView(heading);
        TextView hint = text("Toca un fotograma y asígnalo a la vista correspondiente. "
                + "La selección final siempre requiere tu revisión.", 12, 0xFFB6C7D3, false);
        content.addView(hint);
        ScrollView scroll = new ScrollView(this);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid);
        for (int i = 0; i < frames.size(); i++) {
            final Bitmap frame = frames.get(i);
            final int frameNumber = i;
            ImageView image = new ImageView(this);
            image.setImageBitmap(frame);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(150));
            p.topMargin = dp(8);
            grid.addView(image, p);
            image.setOnClickListener(v -> {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("Asignar fotograma")
                        .setItems(labels, (d, which) -> saveVideoFrame(frame, views[which], frameNumber))
                        .show();
            });
        }
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420));
        scrollParams.topMargin = dp(10);
        content.addView(scroll, scrollParams);
        Button close = button("CERRAR");
        close.setOnClickListener(v -> dialog.dismiss());
        content.addView(close);
        dialog.setContentView(content);
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                getResources().getDisplayMetrics().widthPixels - dp(28), -2);
        dialog.setOnDismissListener(d -> {
            for (Bitmap frame : frames) if (!frame.isRecycled()) frame.recycle();
        });
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                getResources().getDisplayMetrics().widthPixels - dp(28), -2);
    }

    private void saveVideoFrame(Bitmap frame, CaptureSession.View view, int frameNumber) {
        File directory = new File(getFilesDir(), "capture_frames");
        if (!directory.exists() && !directory.mkdirs()) {
            Toast.makeText(this, "No se pudo guardar el fotograma.", Toast.LENGTH_SHORT).show();
            return;
        }
        File output = new File(directory, view.name().toLowerCase() + "_" + frameNumber + ".jpg");
        try (FileOutputStream stream = new FileOutputStream(output)) {
            if (!frame.compress(Bitmap.CompressFormat.JPEG, 95, stream)) {
                throw new IllegalStateException("Falló la compresión JPEG.");
            }
            stream.flush();
            session.putUnassessed(view, Uri.fromFile(output).toString(), CaptureSession.Source.VIDEO_FRAME,
                    "Indicadores visuales: " + assessBitmap(frame));
            ImageView preview = previews[indexOf(view)];
            preview.setImageBitmap(BitmapFactory.decodeFile(output.getAbsolutePath()));
            persistSession();
            refreshUi();
            Toast.makeText(this, "Fotograma asignado a " + labels[indexOf(view)],
                    Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            Toast.makeText(this, "No se pudo guardar el fotograma: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Basic visual indicators only; they never decide whether a face view is acceptable. */
    private String assessBitmap(Bitmap bitmap) {
        int sampleWidth = Math.max(3, Math.min(128, bitmap.getWidth()));
        int sampleHeight = Math.max(3, Math.min(128, bitmap.getHeight()));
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
        ImageQualityAssessor.Metrics metrics = ImageQualityAssessor.analyze(
                bitmap.getWidth(), bitmap.getHeight(), sampleWidth, sampleHeight, pixels);
        return metrics.summary();
    }

    private Bitmap decodeUri(Uri uri) throws Exception {
        try (java.io.InputStream input = getContentResolver().openInputStream(uri)) {
            return input == null ? null : BitmapFactory.decodeStream(input);
        }
    }

    private int indexOf(CaptureSession.View view) {
        for (int i = 0; i < views.length; i++) if (views[i] == view) return i;
        return 0;
    }

    private void confirmClearSession() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Borrar sesión de captura")
                .setMessage("Se eliminarán las tres selecciones, las fotos capturadas por BrowLab y los fotogramas generados. Las imágenes originales elegidas desde la galería no se borrarán.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Borrar sesión", (dialog, which) -> clearCaptureSession())
                .show();
    }

    private void clearCaptureSession() {
        for (CaptureSession.View view : CaptureSession.View.values()) {
            CaptureSession.ImageEntry entry = session.get(view);
            if (entry == null) continue;
            Uri uri = Uri.parse(entry.uri);
            try {
                if (entry.source == CaptureSession.Source.PHONE_CAMERA) {
                    // These MediaStore rows were created by BrowLab for this capture session.
                    getContentResolver().delete(uri, null, null);
                } else if (entry.source == CaptureSession.Source.GALLERY_PHOTO) {
                    getContentResolver().releasePersistableUriPermission(
                            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } else if (entry.source == CaptureSession.Source.VIDEO_FRAME) {
                    deleteOwnedVideoFrame(uri);
                }
            } catch (Exception error) {
                android.util.Log.w("BrowLabCapture", "Could not release owned capture resource.", error);
            }
            ImageView preview = previews[indexOf(view)];
            preview.setImageDrawable(null);
        }
        session.clear();
        getSharedPreferences(SESSION_PREFERENCES, MODE_PRIVATE).edit()
                .remove(SESSION_SNAPSHOT_KEY).commit();
        refreshUi();
        Toast.makeText(this,
                "Sesión borrada. Las imágenes originales de la galería se conservaron.",
                Toast.LENGTH_LONG).show();
    }

    /** Deletes only files inside BrowLab's private capture_frames directory. */
    private void deleteOwnedVideoFrame(Uri uri) throws Exception {
        if (!"file".equals(uri.getScheme()) || uri.getPath() == null) return;
        File captureDirectory = new File(getFilesDir(), "capture_frames").getCanonicalFile();
        File candidate = new File(uri.getPath()).getCanonicalFile();
        if (captureDirectory.equals(candidate.getParentFile())) {
            // The URI came from a BrowLab-generated JPEG in the app-private directory.
            //noinspection ResultOfMethodCallIgnored
            candidate.delete();
        }
    }

    /** Saves selected image URIs and review states locally, never the source video. */
    private void persistSession() {
        boolean saved = getSharedPreferences(SESSION_PREFERENCES, MODE_PRIVATE)
                .edit()
                .putString(SESSION_SNAPSHOT_KEY, session.toSnapshot())
                .commit();
        if (!saved) {
            android.util.Log.e("BrowLabCapture", "Could not persist local capture session.");
        }
    }

    /** Restores local selections without auto-accepting any image or uploading media. */
    private void restoreSession() {
        String snapshot = getSharedPreferences(SESSION_PREFERENCES, MODE_PRIVATE)
                .getString(SESSION_SNAPSHOT_KEY, null);
        if (snapshot == null || snapshot.isEmpty()) return;
        try {
            session.restoreSnapshot(snapshot);
        } catch (Exception error) {
            getSharedPreferences(SESSION_PREFERENCES, MODE_PRIVATE).edit()
                    .remove(SESSION_SNAPSHOT_KEY).commit();
            Toast.makeText(this, "La sesión anterior estaba dañada y se descartó para evitar usar datos incompletos.",
                    Toast.LENGTH_LONG).show();
            android.util.Log.e("BrowLabCapture", "Invalid persisted capture session.", error);
            return;
        }

        boolean changed = false;
        for (CaptureSession.View view : CaptureSession.View.values()) {
            CaptureSession.ImageEntry entry = session.get(view);
            if (entry == null) continue;
            try {
                Bitmap bitmap = decodeUri(Uri.parse(entry.uri));
                if (bitmap == null) throw new IllegalStateException("La imagen no pudo decodificarse.");
                previews[indexOf(view)].setImageBitmap(bitmap);
            } catch (Exception error) {
                session.reject(view, "No se pudo recuperar el archivo local o su permiso de lectura. Selecciona esta vista otra vez.");
                changed = true;
                android.util.Log.w("BrowLabCapture",
                        "Could not restore " + view + " from the saved URI.", error);
            }
        }
        if (changed) persistSession();
    }

    @Override protected void onDestroy() {
        persistSession();
        super.onDestroy();
    }

    private void launchPhotoAnalysis() {
        if (!session.isReadyForAnalysis()) {
            Toast.makeText(this, "Acepta las tres vistas antes de continuar.", Toast.LENGTH_SHORT).show();
            return;
        }
        CaptureSession.ImageEntry front = session.get(CaptureSession.View.FRONT);
        CaptureSession.ImageEntry left = session.get(CaptureSession.View.LEFT);
        CaptureSession.ImageEntry right = session.get(CaptureSession.View.RIGHT);
        Intent intent = new Intent(this, PhotoAnalysisActivity.class);
        intent.putExtra(PhotoAnalysisActivity.EXTRA_FRONT_URI, front.uri);
        intent.putExtra(PhotoAnalysisActivity.EXTRA_LEFT_URI, left.uri);
        intent.putExtra(PhotoAnalysisActivity.EXTRA_RIGHT_URI, right.uri);
        startActivity(intent);
    }

    private void refreshUi() {
        int accepted = session.acceptedCount();
        if (analyzeButton != null) {
            boolean ready = session.isReadyForAnalysis();
            analyzeButton.setEnabled(ready);
            analyzeButton.setAlpha(ready ? 1f : 0.45f);
        }
        summary.setText(accepted + "/3 vistas aceptadas · " +
                (session.isReadyForAnalysis() ? "Listas para conectar al análisis" : "Revisa y acepta cada vista"));
        for (int i = 0; i < 3; i++) {
            CaptureSession.State state = session.getState(views[i]);
            CaptureSession.ImageEntry entry = session.get(views[i]);
            if (entry == null) {
                states[i].setText("Todavía no hay fotografía");
            } else {
                String origin = entry.source == CaptureSession.Source.PHONE_CAMERA ? "Cámara"
                        : entry.source == CaptureSession.Source.GALLERY_PHOTO ? "Galería" : "Vídeo";
                String note = entry.qualityNote.isEmpty() ? "" : "\n" + entry.qualityNote;
                String score = entry.qualityAssessed
                        ? "\nPuntuación de preselección: " + String.format(java.util.Locale.US,
                                "%.2f", entry.qualityScore)
                        : "\nSin puntuación automática calibrada; se requiere revisión y análisis facial.";
                states[i].setText(origin + " · " + stateLabel(state) + score + note);
            }
        }
    }

    private String stateLabel(CaptureSession.State state) {
        switch (state) {
            case ACCEPTED: return "aceptada";
            case REJECTED: return "rechazada · reemplázala";
            case NEEDS_REVIEW: return "pendiente de aceptación";
            default: return "vacía";
        }
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setTextColor(Color.rgb(5, 18, 26));
        button.setAllCaps(false);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF55DDE8));
        return button;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
