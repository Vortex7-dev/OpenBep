package bep.hax.gui.theme;

import bep.hax.gui.theme.anim.Touch;
import bep.hax.gui.theme.style.BepStyle;
import bep.hax.gui.theme.style.Geometry;
import bep.hax.gui.theme.style.Skin;
import bep.hax.gui.theme.style.Tones;
import meteordevelopment.meteorclient.utils.render.color.Color;

public final class BepPaint {
    private static final Color FILL = new Color();
    private static final Color EDGE = new Color();
    private static final Color RING = new Color();
    private static final Color MIX = new Color();
    private static final Color UNDER = new Color();
    private static final Color WELL = new Color(0, 0, 0, 40);

    private BepPaint() {
    }

    public static Color over(Color out, Color top, Color bottom) {
        double ta = top.a / 255.0;
        double ba = bottom.a / 255.0 * (1.0 - ta);
        double a = ta + ba;
        return a <= 0.0
            ? out.set(bottom.r, bottom.g, bottom.b, 0)
            : out.set(
                (int)Math.round((top.r * ta + bottom.r * ba) / a),
                (int)Math.round((top.g * ta + bottom.g * ba) / a),
                (int)Math.round((top.b * ta + bottom.b * ba) / a),
                (int)Math.round(a * 255.0)
            );
    }

    public static void control(
        BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double radius, double line, Touch touch, int corners
    ) {
        double r = t.flat ? 0.0 : radius;
        BepColor.mix(FILL, t.control, t.controlHover, touch.hover);
        BepColor.mix(FILL, FILL, t.controlPress, touch.press);
        double ring = corners == 15 ? touch.focus : 0.0;
        switch (st.skin.control) {
            case Outlined:
                BepColor.mix(EDGE, t.outline, t.outlineHover, touch.hover);
                BepColor.mix(EDGE, EDGE, t.outlinePress, touch.focus);
                BepRender.panel(s, x, y, w, h, r, line, corners, FILL, over(EDGE, EDGE, FILL));
                halo(s, t, x, y, w, h, r, line, corners, ring);
                break;
            case Filled:
                if (touch.focus > 0.0) {
                    BepColor.fade(EDGE, t.outlinePress, touch.focus);
                    BepRender.panel(s, x, y, w, h, r, line, corners, FILL, over(EDGE, EDGE, FILL));
                    halo(s, t, x, y, w, h, r, line, corners, ring);
                } else {
                    BepRender.fill(s, x, y, w, h, r, corners, FILL);
                }
                break;
            case Underlined:
                BepColor.mix(EDGE, t.outline, t.outlinePress, touch.focus);
                rect(s, x, y, w, h - line, FILL);
                rect(s, x, y + h - line, w, line, over(EDGE, EDGE, FILL));
        }
    }

    public static void ghost(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, Touch touch) {
        double amount = Math.max(touch.hover, touch.press);
        if (!(amount <= 0.0)) {
            BepColor.mix(FILL, t.controlHover, t.controlPress, touch.press);
            BepRender.fill(s, x, y, w, h, t.flat ? 0.0 : radius, 15, BepColor.fade(FILL, FILL, amount));
        }
    }

    public static void popup(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line, int corners) {
        BepRender.panel(s, x, y, w, h, t.flat ? 0.0 : radius, line, corners, t.popup, over(EDGE, t.outline, t.popup));
    }

    public static void alarm(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line, double amount, boolean edged) {
        if (!(amount <= 0.0)) {
            double r = t.flat ? 0.0 : radius;
            tintOf(FILL, t.minus, 46.0 * Math.min(amount, 1.0));
            if (edged) {
                tintOf(EDGE, t.minus, 110.0 * Math.min(amount, 1.0));
                BepRender.panel(s, x, y, w, h, r, line, 15, FILL, over(EDGE, EDGE, FILL));
            } else {
                BepRender.fill(s, x, y, w, h, r, 15, FILL);
            }
        }
    }

    public static void sign(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double unit, boolean plus, Color color) {
        double bar = BepRender.hairline(2.0 * unit);
        double r = t.flat ? 0.0 : bar / 2.0;
        double by = y + BepRender.snap((h - bar) / 2.0);
        BepRender.fill(s, x, by, w, bar, r, 15, color);
        if (plus) {
            double bx = x + BepRender.snap((w - bar) / 2.0);
            BepRender.fill(s, bx, y, bar, by - y, r, 3, color);
            BepRender.fill(s, bx, by + bar, bar, y + h - by - bar, r, 12, color);
        }
    }

    public static void swatch(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line, Color color) {
        BepRender.panel(s, x, y, w, h, t.flat ? 0.0 : radius, line, 15, color, over(EDGE, t.outline, color));
    }

    public static void row(
        BepRender.QuadSink s,
        BepStyle st,
        Tones t,
        double x,
        double y,
        double w,
        double h,
        double radius,
        double hover,
        double press,
        double tint,
        double washLeft,
        double washWidth
    ) {
        double r = t.flat ? 0.0 : radius;
        int corners = st.skin.row == Skin.Row.Rule ? 10 : 15;
        BepColor.fade(UNDER, t.rowHover, hover);
        BepColor.fade(MIX, t.rowActive, tint);
        if (MIX.a > 0 && washWidth < w) {
            double left = Math.max(washLeft, x);
            double right = Math.min(washLeft + washWidth, x + w);
            int ends = (left - x < 0.5 ? 5 : 0) | (x + w - right < 0.5 ? 10 : 0);
            BepRender.fill(s, x, y, w, h, r, corners, UNDER);
            BepRender.fill(s, left, y, right - left, h, r, corners & ends, MIX);
        } else {
            BepRender.fill(s, x, y, w, h, r, corners, over(FILL, MIX, UNDER));
        }

        if (press > 0.0) {
            double inset = Math.max(1L, Math.round(r * 0.2929));
            rect(s, x + inset, y + inset, w - 2.0 * inset, h - 2.0 * inset, BepColor.fade(MIX, t.pressShade, press));
        }
    }

    public static void card(
        BepRender.QuadSink s,
        Tones t,
        double x,
        double y,
        double w,
        double h,
        double radius,
        double line,
        double hover,
        double press,
        double tint,
        double washLeft,
        double washWidth
    ) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            double r = t.flat ? 0.0 : radius;
            BepColor.mix(UNDER, t.control, t.controlHover, hover);
            BepColor.mix(UNDER, UNDER, t.controlPress, press);
            BepColor.fade(MIX, t.rowActive, tint);
            boolean spreading = MIX.a > 0 && washWidth < w;
            Color body = spreading ? UNDER : over(FILL, MIX, UNDER);
            BepColor.fade(EDGE, t.outlineHover, Math.min(Math.max(Math.max(hover, tint), 0.0), 1.0));
            if (EDGE.a > 0) {
                BepRender.panel(s, x, y, w, h, r, line, 15, body, over(EDGE, EDGE, body));
            } else {
                BepRender.fill(s, x, y, w, h, r, 15, body);
            }

            if (spreading) {
                double left = Math.max(washLeft, x + line);
                double right = Math.min(washLeft + washWidth, x + w - line);
                if (!(right <= left) && !(h <= 2.0 * line)) {
                    int ends = (left - x - line < 0.5 ? 5 : 0) | (x + w - line - right < 0.5 ? 10 : 0);
                    BepRender.fill(s, left, y + line, right - left, h - 2.0 * line, Math.max(0.0, r - line), ends, MIX);
                }
            }
        }
    }

    public static void indicator(
        BepRender.QuadSink s,
        BepStyle st,
        Tones t,
        double x,
        double y,
        double w,
        double h,
        double unit,
        double active,
        boolean showBar,
        boolean showDot,
        double dotX
    ) {
        double amount = active > 0.0 ? Math.min(active, 1.0) : 0.0;
        switch (st.skin.row) {
            case Tint:
                if (showBar && amount > 0.0) {
                    double bw = BepRender.hairline(st.geo.barWidth * unit);
                    double bh = (h - 2.0 * st.geo.rowPad * unit) * amount;
                    double bx = x + BepRender.snap(2.0 * unit);
                    double by = y + (h - bh) / 2.0;
                    if (t.flat) {
                        rect(s, bx, by, bw, bh, t.accent);
                    } else if (bh > 0.0) {
                        s.quad(bx, by, bw, bh, t.accent2, t.accent2, t.accent, t.accent);
                    }
                }

                if (showDot) {
                    double d = st.geo.dotSize * unit;
                    BepColor.mix(MIX, t.dotOff, t.accent, amount);
                    if (t.flat) {
                        rect(s, dotX, y + (h - d) / 2.0, d, d, MIX);
                    } else {
                        s.disc(dotX, y + (h - d) / 2.0, d, MIX);
                    }
                }
                break;
            case Rule:
                if (showBar) {
                    rect(s, x, y, BepRender.hairline(2.0 * unit), h * amount, t.accent);
                }

                if (showDot) {
                    double d = BepRender.snap(5.0 * unit);
                    rect(s, dotX, y + BepRender.snap((h - d) / 2.0), d, d, BepColor.mix(MIX, t.dotOff, t.accent, amount));
                }
        }
    }

    public static void toggle(
        BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double on, double knob, Touch touch, double line
    ) {
        double amount = on > 0.0 ? Math.min(on, 1.0) : 0.0;
        switch (st.skin.toggle) {
            case Switch:
                BepRender.pill(s, x, y, w, h, BepColor.mix(FILL, t.checkOff, t.checkOn, amount), t.flat, t.faded);
                double inset = st.geo.knobInset * line;
                double d = h - 2.0 * inset;
                if (d <= 0.0) {
                    return;
                }

                double kx = x + inset + (w - 2.0 * inset - d) * knob;
                double ky = y + inset;
                double stretch = d * 0.2 * touch.press;
                double reach = knob < 0.5 ? stretch : -stretch;
                BepColor.mix(MIX, t.knobOff, t.onCheck, amount);
                if (t.flat) {
                    rect(s, Math.min(kx, kx + reach), ky, d + stretch, d, MIX);
                    return;
                }

                if (touch.hover > 0.0) {
                    double glow = d * 1.5;
                    s.disc(kx + (d - glow) / 2.0, ky + (d - glow) / 2.0, glow, BepColor.fade(RING, t.accentHalo, touch.hover));
                }

                s.disc(kx, ky, d, MIX);
                if (stretch > 0.0) {
                    s.disc(kx + reach, ky, d, MIX);
                }
                break;
            case Box:
                BepColor.mix(EDGE, t.checkOff, t.checkOn, amount);
                BepColor.mix(EDGE, EDGE, t.checkOn, 0.5 * touch.hover);
                BepRender.outline(s, x, y, w, h, 0.0, line, 0, EDGE);
                if (amount > 0.0) {
                    double mark = Math.min(w, h) * 0.5 * amount;
                    rect(s, x + line, y + line, w - 2.0 * line, h - 2.0 * line, BepColor.fade(FILL, t.checkOn, amount));
                    rect(s, x + (w - mark) / 2.0, y + (h - mark) / 2.0, mark, mark, t.onCheck);
                }
        }
    }

    public static double toggleAspect(BepStyle st) {
        return st.skin.toggle == Skin.Toggle.Box ? 1.0 : st.geo.toggleAspect;
    }

    public static void sliderHandle(BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double d, Touch touch) {
        double amount = Math.min(Math.max(touch.hover, touch.press), 1.0);
        double cx = x + d / 2.0;
        double cy = y + d / 2.0;
        BepColor.mix(FILL, t.handle, t.handleHover, touch.hover);
        BepColor.mix(FILL, FILL, t.handlePress, touch.press);
        if (t.flat) {
            rect(s, x, y, d, d, FILL);
        } else if (st.geo.smallRadiusCap <= 0.0) {
            double size = BepRender.snap(d * (1.0 + 0.15 * amount));
            double at = BepRender.snap((size - d) / 2.0);
            rect(s, x - at, y - at, size, size, FILL);
        } else {
            if (amount > 0.0) {
                double glow = d * 1.6;
                s.disc(cx - glow / 2.0, cy - glow / 2.0, glow, BepColor.fade(RING, t.accentHalo, amount));
            }

            double size = d * (1.0 + 0.15 * amount);
            s.disc(cx - size / 2.0, cy - size / 2.0, size, FILL);
        }
    }

    public static void sliderTrack(BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double filled) {
        double r = !t.flat && !(st.geo.smallRadiusCap <= 0.0) ? h / 2.0 : 0.0;
        double fw = Math.min(filled, w);
        BepRender.fill(s, x, y, w, h, r, 15, t.sliderRight);
        if (t.flat) {
            rect(s, x, y, fw, h, t.sliderLeft);
        } else {
            BepRender.fillGradient(s, x, y, fw, h, r, 15, t.sliderLeft, t.accent2, t.accent2, t.sliderLeft);
        }
    }

    public static void windowChrome(
        BepRender.QuadSink s,
        BepStyle st,
        Tones t,
        double x,
        double y,
        double w,
        double headerH,
        double visibleH,
        double radius,
        double line,
        double hover,
        boolean open
    ) {
        if (!(w <= 0.0) && !(visibleH <= 0.0)) {
            Skin.Header kind = st.skin.header;
            double head = open ? Math.min(headerH, visibleH) : visibleH;
            double own = kind == Skin.Header.Bare ? 0.0 : head;
            boolean divided = open && kind != Skin.Header.Flat && visibleH - head >= Math.max(line, t.flat ? 0.0 : radius);
            BepColor.mix(EDGE, t.outline, t.accentEdge, hover);
            if (t.flat) {
                rect(s, x, y, w, own, t.header);
                rect(s, x, y + own, w, visibleH - own, t.window);
                if (divided) {
                    rect(s, x, y + head, w, line, t.divider);
                }

                BepRender.outline(s, x, y, w, visibleH, 0.0, line, 0, EDGE);
            } else {
                if (own > 0.0) {
                    BepRender.panelBand(
                        s, x, y, w, visibleH, radius, line, 15, y, y + own, t.headerTL, t.headerTR, t.headerBR, t.headerBL, over(RING, EDGE, t.headerTR)
                    );
                }

                if (visibleH > own) {
                    BepRender.panelBand(
                        s, x, y, w, visibleH, radius, line, 15, y + own, y + visibleH, t.bodyTL, t.bodyTR, t.bodyBR, t.bodyBL, over(RING, EDGE, t.bodyTR)
                    );
                }

                if (divided) {
                    rect(s, x + line, y + head, w - 2.0 * line, line, t.divider);
                }
            }
        }
    }

    public static void frame(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            if (t.flat) {
                rect(s, x, y, w, h, t.window);
                BepRender.outline(s, x, y, w, h, 0.0, line, 0, t.outline);
            } else {
                BepRender.panelBand(s, x, y, w, h, radius, line, 15, y, y + h, t.bodyTL, t.bodyTR, t.bodyBR, t.bodyBL, over(RING, t.outline, t.bodyTR));
            }
        }
    }

    public static void well(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, int corners) {
        BepRender.fill(s, x, y, w, h, t.flat ? 0.0 : radius, corners, WELL);
    }

    public static void rule(BepRender.QuadSink s, Tones t, double x, double y, double w, double h) {
        rect(s, x, y, w, h, t.divider);
    }

    public static void dock(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double line, boolean ruleLeft) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            double rule = Math.min(line, w);
            rect(s, ruleLeft ? x + rule : x, y, w - rule, h, t.window);
            rect(s, ruleLeft ? x : x + w - rule, y, rule, h, over(EDGE, t.outline, t.window));
        }
    }

    public static void strip(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double line, double hover, double press) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            double rule = Math.min(line, h);
            BepColor.fade(MIX, t.rowHover, hover);
            over(FILL, MIX, t.header);
            rect(s, x, y, w, h - rule, FILL);
            rect(s, x, y + h - rule, w, rule, over(EDGE, t.divider, FILL));
            if (press > 0.0) {
                rect(s, x, y, w, h - rule, BepColor.fade(MIX, t.pressShade, press));
            }
        }
    }

    public static void selection(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double unit, double amount) {
        if (!(amount <= 0.0) && !(w <= 0.0) && !(h <= 0.0)) {
            double a = Math.min(amount, 1.0);
            selection(s, t, x, y, w, h, radius, unit, a, BepColor.fade(FILL, t.accentSoft, a));
        }
    }

    public static void selection(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double unit, double amount, double plate) {
        if (!(amount <= 0.0) && !(w <= 0.0) && !(h <= 0.0)) {
            double a = Math.min(amount, 1.0);
            selection(s, t, x, y, w, h, radius, unit, a, tintOf(FILL, t.accent, Math.min(Math.max(plate, 0.0), 255.0) * a));
        }
    }

    private static void selection(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double unit, double a, Color plate) {
        double r = t.flat ? 0.0 : radius;
        double bw = BepRender.hairline(3.0 * unit);
        double bh = BepRender.snap(h * 0.6);
        BepRender.fill(s, x, y, w, h, r, 15, plate);
        BepRender.fill(s, x, y + BepRender.snap((h - bh) / 2.0), bw, bh, t.flat ? 0.0 : bw / 2.0, 10, BepColor.fade(MIX, t.accent, a));
    }

    public static void windowShadow(
        BepRender.QuadSink s,
        BepStyle st,
        Tones t,
        double x,
        double y,
        double w,
        double h,
        double radius,
        double blur,
        double drop,
        double hover,
        boolean shadow
    ) {
        if (!t.flat && shadow && !(blur <= 0.0)) {
            double attention = hover > 0.0 ? Math.min(hover, 1.0) : 0.0;
            BepRender.shadow(s, x, y, w, h, radius, blur, drop, BepColor.fade(MIX, t.shadow, 0.6 + 0.4 * attention));
            if (st.skin.bloom) {
                BepRender.shadow(s, x, y, w, h, radius, blur * 1.6, 0.0, BepColor.fade(MIX, t.glow, attention));
            }
        }
    }

    public static void accentLine(BepRender.QuadSink s, Tones t, double x, double y, double w, double thickness, double reach) {
        if (!t.flat) {
            BepRender.lightLine(s, x, y, w, thickness, reach, t.accent, t.accent2);
        }
    }

    public static void tabIndicator(
        BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double radius, double unit, double reach
    ) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            double r = t.flat ? 0.0 : radius;
            double rule = BepRender.hairline(2.0 * unit);
            switch (st.skin.tab) {
                case PlateUnderline:
                    BepRender.fill(s, x, y, w, h, r, 15, t.accentSoft);
                    underline(s, t, x + r, y + h - rule, w - 2.0 * r, rule);
                    break;
                case Underline:
                    underline(s, t, x, y + h - rule, w * Math.min(Math.max(reach, 0.0), 1.0), rule);
                    break;
                case SideBar:
                    BepRender.fill(s, x, y, w, h, r, 10, t.accentSoft);
                    BepRender.fill(s, x, y, BepRender.hairline(3.0 * unit), h, r, 10, t.accent);
                    break;
                case Rule:
                    rect(s, x, y + h - rule, w, rule, t.accent);
                    break;
                case Segment:
                    BepRender.pill(s, x, y, w, h, t.accent, t.flat, t.faded);
            }
        }
    }

    public static void tabBar(BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double radius, double line) {
        Geometry.TabAnchor anchor = st.geo.tabAnchor;
        if (st.geo.tabFill == Geometry.TabFill.Stretch) {
            rect(s, x, y, w, h, t.popup);
            switch (anchor) {
                case Top:
                    rect(s, x, y + h - line, w, line, t.divider);
                    break;
                case Bottom:
                    rect(s, x, y, w, line, t.divider);
                    break;
                case Left:
                    rect(s, x + w - line, y, line, h, t.divider);
            }
        } else {
            byte cornerCode;
            if (st.geo.tabMargin > 0.0) {
                cornerCode = 15;
            } else {
                switch (anchor) {
                    case Top:
                        cornerCode = 12;
                        break;
                    case Bottom:
                        cornerCode = 3;
                        break;
                    case Left:
                        cornerCode = 10;
                        break;
                    default:
                        throw new MatchException(null, null);
                }
            }

            int corners = cornerCode;
            popup(s, t, x, y, w, h, radius, line, corners);
        }
    }

    public static void tabHover(BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double radius, double unit, double hover) {
        if (!(hover <= 0.0)) {
            double amount = Math.min(hover, 1.0);
            BepRender.fill(s, x, y, w, h, t.flat ? 0.0 : radius, 15, BepColor.fade(FILL, t.rowHover, amount));
            if (st.skin.tab == Skin.Tab.Underline) {
                double rule = BepRender.hairline(2.0 * unit);
                rect(s, x, y + h - rule, w * amount, rule, t.accentEdge);
            }
        }
    }

    public static Color tabInk(Color out, BepStyle st, Tones t, double hover, double selected) {
        BepColor.mix(out, t.textDim, t.text, hover);
        return BepColor.mix(out, out, st.skin.tab == Skin.Tab.Segment ? t.onAccent : t.title, selected);
    }

    public static void separator(
        BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, double textStart, double textEnd, double line
    ) {
        double ly = y + BepRender.snap((h - line) / 2.0);
        boolean labelled = textEnd > textStart;
        double right = x + w;
        switch (st.skin.separator) {
            case LabelRule:
                double start = labelled ? textEnd : x;
                rect(s, start, ly, right - start, line, t.sepCenter);
                break;
            case Fade:
                double leftEnd = labelled ? textStart : x + w / 2.0;
                double rightStart = labelled ? textEnd : x + w / 2.0;
                if (t.flat) {
                    rect(s, x, ly, leftEnd - x, line, t.sepCenter);
                    rect(s, rightStart, ly, right - rightStart, line, t.sepCenter);
                } else {
                    if (leftEnd > x) {
                        s.quad(x, ly, leftEnd - x, line, t.sepEdge, t.sepCenter, t.sepCenter, t.sepEdge);
                    }

                    if (right > rightStart) {
                        s.quad(rightStart, ly, right - rightStart, line, t.sepCenter, t.sepEdge, t.sepEdge, t.sepCenter);
                    }
                }
        }
    }

    public static double separatorLabelX(BepStyle st, double x, double w, double textWidth) {
        return st.skin.separator == Skin.Separator.Fade ? x + BepRender.snap((w - textWidth) / 2.0) : x;
    }

    public static void verticalSeparator(BepRender.QuadSink s, Tones t, double x, double y, double w, double h) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            if (t.flat) {
                rect(s, x, y, w, h, t.sepCenter);
            } else {
                double half = h / 2.0;
                s.quad(x, y, w, half, t.sepEdge, t.sepEdge, t.sepCenter, t.sepCenter);
                s.quad(x, y + half, w, h - half, t.sepCenter, t.sepCenter, t.sepEdge, t.sepEdge);
            }
        }
    }

    public static void scrollThumb(BepRender.QuadSink s, BepStyle st, Tones t, double x, double y, double w, double h, Touch touch) {
        BepColor.mix(FILL, t.scrollbar, t.scrollbarHover, touch.hover);
        BepColor.mix(FILL, FILL, t.scrollbarPress, touch.press);
        BepRender.fill(s, x, y, w, h, !t.flat && !(st.geo.smallRadiusCap <= 0.0) ? w / 2.0 : 0.0, 15, FILL);
    }

    public static void focusRing(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line, double amount) {
        halo(s, t, x, y, w, h, radius, line, 15, amount);
    }

    public static void chip(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double hover, double selected) {
        BepColor.mix(FILL, t.control, t.controlHover, hover);
        BepColor.mix(FILL, FILL, t.accent, selected);
        BepRender.pill(s, x, y, w, h, FILL, t.flat, t.faded);
    }

    private static void halo(BepRender.QuadSink s, Tones t, double x, double y, double w, double h, double radius, double line, int corners, double amount) {
        if (!t.flat && !(amount <= 0.0)) {
            double gap = 2.0 * line;
            BepRender.outline(s, x - gap, y - gap, w + 2.0 * gap, h + 2.0 * gap, radius + gap, line, corners, BepColor.fade(RING, t.accentHalo, amount));
        }
    }

    public static void underline(BepRender.QuadSink s, Tones t, double x, double y, double w, double h) {
        if (!(w <= 0.0) && !(h <= 0.0)) {
            if (t.flat) {
                s.quad(x, y, w, h, t.accent);
            } else {
                s.quad(x, y, w, h, t.accent, t.accent2, t.accent2, t.accent);
            }
        }
    }

    private static Color tintOf(Color out, Color base, double alpha) {
        return out.set(base.r, base.g, base.b, (int)Math.round(alpha * base.a / 255.0));
    }

    private static void rect(BepRender.QuadSink s, double x, double y, double w, double h, Color color) {
        if (!(w <= 0.0) && !(h <= 0.0) && color.a > 0) {
            s.quad(x, y, w, h, color);
        }
    }
}
