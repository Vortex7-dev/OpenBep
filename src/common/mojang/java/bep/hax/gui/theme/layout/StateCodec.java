package bep.hax.gui.theme.layout;

import java.util.ArrayList;
import java.util.List;

public final class StateCodec {
    private static final char SEPARATOR = '|';

    private StateCodec() {
    }

    public static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();

        for (String item : items) {
            if (storable(item)) {
                if (sb.length() > 0) {
                    sb.append('|');
                }

                sb.append(item);
            }
        }

        return sb.toString();
    }

    public static List<String> split(String value) {
        List<String> items = new ArrayList<>();
        if (value != null && !value.isEmpty()) {
            int start = 0;

            while (start <= value.length()) {
                int end = value.indexOf(124, start);
                if (end < 0) {
                    end = value.length();
                }

                String item = value.substring(start, end);
                if (!item.isEmpty() && !items.contains(item)) {
                    items.add(item);
                }

                start = end + 1;
            }

            return items;
        } else {
            return items;
        }
    }

    public static void push(List<String> items, String item, int cap) {
        if (storable(item)) {
            items.remove(item);
            items.add(0, item);

            while (items.size() > Math.max(cap, 0)) {
                items.remove(items.size() - 1);
            }
        }
    }

    private static boolean storable(String item) {
        return item != null && !item.isEmpty() && item.indexOf(124) < 0;
    }
}
