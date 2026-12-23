package bep.hax.gui.theme.layout;

import java.util.function.ToDoubleFunction;

public final class TextFit {
    private static final String MARK = "..";

    private TextFit() {
    }

    public static String cut(String text, double width, ToDoubleFunction<String> measure) {
        if (!text.isEmpty() && !(measure.applyAsDouble(text) <= width)) {
            int low = 0;
            int high = text.length() - 1;

            while (low < high) {
                int middle = low + high + 1 >>> 1;
                if (measure.applyAsDouble(head(text, middle)) <= width) {
                    low = middle;
                } else {
                    high = middle - 1;
                }
            }

            String fitted = head(text, low);
            return measure.applyAsDouble(fitted) <= width ? fitted : "";
        } else {
            return text;
        }
    }

    private static String head(String text, int length) {
        if (length > 0 && Character.isHighSurrogate(text.charAt(length - 1)) && Character.isLowSurrogate(text.charAt(length))) {
            length--;
        }

        while (length > 0 && Character.isWhitespace(text.charAt(length - 1))) {
            length--;
        }

        return text.substring(0, length) + "..";
    }
}
