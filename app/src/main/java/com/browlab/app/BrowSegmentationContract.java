package com.browlab.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Verifies that a local face-parsing model exposes the separate semantic
 * categories BrowLab needs before its output can be interpreted.
 *
 * A generic "hair" mask is not accepted as a substitute for eyebrow classes.
 */
public final class BrowSegmentationContract {
    private BrowSegmentationContract() { }

    public static final class Labels {
        public final int leftBrow;
        public final int rightBrow;
        public final int skin;
        public final int hair;

        private Labels(int leftBrow, int rightBrow, int skin, int hair) {
            this.leftBrow = leftBrow;
            this.rightBrow = rightBrow;
            this.skin = skin;
            this.hair = hair;
        }
    }

    public static Labels resolveRequiredLabels(List<String> categoryNames) {
        if (categoryNames == null || categoryNames.isEmpty()) {
            throw new IllegalArgumentException(
                    "El modelo no proporciona etiquetas de clases; no se puede identificar cada ceja.");
        }
        Map<String, Integer> indices = new HashMap<>();
        for (int i = 0; i < categoryNames.size(); i++) {
            String normalized = normalize(categoryNames.get(i));
            if (normalized.isEmpty()) continue;
            if (indices.put(normalized, i) != null) {
                throw new IllegalArgumentException("El mapa de etiquetas contiene clases duplicadas: " + normalized);
            }
        }

        int leftBrow = find(indices, "left eyebrow", "left brow", "l brow", "l brow region");
        int rightBrow = find(indices, "right eyebrow", "right brow", "r brow", "r brow region");
        int skin = find(indices, "skin");
        int hair = find(indices, "hair");
        if (leftBrow < 0 || rightBrow < 0 || skin < 0 || hair < 0) {
            List<String> missing = new ArrayList<>();
            if (leftBrow < 0) missing.add("left eyebrow");
            if (rightBrow < 0) missing.add("right eyebrow");
            if (skin < 0) missing.add("skin");
            if (hair < 0) missing.add("hair");
            throw new IllegalArgumentException(
                    "El modelo no contiene todas las clases requeridas: " + String.join(", ", missing));
        }
        if (leftBrow == rightBrow || leftBrow == skin || rightBrow == skin
                || leftBrow == hair || rightBrow == hair || skin == hair) {
            throw new IllegalArgumentException("Las clases del modelo no son independientes.");
        }
        return new Labels(leftBrow, rightBrow, skin, hair);
    }

    private static int find(Map<String, Integer> indices, String... aliases) {
        for (String alias : aliases) {
            Integer index = indices.get(normalize(alias));
            if (index != null) return index;
        }
        return -1;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String normalized = value.toLowerCase(Locale.ROOT)
                .replace('_', ' ').replace('-', ' ').trim();
        return normalized.replaceAll("\\s+", " ");
    }
}
