package bep.hax.gui.theme;

import bep.hax.Bep;
import meteordevelopment.meteorclient.gui.GuiThemes;

public final class BepThemes {
    public static final String[] EXTRA = new String[]{
        "bep.hax.gui.theme.rail.RailTheme",
        "bep.hax.gui.theme.cards.CardsTheme",
        "bep.hax.gui.theme.compact.CompactTheme",
        "bep.hax.gui.theme.command.CommandTheme"
    };
    public static final String[] EXTRA_NAMES = new String[]{"BepHax Rail", "BepHax Cards", "BepHax Compact", "BepHax Command"};
    public static final String[] STYLES = new String[]{
        "bep.hax.gui.theme.panels.PanelsStyle",
        "bep.hax.gui.theme.rail.RailStyle",
        "bep.hax.gui.theme.cards.CardsStyle",
        "bep.hax.gui.theme.compact.CompactStyle",
        "bep.hax.gui.theme.command.CommandStyle"
    };

    private BepThemes() {
    }

    public static void register() {
        GuiThemes.add(new BepGuiTheme());

        for (String name : EXTRA) {
            try {
                GuiThemes.add(Class.forName(name).asSubclass(BepGuiTheme.class).getConstructor().newInstance());
            } catch (ClassNotFoundException ignored) {
                Bep.LOG.error("GUI theme {} is not part of this build", name);
            } catch (RuntimeException | LinkageError | ReflectiveOperationException createError) {
                throw new IllegalStateException("GUI theme " + name + " could not be created", createError);
            }
        }
    }
}
