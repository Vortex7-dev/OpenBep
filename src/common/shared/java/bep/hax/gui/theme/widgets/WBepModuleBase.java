package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.systems.modules.Module;

public abstract class WBepModuleBase extends WPressable implements BepWidget {
    protected final Module module;
    protected final String title;
    protected final Touch touch = new Touch();
    protected final Intro intro = new Intro();
    protected double active;
    protected double washOrigin = Double.NaN;
    protected double wash = 1.0;
    protected String hint;
    protected double hintWidth;
    private double pointerX = Double.NaN;

    protected WBepModuleBase(Module module, String title) {
        this.module = module;
        this.title = title;
        this.tooltip = module.description;
        this.active = module.isActive() ? 1.0 : 0.0;
    }

    public void onMouseMoved(double mouseX, double mouseY, double lastMouseX, double lastMouseY) {
        this.pointerX = mouseX;
    }

    protected void onPressed(int button) {
        if (button == 0) {
            BepStyle st = this.style();
            if (!this.module.isActive() && st.skin.wash && st.motion.washSeconds > 0.0) {
                this.washOrigin = this.pointerX;
                this.wash = 0.0;
            }

            this.module.toggle();
        } else if (button == 1) {
            BepPlatform.open(this.theme.moduleScreen(this.module));
        }
    }

    protected void measureHint() {
        BepGuiTheme theme = this.theme();
        this.hint = theme.showKeybinds.get() && this.module.keybind.isSet() ? this.module.keybind.toString() : null;
        this.hintWidth = this.hint == null ? 0.0 : theme.textWidth(this.hint);
    }

    protected void stepState() {
        BepStyle st = this.style();
        Motion m = this.motion();
        boolean on = this.module.isActive();
        this.touch.step(m, st.motion, this.hot(this.mouseOver), this.pressed, false);
        this.active = Ease.ramp(this.active, on ? 1.0 : 0.0, m.fadeDt(), st.motion.activeSeconds);
        this.wash = on ? Ease.ramp(this.wash, 1.0, m.moveDt(), st.motion.washSeconds) : 1.0;
    }
}
