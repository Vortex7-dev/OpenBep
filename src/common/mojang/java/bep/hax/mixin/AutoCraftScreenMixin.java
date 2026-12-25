package bep.hax.mixin;

import bep.hax.modules.AutoCraft;
import bep.hax.util.Lang;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AbstractContainerScreen.class})
public abstract class AutoCraftScreenMixin {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Unique
    private AutoCraft autoCraft = null;
    @Unique
    private final List<Button> craftButtons = new ArrayList<>();
    @Unique
    private final Map<String, ItemStack> bephax$iconCache = new HashMap<>();

    public AutoCraftScreenMixin() {
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void onInit(CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>)(Object)this;
        if (screen.getMenu() instanceof CraftingMenu || screen.getMenu() instanceof InventoryMenu) {
            Modules modules = Modules.get();
            if (modules != null) {
                this.autoCraft = (AutoCraft)modules.get(AutoCraft.class);
                if (this.autoCraft != null && this.autoCraft.isActive()) {
                    this.craftButtons.clear();
                    int startY = this.topPos + this.autoCraft.getButtonY();
                    int buttonX = this.leftPos + this.autoCraft.getButtonX();
                    int buttonWidth = this.autoCraft.getButtonWidth();
                    int buttonHeight = this.autoCraft.getButtonHeight();
                    int buttonSpacing = this.autoCraft.getButtonSpacing();
                    List<AutoCraft.CraftButton> buttons = this.autoCraft.getButtons();

                    for (int i = 0; i < buttons.size(); i++) {
                        AutoCraft.CraftButton craftBtn = buttons.get(i);
                        int yPos = startY + i * buttonSpacing;
                        Button btn = (Button)screen.addRenderableWidget(
                            Button.builder(Component.nullToEmpty(craftBtn.getName()), button -> this.autoCraft.activateButton(craftBtn))
                                .bounds(buttonX, yPos, buttonWidth, buttonHeight)
                                .tooltip(
                                    Tooltip.create(
                                        Component.nullToEmpty(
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
        method = {"extractRenderState"},
        at = {@At("TAIL")}
    )
    private void onRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>)(Object)this;
        if (screen.getMenu() instanceof CraftingMenu || screen.getMenu() instanceof InventoryMenu) {
            if (this.autoCraft != null && this.autoCraft.isActive()) {
                List<AutoCraft.CraftButton> buttons = this.autoCraft.getButtons();
                AutoCraft.CraftButton activeButton = this.autoCraft.getActiveButton();
                int startY = this.topPos + this.autoCraft.getButtonY();
                int buttonX = this.leftPos + this.autoCraft.getButtonX();
                int buttonWidth = this.autoCraft.getButtonWidth();
                int buttonHeight = this.autoCraft.getButtonHeight();
                int buttonSpacing = this.autoCraft.getButtonSpacing();
                Minecraft mc = Minecraft.getInstance();

                for (int i = 0; i < this.craftButtons.size() && i < buttons.size(); i++) {
                    Button widget = this.craftButtons.get(i);
                    AutoCraft.CraftButton btn = buttons.get(i);
                    int yPos = startY + i * buttonSpacing;
                    widget.visible = true;
                    widget.setX(buttonX);
                    widget.setY(yPos);

                    try {
                        ItemStack stack = this.bephax$iconCache.computeIfAbsent(btn.itemId, itemId -> {
                            Identifier id = Identifier.parse(itemId);
                            return new ItemStack((ItemLike)BuiltInRegistries.ITEM.getValue(id));
                        });
                        boolean isActive = activeButton != null && activeButton.itemId.equals(btn.itemId);
                        int iconX = buttonX + buttonWidth / 2 - 8;
                        int iconY = yPos + buttonHeight / 2 - 8;
                        context.item(stack, iconX, iconY);
                        if (isActive && btn.loop && btn.currentCrafts > 0) {
                            String count = String.valueOf(btn.currentCrafts);
                            context.text(mc.font, count, iconX + 16, iconY + 9, -1);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } else {
                for (Button btn : this.craftButtons) {
                    btn.visible = false;
                }
            }
        }
    }
}
