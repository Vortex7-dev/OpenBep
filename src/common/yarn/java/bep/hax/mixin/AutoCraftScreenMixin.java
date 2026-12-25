package bep.hax.mixin;

import bep.hax.modules.AutoCraft;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemConvertible;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.registry.Registries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({HandledScreen.class})
public abstract class AutoCraftScreenMixin {
    @Shadow
    protected int x;
    @Shadow
    protected int y;
    @Unique
    private AutoCraft autoCraft = null;
    @Unique
    private final List<ButtonWidget> craftButtons = new ArrayList<>();
    @Unique
    private final Map<String, ItemStack> bephax$iconCache = new HashMap<>();

    public AutoCraftScreenMixin() {
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void onInit(CallbackInfo ci) {
        HandledScreen<?> screen = (HandledScreen<?>)(Object)this;
        if (screen.getScreenHandler() instanceof CraftingScreenHandler || screen.getScreenHandler() instanceof PlayerScreenHandler) {
            Modules modules = Modules.get();
            if (modules != null) {
                this.autoCraft = (AutoCraft)modules.get(AutoCraft.class);
                if (this.autoCraft != null && this.autoCraft.isActive()) {
                    this.craftButtons.clear();
                    int startY = this.y + this.autoCraft.getButtonY();
                    int buttonX = this.x + this.autoCraft.getButtonX();
                    int buttonWidth = this.autoCraft.getButtonWidth();
                    int buttonHeight = this.autoCraft.getButtonHeight();
                    int buttonSpacing = this.autoCraft.getButtonSpacing();
                    List<AutoCraft.CraftButton> buttons = this.autoCraft.getButtons();

                    for (int i = 0; i < buttons.size(); i++) {
                        AutoCraft.CraftButton craftBtn = buttons.get(i);
                        int yPos = startY + i * buttonSpacing;
                        ButtonWidget btn = (ButtonWidget)screen.addDrawableChild(
                            ButtonWidget.builder(Text.of(craftBtn.getName()), button -> this.autoCraft.activateButton(craftBtn))
                                .dimensions(buttonX, yPos, buttonWidth, buttonHeight)
                                .tooltip(
                                    Tooltip.of(
                                        Text.of(
                                            Lang.f(
                                                "\u00a77%s\n\u00a77Loop: \u00a7f%s\n\u00a77Drop: \u00a7f%s\n\u00a77Shift-Click: \u00a7f%s",
                                                craftBtn.getName(),
                                                Lang.tr(craftBtn.loop ? "Yes" : "No"),
                                                Lang.tr(craftBtn.drop ? "Yes" : "No"),
                                                Lang.tr(craftBtn.shiftClick ? "Yes" : "No")
                                            )
                                        )
                                    )
                                )
                                .build()
                        );
                        this.craftButtons.add(btn);
                    }
                }
            }
        }
    }

    @Inject(
        method = {"render"},
        at = {@At("TAIL")}
    )
    private void onRender(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HandledScreen<?> screen = (HandledScreen<?>)(Object)this;
        if (screen.getScreenHandler() instanceof CraftingScreenHandler || screen.getScreenHandler() instanceof PlayerScreenHandler) {
            if (this.autoCraft != null && this.autoCraft.isActive()) {
                List<AutoCraft.CraftButton> buttons = this.autoCraft.getButtons();
                AutoCraft.CraftButton activeButton = this.autoCraft.getActiveButton();
                int startY = this.y + this.autoCraft.getButtonY();
                int buttonX = this.x + this.autoCraft.getButtonX();
                int buttonWidth = this.autoCraft.getButtonWidth();
                int buttonHeight = this.autoCraft.getButtonHeight();
                int buttonSpacing = this.autoCraft.getButtonSpacing();
                MinecraftClient mc = MinecraftClient.getInstance();

                for (int i = 0; i < this.craftButtons.size() && i < buttons.size(); i++) {
                    ButtonWidget widget = this.craftButtons.get(i);
                    AutoCraft.CraftButton btn = buttons.get(i);
                    int yPos = startY + i * buttonSpacing;
                    widget.visible = true;
                    widget.setX(buttonX);
                    widget.setY(yPos);

                    try {
                        ItemStack stack = this.bephax$iconCache.computeIfAbsent(btn.itemId, itemId -> {
                            Identifier id = Identifier.of(itemId);
                            return new ItemStack((ItemConvertible)Registries.ITEM.get(id));
                        });
                        boolean isActive = activeButton != null && activeButton.itemId.equals(btn.itemId);
                        int iconX = buttonX + buttonWidth / 2 - 8;
                        int iconY = yPos + buttonHeight / 2 - 8;
                        context.drawItem(stack, iconX, iconY);
                        if (isActive && btn.loop && btn.currentCrafts > 0) {
                            String count = String.valueOf(btn.currentCrafts);
                            context.drawTextWithShadow(mc.textRenderer, count, iconX + 16, iconY + 9, -1);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } else {
                for (ButtonWidget btn : this.craftButtons) {
                    btn.visible = false;
                }
            }
        }
    }
}
