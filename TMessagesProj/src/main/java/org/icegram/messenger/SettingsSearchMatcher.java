package org.icegram.messenger;

import java.text.Normalizer;
import java.util.Locale;

public final class SettingsSearchMatcher {
    private SettingsSearchMatcher() {}
    public static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('ё', 'е').trim();
    }
    public static boolean matches(String query, String text) {
        String normalized = normalize(text);
        for (String token : normalize(query).split("\\s+")) if (!normalized.contains(token)) return false;
        return true;
    }
}
