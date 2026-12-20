package bep.hax.modules;

// Adapted from Musheor-Addon (https://github.com/musheck/Musheor-Addon) by musheck, GPL-3.0-or-later.

import bep.hax.Bep;
import meteordevelopment.meteorclient.systems.modules.Module;

public class CoordHider extends Module {
    public CoordHider() {
        super(Bep.CATEGORY, "coord-hider", "Hides coordinates in the F3 debug screen and Xaero's minimap and world map.");
    }
}
