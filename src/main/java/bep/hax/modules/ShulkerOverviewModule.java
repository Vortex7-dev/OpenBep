package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.ShulkerDataParser;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

public class ShulkerOverviewModule extends Module {
    private final WeakHashMap<ItemStack, ShulkerOverviewModule.CachedShulkerData> shulkerCache = new WeakHashMap<>();
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    public final Setting<Integer> iconSize = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("icon-size")).description("Size of the item icon overlay.")).defaultValue(12))
                .min(4)
                .max(16)
                .sliderMin(4)
                .sliderMax(16)
                .build()
        );
    public final Setting<ShulkerOverviewModule.IconPosition> iconPosition = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                            .name("icon-position"))
                        .description("Position of the item icon overlay."))
                    .defaultValue(ShulkerOverviewModule.IconPosition.Center))
                .build()
        );
    public final Setting<String> multipleText = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)((meteordevelopment.meteorclient.settings.StringSetting.Builder)new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                            .name("multiple-indicator"))
                        .description("Text to show when shulker contains multiple item types."))
                    .defaultValue("+"))
                .build()
        );
    public final Setting<Integer> multipleSize = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("multiple-size")).description("Size of the multiple indicator text.")).defaultValue(8))
                .min(4)
                .max(16)
                .sliderMin(4)
                .sliderMax(16)
                .build()
        );

    public ShulkerOverviewModule() {
        super(Bep.CATEGORY, "shulker-overview", "Overlays most common item icon on shulker boxes in inventory.");
    }

    public void renderShulkerOverlay(DrawContext context, int x, int y, ItemStack stack) {
        if (!stack.isEmpty()) {
            if (stack.getItem() instanceof BlockItem blockItem) {
                if (blockItem.getBlock() instanceof ShulkerBoxBlock) {
                    ShulkerOverviewModule.CachedShulkerData cached = this.shulkerCache.get(stack);
                    if (cached == null) {
                        cached = new ShulkerOverviewModule.CachedShulkerData(ShulkerDataParser.parseShulkerContents(stack));
                        this.shulkerCache.put(stack, cached);
                    }

                    if (cached.mostCommonItem != null) {
                        boolean hasMultiple = cached.hasMultiple;
                        int iconSize = (Integer)this.iconSize.get();
                        int iconX;
                        int iconY;
                        switch ((ShulkerOverviewModule.IconPosition)this.iconPosition.get()) {
                            case BottomLeft:
                                iconX = x;
                                iconY = y + 16 - iconSize;
                                break;
                            case TopRight:
                                iconX = x + 16 - iconSize;
                                iconY = y;
                                break;
                            case TopLeft:
                                iconX = x;
                                iconY = y;
                                break;
                            case Center:
                                iconX = x + (16 - iconSize) / 2;
                                iconY = y + (16 - iconSize) / 2;
                                break;
                            default:
                                iconX = x + 16 - iconSize;
                                iconY = y + 16 - iconSize;
                        }

                        context.getMatrices().pushMatrix();
                        if (iconSize == 16) {
                            context.drawItem(cached.overlayStack, iconX, iconY);
                        } else {
                            float scale = iconSize / 16.0F;
                            context.getMatrices().translate(iconX, iconY);
                            context.getMatrices().scale(scale, scale);
                            context.drawItem(cached.overlayStack, 0, 0);
                        }

                        context.getMatrices().popMatrix();
                        if (hasMultiple && !((String)this.multipleText.get()).isEmpty()) {
                            this.renderMultipleIndicator(context, x, y, (String)this.multipleText.get(), (Integer)this.multipleSize.get());
                        }
                    }
                }
            }
        }
    }

    private void renderMultipleIndicator(DrawContext context, int slotX, int slotY, String text, int size) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float scale = size / 8.0F;
        float textWidth = mc.textRenderer.getWidth(text) * scale;
        float textX = slotX + 16 - textWidth - 1.0F;
        float textY = slotY + 1;
        if (scale == 1.0F) {
            context.drawText(mc.textRenderer, text, (int)textX, (int)textY, -256, true);
        } else {
            context.getMatrices().pushMatrix();
            context.getMatrices().translate(textX, textY);
            context.getMatrices().scale(scale, scale);
            context.drawText(mc.textRenderer, text, 0, 0, -256, true);
            context.getMatrices().popMatrix();
        }
    }

    private static class CachedShulkerData {
        final Item mostCommonItem;
        final boolean hasMultiple;
        final ItemStack overlayStack;

        CachedShulkerData(Map<Item, Integer> itemCounts) {
            this.hasMultiple = itemCounts.size() > 1;
            this.mostCommonItem = itemCounts.entrySet().stream().max(Entry.comparingByValue()).map(Entry::getKey).orElse(null);
            this.overlayStack = this.mostCommonItem != null ? new ItemStack(this.mostCommonItem) : ItemStack.EMPTY;
        }
    }

    public static enum IconPosition {
        BottomRight,
        BottomLeft,
        TopRight,
        TopLeft,
        Center;

        private IconPosition() {
        }
    }
}
