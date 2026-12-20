package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepGuiTheme;
import bep.hax.gui.theme.BepLayer;
import bep.hax.gui.theme.BepPaint;
import bep.hax.gui.theme.BepPlatform;
import bep.hax.gui.theme.BepRender;
import bep.hax.gui.theme.BepWidget;
import bep.hax.gui.theme.Session;
import bep.hax.gui.theme.anim.Ease;
import bep.hax.gui.theme.anim.Expand;
import bep.hax.gui.theme.anim.Intro;
import bep.hax.gui.theme.anim.Motion;
import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.layout.PagePlace;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.MotionSpec;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WItem;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.utils.Utils;

public class WBepWindow extends WWindow implements BepWidget {
    private static final double[] PLACE = new double[2];
    private final Intro intro = new Intro();
    private final Expand expand = new Expand();
    private final Touch touch = new Touch();
    private double eased = 1.0;
    private boolean driven;
    private boolean revealing;
    private double line;

    public WBepWindow(WWidget icon, String title) {
        super(icon, title);
    }

    protected WHeader header(WWidget icon) {
        return new WBepWindow.WBepHeader(icon);
    }

    private boolean onScreen() {
        return this.parent != null && this.parent.parent == null;
    }

    private double visibleHeight() {
        return this.header.height + (this.height - this.header.height) * this.eased;
    }

    protected void onCalculateWidgetPositions() {
        if (this.id == null && !this.moved && this.onScreen() && BepPlatform.screen() instanceof TabScreen) {
            Session session = this.theme().session;
            PagePlace.place(
                Utils.getWindowWidth(),
                Utils.getWindowHeight(),
                session.insetLeft,
                session.insetTop,
                session.insetRight,
                session.insetBottom,
                this.width,
                this.height,
                PLACE
            );
            this.x = PLACE[0];
            this.y = PLACE[1];
        }

        super.onCalculateWidgetPositions();
    }

    public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (!this.visible) {
            return true;
        } else {
            BepGuiTheme theme = this.theme();
            BepStyle st = theme.style;
            MotionSpec spec = st.motion;
            Motion m = theme.motion;
            if (this.onScreen()) {
                theme.backdrop(renderer);
            }

            if (this.intro.kind < 0) {
                Session session = theme.session;
                this.intro.arm(m, spec, session.pageTime, session.pageFrame, session.pageFull, true, this.staggerAt(this.x, this.y), 0);
                this.revealing = this.intro.kind == 2 && spec.revealSeconds > 0.0 && this.expanded;
                this.expand.prime(this.expanded, this.revealing);
            }

            this.stepFold(m, spec);
            double visibleH = this.visibleHeight();
            boolean attention = this.dragging || mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + visibleH;
            this.touch.step(m, spec, attention, false, false);
            this.line = Ease.ramp(this.line, attention ? 1.0 : 0.0, m.moveDt(), spec.lineSeconds);
            double blur = theme.scale(st.geo.shadowBlur);
            double drop = theme.scale(st.geo.shadowDrop);
            double reach = 1.6 * blur + drop;
            boolean layer = BepLayer.begin(
                renderer, theme, this.x - reach, this.y - reach, this.width + 2.0 * reach, visibleH + 2.0 * reach, this.intro.alpha(m, spec)
            );
            BepPaint.windowShadow(
                this.sink(renderer),
                st,
                theme.tones,
                this.x,
                this.y,
                this.width,
                visibleH,
                theme.windowRadius(),
                blur,
                drop,
                this.touch.hover,
                (Boolean)theme.windowShadow.get()
            );
            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (layer) {
                BepLayer.end(renderer, theme);
            }

            return hidden;
        }
    }

    private void stepFold(Motion m, MotionSpec spec) {
        if (!this.expanded) {
            this.revealing = false;
        }

        double seconds = this.revealing ? spec.revealSeconds : spec.expandSeconds;
        this.driven = seconds > 0.0;
        if (!this.driven) {
            this.eased = this.animProgress;
        } else {
            if (!this.revealing || this.intro.started(m)) {
                this.expand.step(this.expanded, m.moveDt(), seconds);
            }

            this.eased = Ease.apply(this.revealing ? spec.revealCurve : spec.expandCurve, this.expand.p);
            this.animProgress = this.eased;
            if (this.expand.resting(this.expanded)) {
                this.revealing = false;
            }
        }
    }

    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        BepGuiTheme theme = this.theme();
        BepStyle st = theme.style;
        double radius = theme.windowRadius();
        BepRender.QuadSink s = this.sink(renderer);
        BepPaint.windowChrome(
            s,
            st,
            theme.tones,
            this.x,
            this.y,
            this.width,
            this.header.height,
            this.visibleHeight(),
            radius,
            theme.hairline(),
            this.touch.hover,
            this.expanded || this.eased > 0.0
        );
        if (st.skin.topLine) {
            BepPaint.accentLine(
                s,
                theme.tones,
                this.x + radius,
                this.y,
                this.width - 2.0 * radius,
                BepRender.hairline(theme.scale(2.0)),
                Ease.apply(st.motion.lineCurve, this.line)
            );
        }
    }

    private class WBepHeader extends WHeader implements BepWidget {
        private WLabel label;
        private WItem item;
        private boolean searched;

        public WBepHeader(WWidget icon) {
            super(icon);
        }

        public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            if (WBepWindow.this.driven) {
                WBepWindow.this.animProgress = Expand.drive(WBepWindow.this.eased, WBepWindow.this.expanded, delta);
            }

            boolean hidden = super.render(renderer, mouseX, mouseY, delta);
            if (WBepWindow.this.driven) {
                WBepWindow.this.animProgress = WBepWindow.this.eased;
            }

            return hidden;
        }

        public void calculateWidgetPositions() {
            super.calculateWidgetPositions();
            this.find();
            if (this.label != null && this.style().skin.titleLeft) {
                this.label.x = Math.round(this.cellOf(this.label).x + this.theme.scale(4.0));
            }
        }

        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            BepGuiTheme theme = this.theme();
            if (this.item != null && WBepWindow.this.id != null && theme.style.skin.iconTile && !theme.flat()) {
                double unit = theme.scale(1.0);
                double tile = theme.smallRadius();
                double clear = Math.ceil((theme.windowRadius() - tile) * (1.0 - Math.sqrt(0.5)));
                double left = Math.max(this.item.x - unit, this.x + clear);
                double top = Math.max(this.item.y - unit, this.y + clear);
                BepRender.fill(
                    this.sink(renderer),
                    left,
                    top,
                    this.item.x + this.item.width + unit - left,
                    this.item.y + this.item.height + unit - top,
                    tile,
                    15,
                    theme.tones.accentSoft
                );
            }
        }

        private void find() {
            if (!this.searched) {
                this.searched = true;

                for (Cell<?> cell : this.cells) {
                    this.take(cell.widget());
                    if (cell.widget() instanceof WContainer container) {
                        for (Cell<?> inner : container.cells) {
                            this.take(inner.widget());
                        }
                    }
                }
            }
        }

        private void take(WWidget widget) {
            if (this.label == null && widget instanceof WLabel found) {
                this.label = found;
            }

            if (this.item == null && widget instanceof WItem found) {
                this.item = found;
            }
        }

        private Cell<?> cellOf(WWidget widget) {
            for (Cell<?> cell : this.cells) {
                if (cell.widget() == widget) {
                    return cell;
                }

                if (cell.widget() instanceof WContainer container) {
                    for (Cell<?> inner : container.cells) {
                        if (inner.widget() == widget) {
                            return inner;
                        }
                    }
                }
            }

            throw new IllegalStateException("the title label is not in the window's header");
        }
    }
}
