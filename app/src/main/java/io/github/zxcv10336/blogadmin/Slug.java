package io.github.zxcv10336.blogadmin;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Slug {
    private Slug() {}

    public static String make(String title) {
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT).trim();
        StringBuilder sb = new StringBuilder();
        for (char c : t.toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            } else if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '-') {
                sb.append('-');
            }
        }
        String s = sb.toString();
        while (s.endsWith("-")) s = s.substring(0, s.length() - 1);
        while (s.startsWith("-")) s = s.substring(1);
        boolean cjk = false;
        for (char c : t.toCharArray()) {
            if (c > 0x2E80) { cjk = true; break; }
        }
        if (cjk || s.length() < 2) {
            s = "p-" + new SimpleDateFormat("yyMMdd-HHmm", Locale.ROOT).format(new Date());
        }
        return s;
    }

    public static String valid(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("[^a-zA-Z0-9\\-]", "-").replaceAll("-{2,}", "-");
    }
}
