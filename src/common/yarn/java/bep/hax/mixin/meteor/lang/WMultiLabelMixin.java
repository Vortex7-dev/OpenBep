package bep.hax.mixin.meteor.lang;

import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WMultiLabel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {WMultiLabel.class},
    remap = false
)
public abstract class WMultiLabelMixin extends WLabel {
    @Shadow
    protected List<String> lines;
    @Shadow
    protected double maxWidth;

    private WMultiLabelMixin(String text, boolean title) {
        super(text, title);
    }

    @ModifyVariable(
        method = {"set"},
        at = @At("HEAD"),
        argsOnly = true
    )
    private String bephax$translateSet(String text) {
        return Lang.ui(text);
    }

    @Inject(
        method = {"onCalculateSize"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$wrapCjk(CallbackInfo ci) {
        if (this.maxWidth != 0.0 && Lang.vanillaFont()) {
            this.lines.clear();
            double max = this.theme.scale(this.maxWidth);
            double space = this.theme.textWidth(" ", 1, this.title);
            double widest = 0.0;

            for (String paragraph : this.text.split("\n")) {
                List<String> pieces = new ArrayList<>();
                List<Boolean> spaced = new ArrayList<>();
                StringBuilder run = new StringBuilder();
                boolean runSpaced = false;
                boolean pendingSpace = false;
                int i = 0;

                while (i < paragraph.length()) {
                    int cp = paragraph.codePointAt(i);
                    i += Character.charCount(cp);
                    if (cp != 32 && Lang.baked(cp)) {
                        if (run.isEmpty()) {
                            runSpaced = pendingSpace;
                            pendingSpace = false;
                        }

                        run.appendCodePoint(cp);
                    } else {
                        if (!run.isEmpty()) {
                            pieces.add(run.toString());
                            spaced.add(runSpaced);
                            run.setLength(0);
                        }

                        if (cp == 32) {
                            pendingSpace = true;
                        } else {
                            pieces.add(new String(Character.toChars(cp)));
                            spaced.add(pendingSpace);
                            pendingSpace = false;
                        }
                    }
                }

                if (!run.isEmpty()) {
                    pieces.add(run.toString());
                    spaced.add(runSpaced);
                }

                StringBuilder line = new StringBuilder();
                double lineWidth = 0.0;

                for (int k = 0; k < pieces.size(); k++) {
                    String piece = pieces.get(k);
                    double pieceWidth = this.theme.textWidth(piece, piece.length(), this.title);
                    double gap = !line.isEmpty() && spaced.get(k) ? space : 0.0;
                    if (!line.isEmpty() && lineWidth + gap + pieceWidth > max) {
                        this.lines.add(line.toString());
                        widest = Math.max(widest, lineWidth);
                        line.setLength(0);
                        lineWidth = 0.0;
                        gap = 0.0;
                    }

                    if (gap > 0.0) {
                        line.append(' ');
                    }

                    line.append(piece);
                    lineWidth += gap + pieceWidth;
                }

                this.lines.add(line.toString());
                widest = Math.max(widest, lineWidth);
            }

            this.width = widest;
            this.height = this.theme.textHeight(this.title) * this.lines.size();
            ci.cancel();
        }
    }
}
