package bep.hax.modules;

final class AnvilNamePolicy {
    private AnvilNamePolicy() {
    }

    static boolean valid(String name) {
        if (name != null && name.length() <= 50) {
            for (int i = 0; i < name.length(); i++) {
                char c = name.charAt(i);
                if (c < ' ' || c == 127 || c == 167) {
                    return false;
                }
            }

            return true;
        } else {
            return false;
        }
    }
}
