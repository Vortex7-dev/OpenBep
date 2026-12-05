package bep.hax.hud;

import bep.hax.Bep;
import bep.hax.util.Lang;
import bep.hax.util.printer.PrinterMaterial;
import bep.hax.util.printer.PrinterMaterialCount;
import java.util.List;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class PrinterHud extends HudElement {
    private static final boolean LITEMATICA = FabricLoader.getInstance().isModLoaded("litematica");
    public static final HudElementInfo<PrinterHud> INFO = new HudElementInfo(
        Bep.HUD_GROUP, "printer-materials", "Lists the materials the Litematica placement still needs.", PrinterHud::new
    );
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<PrinterHud.Count> count = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("count"))
                        .description(
                            "Remaining: items of the placement still to place, counted in loaded chunks. Restock: remaining minus what you carry, Litematica's material-list number."
                        ))
                    .defaultValue(PrinterHud.Count.Remaining))
                .build()
        );
    private final Setting<Boolean> showTitle = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("show-title"))
                        .description("Show the header line."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> itemScale = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("item-scale"))
                    .description("Scale of the item icons."))
                .defaultValue(1.0)
                .min(0.1)
                .max(3.0)
                .sliderRange(0.1, 3.0)
                .build()
        );
    private final Setting<Double> textScale = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("text-scale"))
                    .description("Scale of the text."))
                .defaultValue(1.0)
                .min(0.1)
                .max(3.0)
                .sliderRange(0.1, 3.0)
                .build()
        );
    private final Setting<Integer> maxRows = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                            .name("max-rows"))
                        .description("Maximum materials to list."))
                    .defaultValue(16))
                .min(1)
                .max(64)
                .sliderRange(1, 64)
                .build()
        );
    private final Setting<SettingColor> textColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("text-color"))
                    .description("Count text color."))
                .defaultValue(new SettingColor(255, 255, 255, 255))
                .build()
        );
    private final Setting<SettingColor> titleColor = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.ColorSetting.Builder)((meteordevelopment.meteorclient.settings.ColorSetting.Builder)new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                        .name("title-color"))
                    .description("Header color."))
                .defaultValue(new SettingColor(45, 225, 150, 255))
                .build()
        );
    private final Setting<Boolean> textShadow = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("text-shadow"))
                        .description("Render text shadow."))
                    .defaultValue(true))
                .build()
        );
    private final PrinterMaterialCount counter = new PrinterMaterialCount();

    public PrinterHud() {
        super(INFO);
    }

    public void tick(HudRenderer renderer) {
        if (LITEMATICA && MeteorClient.mc.player != null) {
            this.counter.tick();
        } else {
            this.counter.reset();
        }
    }

    public void render(HudRenderer renderer) {
        double x = this.x;
        double y = this.y;
        double width = 0.0;
        double height = 0.0;
        double itemSize = 16.0 * (Double)this.itemScale.get();
        double textHeight = renderer.textHeight((Boolean)this.textShadow.get(), (Double)this.textScale.get());
        double rowHeight = Math.max(itemSize, textHeight);
        double spacing = 2.0;
        if (this.isInEditor()) {
            double headerWidth = 0.0;
            double headerHeight = 0.0;
            if ((Boolean)this.showTitle.get()) {
                String header = Lang.f("Printer - %s materials", 3);
                renderer.text(header, x, y, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                headerWidth = renderer.textWidth(header, (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                headerHeight = textHeight + spacing;
            }

            double iy = y + headerHeight;
            ItemStack demo = new ItemStack(Items.OBSIDIAN);
            float s = ((Double)this.itemScale.get()).floatValue();
            double demoY = iy + (rowHeight - itemSize) / 2.0;
            renderer.post(() -> renderer.item(demo, (int)x, (int)demoY, s, true));
            renderer.text(
                "x 128",
                x + itemSize + spacing,
                iy + (rowHeight - textHeight) / 2.0,
                (Color)this.textColor.get(),
                (Boolean)this.textShadow.get(),
                (Double)this.textScale.get()
            );
            this.setSize(
                Math.max(headerWidth, itemSize + spacing + renderer.textWidth("x 128", (Boolean)this.textShadow.get(), (Double)this.textScale.get())),
                headerHeight + rowHeight
            );
        } else if (LITEMATICA && MeteorClient.mc.player != null) {
            List<PrinterMaterial> mats = this.count.get() == PrinterHud.Count.Restock ? this.counter.restock() : this.counter.remaining();
            if ((Boolean)this.showTitle.get()) {
                String title = this.title(mats);
                renderer.text(title, x, y, (Color)this.titleColor.get(), (Boolean)this.textShadow.get(), (Double)this.textScale.get());
                y += textHeight + spacing;
                height += textHeight + spacing;
                width = Math.max(width, renderer.textWidth(title, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
            }

            int rows = 0;

            for (PrinterMaterial m : mats) {
                if (rows >= (Integer)this.maxRows.get()) {
                    break;
                }

                rows++;
                ItemStack stack = m.stack();
                double iy = y + (rowHeight - itemSize) / 2.0;
                float s = ((Double)this.itemScale.get()).floatValue();
                renderer.post(() -> renderer.item(stack, (int)x, (int)iy, s, true));
                String txt = "x " + this.shown(m);
                renderer.text(
                    txt,
                    x + itemSize + spacing,
                    y + (rowHeight - textHeight) / 2.0,
                    (Color)this.textColor.get(),
                    (Boolean)this.textShadow.get(),
                    (Double)this.textScale.get()
                );
                width = Math.max(width, itemSize + spacing + renderer.textWidth(txt, (Boolean)this.textShadow.get(), (Double)this.textScale.get()));
                y += rowHeight + spacing;
                height += rowHeight + spacing;
            }

            this.setSize(width, height > 0.0 ? height - spacing : 0.0);
        } else {
            this.setSize(0.0, 0.0);
        }
    }

    private int shown(PrinterMaterial m) {
        return this.count.get() == PrinterHud.Count.Restock ? m.restock() : m.remaining();
    }

    private String title(List<PrinterMaterial> mats) {
        if (!this.counter.hasPlacement()) {
            return Lang.tr("Printer - no placement");
        } else if (this.counter.outsideHeight()) {
            return Lang.tr("Printer - placement outside the build height");
        } else if (!this.counter.completed()) {
            return Lang.tr("Printer - counting");
        } else {
            int pending = this.counter.pendingChunks();
            if (this.counter.countedChunks() == 0) {
                return Lang.f("Printer - %s chunks pending", pending);
            } else {
                String title = this.counter.remaining().isEmpty()
                    ? Lang.tr("Printer - complete")
                    : (mats.isEmpty() ? Lang.tr("Printer - stocked") : Lang.f("Printer - %s materials", mats.size()));
                return pending > 0 ? Lang.f("%s (%s chunks pending)", title, pending) : title;
            }
        }
    }

    public static enum Count {
        Remaining,
        Restock;

        private Count() {
        }
    }
}
