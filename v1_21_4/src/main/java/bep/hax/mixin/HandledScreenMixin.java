package bep.hax.mixin;

import bep.hax.modules.GhostContainer;
import bep.hax.modules.ItemSearchBar;
import bep.hax.modules.ShulkerOverviewModule;
import bep.hax.util.InventoryLayout;
import bep.hax.util.InventoryTweaksConfigHolder;
import bep.hax.util.Lang;
import java.util.Set;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({HandledScreen.class})
public abstract class HandledScreenMixin extends Screen {
    @Shadow
    protected int x;
    @Shadow
    protected int y;
    @Shadow
    protected int backgroundWidth;
    @Shadow
    protected Slot focusedSlot;
    @Shadow
    protected boolean cursorDragging;
    @Shadow
    @Final
    protected Set<Slot> cursorDragSlots;
    @Unique
    private TextFieldWidget itemSearchField;
    @Unique
    private ItemSearchBar itemSearchModule;
    @Unique
    private ButtonWidget bephax$ghostButton;
    @Unique
    private boolean bephax$fadeInit;
    @Unique
    private float bephax$hoverAnim;
    @Unique
    private int bephax$hoverLastSlot = -1;
    @Unique
    private long bephax$hoverNanos;

    protected HandledScreenMixin(Text title) {
        super(title);
    }

    @Shadow
    public abstract ScreenHandler getScreenHandler();

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void bephax$addGhostButton(CallbackInfo ci) {
        GhostContainer ghost = (GhostContainer)Modules.get().get(GhostContainer.class);
        if (ghost != null && ghost.isActive() && ghost.canGhost()) {
            int bx = this.x + (Integer)ghost.offsetX.get();
            int by = this.y + (Integer)ghost.offsetY.get();
            this.bephax$ghostButton = ButtonWidget.builder(Text.of((String)ghost.buttonText.get()), b -> {
                GhostContainer g = (GhostContainer)Modules.get().get(GhostContainer.class);
                if (g != null && g.isActive()) {
                    g.ghostClose();
                }
            }).dimensions(bx, by, (Integer)ghost.buttonWidth.get(), 20).build();
            this.addDrawableChild(this.bephax$ghostButton);
        }
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void bephax$addLayoutButtons(CallbackInfo ci) {
        if (InventoryTweaksConfigHolder.layoutButtonsEnabled()) {
            ScreenHandler menu = this.getScreenHandler();
            MinecraftClient client = MinecraftClient.getInstance();
            boolean playerInv = client.player != null && menu == client.player.playerScreenHandler;
            if (playerInv ? InventoryTweaksConfigHolder.layoutButtonsInInventory() : InventoryLayout.supportsMenu(menu)) {
                int bx = this.x + this.backgroundWidth + 2 + InventoryTweaksConfigHolder.layoutOffsetX();
                int by = this.y + InventoryTweaksConfigHolder.layoutOffsetY();
                this.addDrawableChild(
                    ButtonWidget.builder(Text.literal("\ud83d\udcbe"), b -> InventoryLayout.get().saveLayout())
                        .dimensions(bx, by, 20, 20)
                        .tooltip(Tooltip.of(Text.literal(Lang.tr("Save your current inventory (armor + offhand) as the layout"))))
                        .build()
                );
                this.addDrawableChild(
                    ButtonWidget.builder(Text.literal("\u267b"), b -> InventoryLayout.get().startRestock(menu))
                        .dimensions(bx, by + 22, 20, 20)
                        .tooltip(
                            Tooltip.of(
                                Text.literal(
                                    Lang.tr(
                                        playerInv
                                            ? "Rearrange your inventory into the saved slots and equip saved armor"
                                            : "Pull missing layout items from this container into their saved slots"
                                    )
                                )
                            )
                        )
                        .build()
                );
            }
        }
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void onInit(CallbackInfo ci) {
        this.itemSearchModule = (ItemSearchBar)Modules.get().get(ItemSearchBar.class);
        if (this.itemSearchModule != null && this.itemSearchModule.isActive() && this.itemSearchModule.shouldShowSearchField()) {
            this.itemSearchField = new TextFieldWidget(
                MinecraftClient.getInstance().textRenderer,
                this.x + this.itemSearchModule.getOffsetX(),
                this.y + this.itemSearchModule.getOffsetY(),
                this.itemSearchModule.getFieldWidth(),
                this.itemSearchModule.getFieldHeight(),
                Text.of(Lang.tr("Search items..."))
            );
            this.itemSearchField.setPlaceholder(Text.of(Lang.tr("Search items...")));
            this.itemSearchField.setMaxLength(100);
            String currentQuery = (String)this.itemSearchModule.searchQuery.get();
            if (currentQuery != null && !currentQuery.isEmpty()) {
                this.itemSearchField.setText(currentQuery);
            }

            this.itemSearchField.setChangedListener(text -> {
                if (this.itemSearchModule != null) {
                    this.itemSearchModule.updateSearchQuery(text);
                }
            });
            this.itemSearchField.setFocused(false);
            this.itemSearchField.setEditable(true);
            this.itemSearchField.setVisible(true);
            this.addDrawableChild(this.itemSearchField);
        }
    }

    @Inject(
        method = {"render"},
        at = {@At("TAIL")}
    )
    private void onRender(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.itemSearchModule != null && this.itemSearchModule.isActive() && this.itemSearchModule.shouldShowSearchField()) {
            if (this.itemSearchField != null) {
                this.itemSearchField.setX(this.x + this.itemSearchModule.getOffsetX());
                this.itemSearchField.setY(this.y + this.itemSearchModule.getOffsetY());
                this.itemSearchField.setVisible(true);
            }
        }
    }

    @Inject(
        method = {"keyPressed"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onKeyPressed(int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (this.itemSearchModule != null && this.itemSearchModule.isActive() && this.itemSearchModule.shouldShowSearchField()) {
            if (this.itemSearchField != null) {
                if (keyCode == 258) {
                    this.setFocused(this.itemSearchField);
                    this.itemSearchField.setFocused(true);
                    cir.setReturnValue(true);
                } else {
                    if (this.itemSearchField.isFocused()) {
                        if (keyCode == 256) {
                            this.setFocused(null);
                            this.itemSearchField.setFocused(false);
                            cir.setReturnValue(true);
                            return;
                        }

                        this.itemSearchField.keyPressed(keyCode, scanCode, modifiers);
                        cir.setReturnValue(true);
                    }
                }
            }
        }
    }

    @Inject(
        method = {"mouseClicked"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onMouseClicked(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (this.itemSearchModule != null && this.itemSearchModule.isActive() && this.itemSearchModule.shouldShowSearchField()) {
            if (this.itemSearchField != null) {
                boolean clickedOnField = mouseX >= this.itemSearchField.getX()
                    && mouseX < this.itemSearchField.getX() + this.itemSearchField.getWidth()
                    && mouseY >= this.itemSearchField.getY()
                    && mouseY < this.itemSearchField.getY() + this.itemSearchField.getHeight();
                if (clickedOnField) {
                    this.setFocused(this.itemSearchField);
                    this.itemSearchField.setFocused(true);
                    if (this.itemSearchField.mouseClicked(mouseX, mouseY, button)) {
                        cir.setReturnValue(true);
                        return;
                    }
                } else {
                    if (this.getFocused() == this.itemSearchField) {
                        this.setFocused(null);
                    }

                    this.itemSearchField.setFocused(false);
                }
            }
        }
    }

    public boolean charTyped(char chr, int modifiers) {
        return this.itemSearchModule != null
                && this.itemSearchModule.isActive()
                && this.itemSearchModule.shouldShowSearchField()
                && this.itemSearchField != null
                && this.itemSearchField.isFocused()
                && this.itemSearchField.charTyped(chr, modifiers)
            ? true
            : super.charTyped(chr, modifiers);
    }

    @Unique
    private boolean bephax$inQuickCraft(Slot slot) {
        return this.cursorDragging && this.cursorDragSlots.contains(slot);
    }

    @Inject(
        method = {"drawSlot"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void onDrawSlotHead(DrawContext context, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        if (InventoryTweaksConfigHolder.hoverEffectEnabled() && this.focusedSlot == slot && slot.hasStack() && !this.bephax$inQuickCraft(slot)) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"drawSlot"},
        at = {@At("TAIL")}
    )
    private void onDrawSlotTail(DrawContext context, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        ShulkerOverviewModule shulkerModule = (ShulkerOverviewModule)Modules.get().get(ShulkerOverviewModule.class);
        if (shulkerModule != null && shulkerModule.isActive()) {
            shulkerModule.renderShulkerOverlay(context, slot.x, slot.y, slot.getStack());
        }
    }

    @Inject(
        method = {"init"},
        at = {@At("TAIL")}
    )
    private void bephax$initFade(CallbackInfo ci) {
        if (!this.bephax$fadeInit) {
            this.bephax$fadeInit = true;
            if (InventoryTweaksConfigHolder.isFadeActive()) {
                InventoryTweaksConfigHolder.resetFade();
            }
        }
    }

    // 1.21.4 has no renderMain(): render() still draws the container, the slots and the carried
    // stack in one method, so its tail is where 1.21.8's renderMain() tail sits.
    @Inject(
        method = {"render"},
        at = {@At("TAIL")}
    )
    private void bephax$afterContainer(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.bephax$drawHoverEffect(context);
    }

    @Unique
    private void bephax$drawHoverEffect(DrawContext context) {
        if (InventoryTweaksConfigHolder.hoverEffectEnabled()
            && this.focusedSlot != null
            && this.focusedSlot.hasStack()
            && !this.bephax$inQuickCraft(this.focusedSlot)) {
            int id = this.focusedSlot.id;
            long now = System.nanoTime();
            float dt = this.bephax$hoverNanos == 0L ? 0.0F : (float)(now - this.bephax$hoverNanos) / 1.0E9F;
            this.bephax$hoverNanos = now;
            dt = Math.max(0.0F, Math.min(0.1F, dt));
            if (id != this.bephax$hoverLastSlot) {
                this.bephax$hoverAnim = 0.0F;
                this.bephax$hoverLastSlot = id;
            }

            this.bephax$hoverAnim = Math.min(1.0F, this.bephax$hoverAnim + dt / 0.12F);
            float t = 1.0F - (1.0F - this.bephax$hoverAnim) * (1.0F - this.bephax$hoverAnim);
            float s = 1.0F + t * (InventoryTweaksConfigHolder.hoverEffectScale() - 1.0F);
            int sx = this.x + this.focusedSlot.x;
            int sy = this.y + this.focusedSlot.y;
            ItemStack stack = this.focusedSlot.getStack();
            net.minecraft.client.util.math.MatrixStack m = context.getMatrices();
            m.push();
            m.translate((float)(sx + 8.0F), (float)(sy + 8.0F), 0.0F);
            m.scale(s, s, 1.0F);
            m.translate((float)(-8.0F), (float)(-8.0F), 0.0F);
            context.drawItem(stack, 0, 0);
            context.drawStackOverlay(MinecraftClient.getInstance().textRenderer, stack, 0, 0);
            ShulkerOverviewModule shulkerModule = (ShulkerOverviewModule)Modules.get().get(ShulkerOverviewModule.class);
            if (shulkerModule != null && shulkerModule.isActive()) {
                shulkerModule.renderShulkerOverlay(context, 0, 0, stack);
            }

            m.pop();
        } else {
            this.bephax$hoverLastSlot = -1;
            this.bephax$hoverAnim = 0.0F;
            this.bephax$hoverNanos = 0L;
        }
    }
}
