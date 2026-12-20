package bep.hax;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

public final class BaritoneSupport {
    private static Boolean present;

    private BaritoneSupport() {
    }

    public static boolean isPresent() {
        if (present == null) {
            present = detect();
        }

        return present;
    }

    private static boolean detect() {
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            String id = mod.getMetadata().getId();
            if (id.equals("baritone") || id.startsWith("baritone-")) {
                return true;
            }
        }

        return BaritoneSupport.class.getClassLoader().getResource("baritone/api/BaritoneAPI.class") != null;
    }
}
