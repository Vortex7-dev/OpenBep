package bep.hax.util;

import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

public final class MeteorFontReplay {
    public static final double METEOR_HEIGHT_PER_SCALE = 18.666666666666668;
    private final List<MeteorFontReplay.Run> runs = new ArrayList<>();
    private final Color color = new Color();
    private final StringBuilder current = new StringBuilder();
    private final FormattedCharSink sink = this::acceptCodePoint;
    private int runCount;
    private int defaultRgb;
    private int currentRgb;
    private boolean currentBold;

    public MeteorFontReplay() {
    }

    public static boolean replayAfterGui() {
        Screen screen = Minecraft.getInstance().gui.screen();
        return screen == null || screen instanceof ChatScreen;
    }

    public double renderLine(TextRenderer renderer, FormattedCharSequence text, int defaultRgb, int alpha, double x, double y) {
        this.runCount = 0;
        this.current.setLength(0);
        this.defaultRgb = defaultRgb;
        this.currentRgb = Integer.MIN_VALUE;
        this.currentBold = false;
        text.accept(this.sink);
        if (this.current.length() > 0) {
            this.pushRun();
        }

        double boldOffset = renderer.getHeight(false) / 9.0;
        double penX = x;

        for (int i = 0; i < this.runCount; i++) {
            MeteorFontReplay.Run run = this.runs.get(i);
            this.color.set(run.rgb >> 16 & 0xFF, run.rgb >> 8 & 0xFF, run.rgb & 0xFF, alpha);
            renderer.render(run.text, penX, y, this.color, true);
            if (run.bold) {
                renderer.render(run.text, penX + boldOffset, y, this.color, true);
            }

            penX += renderer.getWidth(run.text, false);
        }

        return penX - x;
    }

    private boolean acceptCodePoint(int index, Style style, int codePoint) {
        TextColor textColor = style.getColor();
        int rgb = textColor != null ? textColor.getValue() : this.defaultRgb;
        boolean bold = style.isBold();
        if ((this.currentRgb != rgb || this.currentBold != bold) && this.current.length() > 0) {
            this.pushRun();
        }

        this.currentRgb = rgb;
        this.currentBold = bold;
        this.current.appendCodePoint(codePoint);
        return true;
    }

    private void pushRun() {
        MeteorFontReplay.Run run;
        if (this.runCount < this.runs.size()) {
            run = this.runs.get(this.runCount);
        } else {
            this.runs.add(run = new MeteorFontReplay.Run());
        }

        run.text = this.current.toString();
        run.rgb = this.currentRgb;
        run.bold = this.currentBold;
        this.runCount++;
        this.current.setLength(0);
    }

    private static final class Run {
        private String text;
        private int rgb;
        private boolean bold;

        private Run() {
        }
    }
}
