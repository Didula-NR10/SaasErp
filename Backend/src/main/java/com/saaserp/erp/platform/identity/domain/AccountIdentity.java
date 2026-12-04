package com.saaserp.erp.platform.identity.domain;

import java.util.Locale;

/** Deliberately ASCII email identities; no provider-specific alias folding. */
public record AccountIdentity(String value) {
    public AccountIdentity {
        if (value == null) throw new IllegalArgumentException("Invalid identity");
        value = value.strip().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || value.startsWith(".") || value.contains("..") || value.contains(".@") || !validEmail(value)) {
            throw new IllegalArgumentException("Invalid identity");
        }
    }
    private static boolean validEmail(String value) {
        int at = value.indexOf('@');
        if (at < 1 || at > 64 || at != value.lastIndexOf('@')) return false;
        String allowed = ".!#$%&'*+/=?^_`{|}~-";
        for (int i = 0; i < at; i++) {
            char c = value.charAt(i);
            if (!alphanumeric(c) && allowed.indexOf(c) < 0) return false;
        }
        boolean dot = false;
        int labelStart = at + 1;
        for (int i = labelStart; i <= value.length(); i++) {
            if (i == value.length() || value.charAt(i) == '.') {
                if (i == labelStart || !alphanumeric(value.charAt(labelStart)) || !alphanumeric(value.charAt(i - 1))) return false;
                if (i < value.length()) dot = true;
                labelStart = i + 1;
            } else if (!alphanumeric(value.charAt(i)) && value.charAt(i) != '-') return false;
        }
        return dot;
    }
    private static boolean alphanumeric(char c) { return c >= 'a' && c <= 'z' || c >= '0' && c <= '9'; }
}
