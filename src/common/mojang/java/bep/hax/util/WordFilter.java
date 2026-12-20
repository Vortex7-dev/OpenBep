package bep.hax.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WordFilter {
    private static volatile WordFilter.Rules rules;
    private static volatile int revision;

    private WordFilter() {
    }

    public static void configure(List<String> entries, boolean wholeWords, boolean dropMessages, Set<WordFilter.Surface> surfaces) {
        Map<String, String> replacements = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (String entry : entries) {
            if (entry != null) {
                int sep = entry.indexOf(61);
                String word = (sep < 0 ? entry : entry.substring(0, sep)).trim();
                if (!word.isEmpty()) {
                    replacements.putIfAbsent(word, sep < 0 ? "" : entry.substring(sep + 1).trim());
                }
            }
        }

        if (!replacements.isEmpty() && !surfaces.isEmpty()) {
            List<String> words = new ArrayList<>(replacements.keySet());
            words.sort(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
            StringBuilder regex = new StringBuilder("(?<!\u00a7)");
            if (wholeWords) {
                regex.append("(?:(?<![\\p{L}\\p{N}_])|(?<=\u00a7.))");
            }

            regex.append("(?:");

            for (int i = 0; i < words.size(); i++) {
                if (i > 0) {
                    regex.append('|');
                }

                regex.append(Pattern.quote(words.get(i)));
            }

            regex.append(')');
            if (wholeWords) {
                regex.append("(?![\\p{L}\\p{N}_])");
            }

            Pattern pattern = Pattern.compile(regex.toString(), 66);
            rules = new WordFilter.Rules(pattern, replacements, EnumSet.copyOf(surfaces), dropMessages);
            revision++;
        } else {
            disable();
        }
    }

    public static void disable() {
        rules = null;
        revision++;
    }

    public static int revision() {
        return revision;
    }

    public static boolean active(WordFilter.Surface surface) {
        WordFilter.Rules r = rules;
        return r != null && r.surfaces.contains(surface);
    }

    public static String apply(WordFilter.Surface surface, String text) {
        WordFilter.Rules r = rules;
        if (r != null && text != null && !text.isEmpty() && r.surfaces.contains(surface)) {
            Matcher m = r.pattern.matcher(text);
            if (!m.find()) {
                return text;
            } else {
                StringBuilder out = new StringBuilder(text.length());
                int last = 0;

                do {
                    out.append(text, last, m.start());
                    String replacement = replacement(r, m.group());
                    out.append(replacement);
                    last = m.end();
                    if (replacement.isEmpty() && last < text.length() && text.charAt(last) == ' ' && (out.isEmpty() || out.charAt(out.length() - 1) == ' ')) {
                        last++;
                    }
                } while (m.find());

                out.append(text, last, text.length());
                return out.toString();
            }
        } else {
            return text;
        }
    }

    public static boolean drops(WordFilter.Surface surface, String text) {
        WordFilter.Rules r = rules;
        if (r != null && r.dropMessages && text != null && r.surfaces.contains(surface)) {
            Matcher m = r.pattern.matcher(text);

            while (m.find()) {
                if (replacement(r, m.group()).isEmpty()) {
                    return true;
                }
            }

            return false;
        } else {
            return false;
        }
    }

    private static String replacement(WordFilter.Rules r, String matched) {
        String replacement = r.replacements.get(matched);
        return replacement != null ? replacement : "";
    }

    private record Rules(Pattern pattern, Map<String, String> replacements, Set<WordFilter.Surface> surfaces, boolean dropMessages) {
    }

    public static enum Surface {
        CHAT,
        DIRECT_MESSAGES,
        NAMETAGS,
        SIGNS;

        private Surface() {
        }
    }
}
