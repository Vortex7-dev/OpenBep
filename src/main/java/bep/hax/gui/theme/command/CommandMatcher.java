package bep.hax.gui.theme.command;

public final class CommandMatcher {
    public static final int PREFIX = 0;
    public static final int WORD = 1;
    public static final int SUBSTRING = 2;
    public static final int SUBSEQUENCE = 3;
    public static final int NONE = 4;

    private CommandMatcher() {
    }

    public static void match(String query, String title, String[] aliases, CommandMatcher.Match out) {
        out.alias = -1;
        out.kind = kind(query, title, out);
        if (aliases != null) {
            for (int i = 0; i < aliases.length && out.kind > 0; i++) {
                if (kind(query, aliases[i], null) < out.kind) {
                    out.kind = kind(query, aliases[i], out);
                    out.alias = i;
                }
            }
        }
    }

    private static int kind(String query, String name, CommandMatcher.Match range) {
        if (range != null) {
            range.from = range.to = 0;
        }

        if (name == null) {
            return 4;
        } else {
            int n = query.length();
            if (n == 0) {
                return 0;
            } else if (n > name.length()) {
                return 4;
            } else if (name.regionMatches(true, 0, query, 0, n)) {
                return found(range, 0, n, 0);
            } else {
                int inside = -1;

                for (int i = 1; i + n <= name.length(); i++) {
                    if (name.regionMatches(true, i, query, 0, n)) {
                        if (wordStart(name, i)) {
                            return found(range, i, i + n, 1);
                        }

                        if (inside < 0) {
                            inside = i;
                        }
                    }
                }

                if (inside >= 0) {
                    return found(range, inside, inside + n, 2);
                } else {
                    return subsequence(query, name) ? 3 : 4;
                }
            }
        }
    }

    private static int found(CommandMatcher.Match range, int from, int to, int kind) {
        if (range != null) {
            range.from = from;
            range.to = to;
        }

        return kind;
    }

    private static boolean wordStart(String name, int i) {
        char before = name.charAt(i - 1);
        char at = name.charAt(i);
        return !Character.isLetterOrDigit(before) || Character.isLowerCase(before) && Character.isUpperCase(at);
    }

    private static boolean subsequence(String query, String name) {
        int q = 0;

        for (int i = 0; i < name.length() && q < query.length(); i++) {
            if (same(name.charAt(i), query.charAt(q))) {
                q++;
            }
        }

        return q == query.length();
    }

    private static boolean same(char a, char b) {
        if (a == b) {
            return true;
        } else {
            char upperA = Character.toUpperCase(a);
            char upperB = Character.toUpperCase(b);
            return upperA == upperB || Character.toLowerCase(upperA) == Character.toLowerCase(upperB);
        }
    }

    public static int rank(int[] kinds, int count, int[] out) {
        int written = 0;

        for (int kind = 0; kind < 4; kind++) {
            for (int i = 0; i < count; i++) {
                if (kinds[i] == kind) {
                    out[written++] = i;
                }
            }
        }

        return written;
    }

    public static final class Match {
        public int kind = 4;
        public int alias = -1;
        public int from;
        public int to;

        public Match() {
        }
    }
}
