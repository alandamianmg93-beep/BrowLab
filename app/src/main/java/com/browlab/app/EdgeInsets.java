package com.browlab.app;

import android.view.View;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.graphics.Insets;

final class EdgeInsets {
    private EdgeInsets() {}
    static void apply(View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, window) -> {
            Insets insets = window.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(insets.left,insets.top,insets.right,insets.bottom);
            return window;
        });
    }
}
