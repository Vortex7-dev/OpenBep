package bep.hax.gui.theme;

import bep.hax.gui.theme.layout.KeyEcho;
import bep.hax.gui.theme.style.Geometry;
import bep.hax.gui.theme.widgets.WBepBrand;
import bep.hax.gui.theme.widgets.WBepInset;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.Tabs;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import org.jspecify.annotations.NonNull;

public abstract class BepModulesScreen extends TabScreen {
    protected final BepGuiTheme bepTheme;
    private final KeyEcho keyEcho = new KeyEcho();
    protected WWidget help;
    private WWidget brand;

    protected BepModulesScreen(BepGuiTheme theme) {
        super(theme, (Tab)Tabs.get().getFirst());
        this.bepTheme = theme;
    }

    public final void initWidgets() {
        this.build();
        if ((Boolean)this.bepTheme.modulesHelpText.get()) {
            BepModulesScreen.WCorner corner = (BepModulesScreen.WCorner)this.add(new BepModulesScreen.WCorner(false)).bottom().widget();
            WVerticalList lines = (WVerticalList)corner.add(this.theme.verticalList()).widget();
            lines.add(this.theme.label("Left click - Toggle module"));
            lines.add(this.theme.label("Right click - Open module settings"));
            this.help = corner;
        }

        if (!this.bepTheme.style.geo.barBrand) {
            BepModulesScreen.WCorner corner = (BepModulesScreen.WCorner)this.add(new BepModulesScreen.WCorner(true)).bottom().right().widget();
            corner.add(new WBepBrand());
            this.brand = corner;
        }
    }

    protected void init() {
        super.init();
        this.refresh();
        this.invalidate();
    }

    public double helpHeight() {
        if (this.help == null) {
            return 0.0;
        } else {
            this.help.calculateSize();
            return this.help.height;
        }
    }

    public double bottomReserve() {
        double corner = this.helpHeight();
        if (this.brand != null) {
            this.brand.calculateSize();
            corner = Math.max(corner, this.brand.height);
        }

        return this.barBelow() + corner;
    }

    private double barBelow() {
        Session session = this.bepTheme.session;
        return this.bepTheme.style.geo.tabAnchor == Geometry.TabAnchor.Bottom ? session.barThickness : session.insetBottom;
    }

    protected abstract void build();

    protected abstract void refresh();

    protected abstract void focusSearch();

    protected boolean onKey(int key, int mods, boolean repeat) {
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.locked) {
            return false;
        } else if (this.keyEcho.pressed(keyCode)) {
            return true;
        } else if (this.onKey(keyCode, modifiers, false)) {
            return true;
        } else if (BepPlatform.ctrlOnly(modifiers) && keyCode == 70) {
            this.focusSearch();
            return true;
        } else {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    public boolean keyRepeated(int keyCode, int scanCode, int modifiers) {
        if (!this.locked && this.onKey(keyCode, modifiers, true)) {
            this.keyEcho.repeated(keyCode);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        this.keyEcho.released();
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    public boolean toClipboard() {
        return NbtUtils.toClipboard(Modules.get());
    }

    public boolean fromClipboard() {
        return NbtUtils.fromClipboard(Modules.get());
    }

    public void reload() {
    }

    private class WCorner extends WBepInset {
        private final boolean right;

        WCorner(boolean right) {
            super(8.0);
            this.right = right;
        }

        protected void onCalculateWidgetPositions() {
            Session session = BepModulesScreen.this.bepTheme.session;
            this.x = Math.round(this.x + (this.right ? -session.insetRight : session.insetLeft));
            this.y = Math.round(this.y - BepModulesScreen.this.barBelow());
            super.onCalculateWidgetPositions();
        }
    }
}
