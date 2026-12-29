package de.legoshi.parkourcalc.core.route;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Times of a sweep as text: 6h, 1h 30m, 90m, 45s, or plain seconds. */
public final class SweepTime {

    private static final Pattern TEXT = Pattern.compile("(?:(\\d+(?:\\.\\d+)?)\\s*h)?\\s*(?:(\\d+(?:\\.\\d+)?)\\s*m(?:in)?)?\\s*(?:(\\d+(?:\\.\\d+)?)\\s*s?)?");

    private SweepTime() {
    }

    /** The seconds, or -1 when the text is no time. */
    public static int parse(String text) {
        String typed = text.trim().toLowerCase(Locale.ROOT).replace(',', '.');
        Matcher m = TEXT.matcher(typed);
        if (typed.isEmpty() || !m.matches()) return -1;
        return (int) Math.min(Integer.MAX_VALUE, Math.round(3600.0 * part(m.group(1)) + 60.0 * part(m.group(2)) + part(m.group(3))));
    }

    private static double part(String number) {
        return number == null ? 0.0 : Double.parseDouble(number);
    }

    public static String format(int seconds) {
        int h = seconds / 3600;
        int m = seconds / 60 % 60;
        int s = seconds % 60;
        String text = (h > 0 ? h + "h " : "") + (m > 0 ? m + "m " : "") + (s > 0 ? s + "s" : "");
        return text.isEmpty() ? "0s" : text.trim();
    }
}
