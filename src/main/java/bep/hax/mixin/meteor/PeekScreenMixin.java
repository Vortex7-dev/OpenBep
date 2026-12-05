package bep.hax.mixin.meteor;

import bep.hax.modules.ItemSearchBar;
import bep.hax.util.Lang;
import bep.hax.util.PeekNavigationConfig;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.PeekScreen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.gui.Click;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
    value = {PeekScreen.class},
    remap = false
)
public abstract class PeekScreenMixin extends ShulkerBoxScreen {
    @Unique
    private TextFieldWidget bephax$searchField;
    @Unique
    private ItemSearchBar bephax$searchModule;

    public PeekScreenMixin(ShulkerBoxScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void onInit(ItemStack storageBlock, ItemStack[] contents, CallbackInfo ci) {
        this.bephax$searchModule = (ItemSearchBar)Modules.get().get(ItemSearchBar.class);
    }

    protected void init() {
        super.init();
        if (this.bephax$searchModule != null && this.bephax$searchModule.isActive() && this.bephax$searchModule.shouldShowSearchField()) {
            this.bephax$searchField = new TextFieldWidget(
                MinecraftClient.getInstance().textRenderer,
                this.x + this.bephax$searchModule.getOffsetX(),
                this.y + this.bephax$searchModule.getOffsetY(),
                this.bephax$searchModule.getFieldWidth(),
                this.bephax$searchModule.getFieldHeight(),
                Text.of(Lang.tr("Search items..."))
            );
            this.bephax$searchField.setPlaceholder(Text.of(Lang.tr("Search items...")));
            this.bephax$searchField.setMaxLength(100);
            String currentQuery = (String)this.bephax$searchModule.searchQuery.get();
            if (currentQuery != null && !currentQuery.isEmpty()) {
                this.bephax$searchField.setText(currentQuery);
            }

            this.bephax$searchField.setChangedListener(text -> {
                if (this.bephax$searchModule != null) {
                    this.bephax$searchModule.updateSearchQuery(text);
                }
            });
            this.bephax$searchField.setFocused(false);
            this.bephax$searchField.setEditable(true);
            this.bephax$searchField.setVisible(true);
            this.addDrawableChild(this.bephax$searchField);
        }
    }

    @Inject(
        method = {"mouseClicked"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void onMouseClicked(Click click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        if (this.bephax$searchModule != null && this.bephax$searchModule.isActive() && this.bephax$searchModule.shouldShowSearchField()) {
            if (this.bephax$searchField != null) {
                double mouseX = click.x();
                double mouseY = click.y();
                boolean clickedOnField = mouseX >= this.bephax$searchField.getX()
                    && mouseX < this.bephax$searchField.getX() + this.bephax$searchField.getWidth()
                    && mouseY >= this.bephax$searchField.getY()
                    && mouseY < this.bephax$searchField.getY() + this.bephax$searchField.getHeight();
                if (clickedOnField) {
                    this.bephax$searchField.setFocused(true);
                    if (this.bephax$searchField.mouseClicked(click, doubled)) {
                        cir.setReturnValue(true);
                        return;
                    }
                } else {
                    this.bephax$searchField.setFocused(false);
                }
            }
        }
    }

    @Inject(
        method = {"keyPressed"},
        at = {@At("HEAD")},
        cancellable = true,
        remap = true
    )
    private void onKeyPressed(KeyInput input, CallbackInfoReturnable<Boolean> cir) {
        int keyCode = input.key();
        if (this.bephax$searchModule != null
            && this.bephax$searchModule.isActive()
            && this.bephax$searchModule.shouldShowSearchField()
            && this.bephax$searchField != null) {
            if (keyCode == 258) {
                this.bephax$searchField.setFocused(true);
                cir.setReturnValue(true);
                return;
            }

            if (keyCode == 256 && this.bephax$searchField.isFocused()) {
                this.bephax$searchField.setFocused(false);
                cir.setReturnValue(true);
                return;
            }

            if (this.bephax$searchField.isFocused()) {
                this.bephax$searchField.keyPressed(input);
                if (keyCode != 256) {
                    cir.setReturnValue(true);
                }

                return;
            }
        }
    }

    public void close() {
        if (PeekNavigationConfig.isEnabled()) {
            Screen parent = PeekNavigationConfig.popScreen();
            if (parent != null) {
                PeekNavigationConfig.setNavigatingBack(true);
                MeteorClient.mc.setScreen(parent);
                PeekNavigationConfig.setNavigatingBack(false);
                return;
            }
        }

        PeekNavigationConfig.clearStack();
        super.close();
    }

    public boolean charTyped(CharInput input) {
        return this.bephax$searchModule != null
                && this.bephax$searchModule.isActive()
                && this.bephax$searchModule.shouldShowSearchField()
                && this.bephax$searchField != null
                && this.bephax$searchField.isFocused()
                && this.bephax$searchField.charTyped(input)
            ? true
            : super.charTyped(input);
    }

    @Inject(
        method = {"drawBackground"},
        at = {@At("TAIL")},
        remap = true
    )
    private void onDrawBackground(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
        if (this.bephax$searchModule != null && this.bephax$searchModule.isActive() && this.bephax$searchModule.shouldShowSearchField()) {
            if (this.bephax$searchField != null) {
                this.bephax$searchField.setX(this.x + this.bephax$searchModule.getOffsetX());
                this.bephax$searchField.setY(this.y + this.bephax$searchModule.getOffsetY());
            }
        }
    }
}
