package bep.hax.util;

import meteordevelopment.meteorclient.utils.misc.Keybind;

public final class MouseBindRepair {
    private MouseBindRepair() {
    }

    public static boolean isMisread(Keybind bind, Keybind defaultBind) {
        if (!bind.isKey() && !bind.equals(defaultBind)) {
            int button = bind.getValue();
            return button == 0 || button == 1;
        } else {
            return false;
        }
    }
}
