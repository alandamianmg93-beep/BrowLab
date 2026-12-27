package com.browlab.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.List;

/**
 * First native intake screen: captures/imports the three required views and accepts
 * video as a source of manually reviewable frame candidates. Video pose and
 * visual-quality cues suggest frames; the user assigns and accepts each view.
 */
public final class CaptureIntakeActivity extends ComponentActivity {
    private static final String SESSION_PREFERENCES = "browlab_capture_session";
    private static final String SESSION_SNAPSHOT_KEY = "active_snapshot_v1";
    private final ExecutorService videoWorker = Executors.newSingleThreadExecutor();
    private Future<?> videoTask;
    private long videoGeneration;
    private android.app.Dialog candidateDialog;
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
            if (savedInstanceState != null) {
                String pending = savedInstanceState.getString("cameraUri_"+i);
                if (pending != null) pendingCameraUris[i] = Uri.parse(pending);
            }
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
        previews[index].setScaleType(ImageView.ScaleType.FIT_CENTER);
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
            Uri abandoned = pendingCameraUris[slot];
            pendingCameraUris[slot] = null;
            if (abandoned != null) {
                try { getContentResolver().delete(abandoned,null,null); } catch (Exception ignored) {}
            }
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
            replaceView(views[slot],uri,CaptureSession.Source.PHONE_CAMERA,bitmap,
                    "Indicadores visuales: " + assessBitmap(bitmap));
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
            replaceView(views[slot],uri,CaptureSession.Source.GALLERY_PHOTO,bitmap,
                    "Indicadores visuales: " + assessBitmap(bitmap));
        } catch (Exception error) {
            Toast.makeText(this, "No se pudo importar la imagen: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void extractVideoCandidates(Uri videoUri) {
        if (videoTask != null) videoTask.cancel(true);
        final long generation = ++videoGeneration;
        android.app.ProgressDialog loading = new android.app.ProgressDialog(this);
        loading.setTitle("Analizando vídeo");
        loading.setMessage("Buscando frontal y giros laterales…");
        loading.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        loading.setCancelable(true);
        loading.setOnCancelListener(d -> {
            videoGeneration++;
            if (videoTask != null) videoTask.cancel(true);
        });
        candidateDialog = loading;
        loading.show();
        videoTask = videoWorker.submit(() -> {
            try {
                List<ClipReview.Frame> frames = ClipReview.analyze(
                        getApplicationContext(),videoUri,(index,total) -> runOnUiThread(() -> {
                            if (generation != videoGeneration || isDestroyed()) return;
                            loading.setMax(total);
                            loading.setProgress(index);
                        }));
                runOnUiThread(() -> {
                    if (generation != videoGeneration || isDestroyed() || isFinishing()) return;
                    loading.dismiss();
                    showVideoFrames(frames);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (generation != videoGeneration || isDestroyed() || isFinishing()) return;
                    loading.dismiss();
                    Toast.makeText(this,"No se pudo analizar el vídeo: "+error.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showVideoFrames(List<ClipReview.Frame> frames) {
        android.app.Dialog dialog = new android.app.Dialog(this);
        candidateDialog = dialog;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(14),dp(16),dp(14));
        content.setBackgroundColor(0xFF101B27);
        content.addView(text("Vistas del vídeo",20,Color.WHITE,true));
        int suggested = 0;
        for (ClipReview.Frame frame : frames) if (frame.suggested) suggested++;
        content.addView(text(suggested + "/3 direcciones sugeridas. Toca una imagen y asigna su vista. "
                + "Las flechas indican hacia dónde apunta la nariz en la imagen, no el lado anatómico. "
                + "Si falta una vista, puedes añadir una foto sin repetir las demás.",13,0xFFB6C7D3,false));
        ScrollView scroll = new ScrollView(this);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid);
        java.util.Map<ClipReview.Frame,CaptureSession.View> assigned = new java.util.HashMap<>();
        for (ClipReview.Frame frame : frames) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            TextView heading = text(frame.label(),14,frame.suggested?0xFF55DDE8:Color.WHITE,true);
            card.addView(heading);
            ImageView image = new ImageView(this);
            image.setImageBitmap(frame.thumbnail);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(image,new LinearLayout.LayoutParams(-1,dp(180)));
            card.addView(text(frame.note,11,0xFFB6C7D3,false));
            Button choose = button("ASIGNAR A UNA VISTA");
            card.addView(choose,new LinearLayout.LayoutParams(-1,dp(45)));
            View.OnClickListener assign = v -> new android.app.AlertDialog.Builder(this)
                    .setTitle("Asignar fotograma")
                    .setItems(labels,(d,which) -> {
                        CaptureSession.View old = assigned.get(frame);
                        if (old != null && old != views[which]) {
                            Toast.makeText(this,"Selecciona un fotograma distinto para cada vista.",Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (saveVideoFrame(frame,views[which])) {
                            assigned.put(frame,views[which]);
                            heading.setText(frame.label()+" · "+labels[which]);
                        }
                    }).show();
            choose.setOnClickListener(assign);
            image.setOnClickListener(assign);
            grid.addView(card,new LinearLayout.LayoutParams(-1,-2));
        }
        content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1f));
        Button close = button("VOLVER A LAS TRES VISTAS");
        close.setOnClickListener(v -> dialog.dismiss());
        content.addView(close,new LinearLayout.LayoutParams(-1,dp(48)));
        dialog.setContentView(content);
        dialog.show();
        if (dialog.getWindow()!=null) dialog.getWindow().setLayout(
                getResources().getDisplayMetrics().widthPixels-dp(24),
                Math.round(getResources().getDisplayMetrics().heightPixels*.82f));
    }

    private boolean saveVideoFrame(ClipReview.Frame frame,CaptureSession.View view) {
        File directory = new File(getFilesDir(),"capture_frames");
        File output = null;
        try {
            if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("No hay destino local");
            output = File.createTempFile(view.name().toLowerCase()+"_",".jpg",directory);
            try (FileOutputStream stream = new FileOutputStream(output)) {
                stream.write(frame.jpeg);
                stream.getFD().sync();
            }
            Uri uri = Uri.fromFile(output);
            Bitmap bitmap = decodeUri(uri);
            replaceView(view,uri,CaptureSession.Source.VIDEO_FRAME,bitmap,
                    frame.label()+" · "+frame.note);
            return true;
        } catch (Exception error) {
            if (output != null) output.delete();
            Toast.makeText(this,"No se pudo guardar el fotograma: "+error.getMessage(),Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void replaceView(CaptureSession.View view,Uri uri,CaptureSession.Source source,
                             Bitmap bitmap,String note) {
        for (CaptureSession.View other : views) {
            CaptureSession.ImageEntry existing = session.get(other);
            if (other != view && existing != null && existing.uri.equals(uri.toString())) {
                throw new IllegalArgumentException("Selecciona una imagen diferente para cada vista.");
            }
        }
        CaptureSession.ImageEntry previous = session.get(view);
        session.putUnassessed(view,uri.toString(),source,note);
        previews[indexOf(view)].setImageBitmap(bitmap);
        persistSession();
        refreshUi();
        if (previous != null && !previous.uri.equals(uri.toString())) {
            for (CaptureSession.View other : views) {
                CaptureSession.ImageEntry entry = session.get(other);
                if (entry != null && entry.uri.equals(previous.uri)) return;
            }
            releaseSelection(previous);
        }
    }

    private void releaseSelection(CaptureSession.ImageEntry entry) {
        Uri uri = Uri.parse(entry.uri);
        try {
            switch (entry.source) {
                case PHONE_CAMERA: getContentResolver().delete(uri,null,null); break;
                case GALLERY_PHOTO: getContentResolver().releasePersistableUriPermission(
                        uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); break;
                case VIDEO_FRAME: deleteOwnedVideoFrame(uri); break;
            }
        } catch (Exception error) {
            android.util.Log.w("BrowLabCapture","No se pudo liberar el recurso anterior",error);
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
        return LocalImage.decode(this,uri,1200);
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

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        for (int i=0;i<3;i++) {
            if (pendingCameraUris[i]!=null) out.putString("cameraUri_"+i,pendingCameraUris[i].toString());
        }
        persistSession();
    }

    @Override protected void onDestroy() {
        videoGeneration++;
        if (videoTask != null) videoTask.cancel(true);
        videoWorker.shutdownNow();
        if (candidateDialog != null) candidateDialog.dismiss();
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
