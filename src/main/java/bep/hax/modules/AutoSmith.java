package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.mixin.accessor.ClientConnectionAccessor;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import bep.hax.util.MsgUtil;
import bep.hax.util.Utils;
import com.google.common.primitives.Shorts;
import com.google.common.primitives.SignedBytes;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.screen.sync.ItemStackHash;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.WorldEventS2CPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.screen.SmithingScreenHandler;
import net.minecraft.client.gui.screen.ingame.SmithingScreen;
import net.minecraft.registry.Registries;
import net.minecraft.item.equipment.trim.ArmorTrim;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.screen.sync.ComponentChangesHash.ComponentHasher;
import org.jetbrains.annotations.Nullable;

public class AutoSmith extends Module {
    private final SettingGroup trimSettings = this.settings.createGroup("Armor Trims");
    private final SettingGroup modeSettings = this.settings.createGroup("Smithing Mode");
    private final Setting<AutoSmith.ModuleMode> moduleMode = this.modeSettings
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("module-mode"))
                        .description("Packet is significantly faster (stacked silent), Interact is safer but slower."))
                    .defaultValue(AutoSmith.ModuleMode.Packet))
                .build()
        );
    private final Setting<Integer> packetLimit = this.modeSettings
        .add(
            ((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)((meteordevelopment.meteorclient.settings.IntSetting.Builder)new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                                .name("packet-limit"))
                            .description("Max packets to send at once in Packet mode. Decrease if getting kicked."))
                        .visible(() -> ((AutoSmith.ModuleMode)this.moduleMode.get()).equals(AutoSmith.ModuleMode.Packet)))
                    .min(20)
                    .sliderMax(100)
                    .defaultValue(42))
                .build()
        );
    private final Setting<AutoSmith.SmithingMode> operatingMode = this.modeSettings
        .add(((Builder)((Builder)new Builder().name("smithing-mode")).defaultValue(AutoSmith.SmithingMode.Upgrade)).build());
    private final Setting<Boolean> overwriteTrims = this.modeSettings
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                                .name("overwrite-trims"))
                            .description("Trim armor pieces which already contain a different trim pattern or material."))
                        .defaultValue(false))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorMaterials> helmetType = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("helmet-armor-type")).description("Which type of helmet to apply trims to."))
                        .defaultValue(AutoSmith.ArmorMaterials.Netherite))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorTrims> helmetTrim = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("helmet-armor-trim")).description("Which armor trim to apply onto helmets."))
                        .defaultValue(AutoSmith.ArmorTrims.Eye))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.TrimMaterial> helmetTrimMaterial = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("helmet-trim-material")).description("What material to use for helmet armor trims."))
                        .defaultValue(AutoSmith.TrimMaterial.Amethyst))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorMaterials> chestplateType = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chestplate-armor-type")).description("Which type of chestplates to apply trims to."))
                        .defaultValue(AutoSmith.ArmorMaterials.Netherite))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorTrims> chestplateTrim = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chestplate-armor-trim")).description("Which armor trim to apply onto chestplates."))
                        .defaultValue(AutoSmith.ArmorTrims.Eye))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.TrimMaterial> chestplateTrimMaterial = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("chestplate-trim-material"))
                            .description("What material to use for chestplate armor trims."))
                        .defaultValue(AutoSmith.TrimMaterial.Amethyst))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorMaterials> leggingsType = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("leggings-armor-type")).description("Which type of leggings to apply trims to."))
                        .defaultValue(AutoSmith.ArmorMaterials.Netherite))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorTrims> leggingsTrim = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("leggings-armor-trim")).description("Which armor trim to apply onto leggings."))
                        .defaultValue(AutoSmith.ArmorTrims.Eye))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.TrimMaterial> leggingsTrimMaterial = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("leggings-trim-material")).description("What material to use for leggings armor trims."))
                        .defaultValue(AutoSmith.TrimMaterial.Amethyst))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorMaterials> bootsType = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("boots-armor-type")).description("Which type of boots to apply trims to."))
                        .defaultValue(AutoSmith.ArmorMaterials.Netherite))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.ArmorTrims> bootsTrim = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("boots-armor-trim")).description("Which armor trim to apply onto boots."))
                        .defaultValue(AutoSmith.ArmorTrims.Eye))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<AutoSmith.TrimMaterial> bootsTrimMaterial = this.trimSettings
        .add(
            ((Builder)((Builder)((Builder)((Builder)new Builder().name("boots-trim-material")).description("What material to use for boots armor trims."))
                        .defaultValue(AutoSmith.TrimMaterial.Amethyst))
                    .visible(() -> this.operatingMode.get() == AutoSmith.SmithingMode.Trim))
                .build()
        );
    private final Setting<Boolean> closeOnDone = this.settings
        .getDefaultGroup()
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("close-screen"))
                        .description("Automatically close the crafting screen when no more gear can be upgraded."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Boolean> disableOnDone = this.settings
        .getDefaultGroup()
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("disable-on-done"))
                        .description("Automatically disable the module when no more gear can be upgraded."))
                    .defaultValue(false))
                .build()
        );
    private final Setting<Boolean> pingOnDone = this.settings
        .getDefaultGroup()
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("sound-ping"))
                        .description("Play a sound cue when no more gear can be trimmed or upgraded."))
                    .defaultValue(true))
                .build()
        );
    private final Setting<Double> pingVolume = this.settings
        .getDefaultGroup()
        .add(
            ((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)((meteordevelopment.meteorclient.settings.DoubleSetting.Builder)new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                        .name("ping-volume"))
                    .visible(this.pingOnDone::get))
                .sliderMin(0.0)
                .sliderMax(5.0)
                .defaultValue(0.5)
                .build()
        );
    private final ContainerSession session = new ContainerSession();
    private final List<ItemStack> expectedSlots = new ArrayList<>();
    private int timer;
    private boolean notified;
    private boolean awaitingResult;
    private volatile boolean takingResult;
    private volatile boolean smithingConfirmed;
    private volatile BlockPos smithingPos;
    private ItemStack takenOutput = ItemStack.EMPTY;
    private int outputBefore;
    private long takeStarted;
    @Nullable
    private ItemStack trimStack = null;
    @Nullable
    private ItemStack materialStack = null;
    @Nullable
    private ItemStack equipmentStack = null;
    @Nullable
    private AutoSmith.ArmorType currentlyLookingFor = null;
    private final IntArrayList projectedEmpty = new IntArrayList();
    private final IntArrayList processedSlots = new IntArrayList();
    private final List<AutoSmith.ArmorType> exhaustedArmorTypes = new ArrayList<>();

    public AutoSmith() {
        super(Bep.CATEGORY, "AutoSmith", "Automatically upgrade gear or trim armor in smithing tables.");
    }

    private int getInvSize() {
        return ((PlayerInventoryAccessor)this.mc.player.getInventory()).getMain().size();
    }

    private ComponentHasher getHasher() {
        return this.mc.getNetworkHandler().getComponentHasher();
    }

    private ItemStackHash hashStack(ItemStack stack) {
        return ItemStackHash.fromItemStack(stack, this.getHasher());
    }

    private int getArmorSlotId(ItemStack itemStack) {
        if (!itemStack.contains(DataComponentTypes.EQUIPPABLE)) {
            return -1;
        } else {
            EquippableComponent equip = (EquippableComponent)itemStack.get(DataComponentTypes.EQUIPPABLE);
            if (equip == null) {
                return -1;
            } else {
                EquipmentSlot slot = equip.slot();

                return switch (slot) {
                    case FEET -> 0;
                    case LEGS -> 1;
                    case CHEST -> 2;
                    case HEAD -> 3;
                    default -> -1;
                };
            }
        }
    }

    @Nullable
    private AutoSmith.ArmorType getArmorType(ItemStack stack) {
        int slotId = this.getArmorSlotId(stack);
        return AutoSmith.ArmorType.fromSlotId(slotId);
    }

    private boolean matchesArmorMaterial(ItemStack stack, AutoSmith.ArmorMaterials material) {
        Item item = stack.getItem();

        return switch (material) {
            case Iron -> item == Items.IRON_HELMET || item == Items.IRON_CHESTPLATE || item == Items.IRON_LEGGINGS || item == Items.IRON_BOOTS;
            case Gold -> item == Items.GOLDEN_HELMET || item == Items.GOLDEN_CHESTPLATE || item == Items.GOLDEN_LEGGINGS || item == Items.GOLDEN_BOOTS;
            case Chain -> item == Items.CHAINMAIL_HELMET || item == Items.CHAINMAIL_CHESTPLATE || item == Items.CHAINMAIL_LEGGINGS || item == Items.CHAINMAIL_BOOTS;
            case Turtle -> item == Items.TURTLE_HELMET;
            case Leather -> item == Items.LEATHER_HELMET || item == Items.LEATHER_CHESTPLATE || item == Items.LEATHER_LEGGINGS || item == Items.LEATHER_BOOTS;
            case Diamond -> item == Items.DIAMOND_HELMET || item == Items.DIAMOND_CHESTPLATE || item == Items.DIAMOND_LEGGINGS || item == Items.DIAMOND_BOOTS;
            case Netherite -> item == Items.NETHERITE_HELMET
                || item == Items.NETHERITE_CHESTPLATE
                || item == Items.NETHERITE_LEGGINGS
                || item == Items.NETHERITE_BOOTS;
        };
    }

    private boolean isValidEquipmentForUpgrading(ItemStack stack) {
        return stack.isOf(Items.DIAMOND_HOE)
            || stack.isOf(Items.DIAMOND_PICKAXE)
            || stack.isOf(Items.DIAMOND_AXE)
            || stack.isOf(Items.DIAMOND_SHOVEL)
            || stack.isOf(Items.DIAMOND_SWORD)
            || stack.isOf(Items.DIAMOND_HELMET)
            || stack.isOf(Items.DIAMOND_CHESTPLATE)
            || stack.isOf(Items.DIAMOND_LEGGINGS)
            || stack.isOf(Items.DIAMOND_BOOTS);
    }

    private boolean isValidEquipmentForTrimming(ItemStack stack) {
        AutoSmith.ArmorType armorType = this.getArmorType(stack);
        if (armorType == null) {
            return false;
        } else if (this.exhaustedArmorTypes.contains(armorType)) {
            return false;
        } else if (this.currentlyLookingFor != null && armorType != this.currentlyLookingFor) {
            return false;
        } else {
            boolean correctMaterial = switch (armorType) {
                case HELMET -> this.matchesArmorMaterial(stack, (AutoSmith.ArmorMaterials)this.helmetType.get());
                case CHESTPLATE -> this.matchesArmorMaterial(stack, (AutoSmith.ArmorMaterials)this.chestplateType.get());
                case LEGGINGS -> this.matchesArmorMaterial(stack, (AutoSmith.ArmorMaterials)this.leggingsType.get());
                case BOOTS -> this.matchesArmorMaterial(stack, (AutoSmith.ArmorMaterials)this.bootsType.get());
            };
            if (!correctMaterial) {
                return false;
            } else if (!stack.contains(DataComponentTypes.TRIM)) {
                return true;
            } else if (!(Boolean)this.overwriteTrims.get()) {
                return false;
            } else {
                ArmorTrim trim = (ArmorTrim)stack.get(DataComponentTypes.TRIM);
                if (trim == null) {
                    return true;
                } else {
                    String pattern = trim.pattern().getIdAsString();
                    String material = trim.material().getIdAsString();

                    return switch (armorType) {
                        case HELMET -> (
                                !((AutoSmith.ArmorTrims)this.helmetTrim.get()).label.equals(pattern)
                                    || !((AutoSmith.TrimMaterial)this.helmetTrimMaterial.get()).label.equals(material)
                            )
                            && this.hasRequiredMaterialsForTrimming(armorType);
                        case CHESTPLATE -> (
                                !((AutoSmith.ArmorTrims)this.chestplateTrim.get()).label.equals(pattern)
                                    || !((AutoSmith.TrimMaterial)this.chestplateTrimMaterial.get()).label.equals(material)
                            )
                            && this.hasRequiredMaterialsForTrimming(armorType);
                        case LEGGINGS -> (
                                !((AutoSmith.ArmorTrims)this.leggingsTrim.get()).label.equals(pattern)
                                    || !((AutoSmith.TrimMaterial)this.leggingsTrimMaterial.get()).label.equals(material)
                            )
                            && this.hasRequiredMaterialsForTrimming(armorType);
                        case BOOTS -> (
                                !((AutoSmith.ArmorTrims)this.bootsTrim.get()).label.equals(pattern)
                                    || !((AutoSmith.TrimMaterial)this.bootsTrimMaterial.get()).label.equals(material)
                            )
                            && this.hasRequiredMaterialsForTrimming(armorType);
                    };
                }
            }
        }
    }

    private boolean hasRequiredMaterialsForTrimming(AutoSmith.ArmorType type) {
        AutoSmith.ArmorTrims trimSetting = switch (type) {
            case HELMET -> (AutoSmith.ArmorTrims)this.helmetTrim.get();
            case CHESTPLATE -> (AutoSmith.ArmorTrims)this.chestplateTrim.get();
            case LEGGINGS -> (AutoSmith.ArmorTrims)this.leggingsTrim.get();
            case BOOTS -> (AutoSmith.ArmorTrims)this.bootsTrim.get();
        };

        AutoSmith.TrimMaterial materialSetting = switch (type) {
            case HELMET -> (AutoSmith.TrimMaterial)this.helmetTrimMaterial.get();
            case CHESTPLATE -> (AutoSmith.TrimMaterial)this.chestplateTrimMaterial.get();
            case LEGGINGS -> (AutoSmith.TrimMaterial)this.leggingsTrimMaterial.get();
            case BOOTS -> (AutoSmith.TrimMaterial)this.bootsTrimMaterial.get();
        };
        return this.hasItem(this.getTemplateItem(trimSetting)) && this.hasItem(this.getMaterialItem(materialSetting));
    }

    private Item getTemplateItem(AutoSmith.ArmorTrims trim) {
        return switch (trim) {
            case Eye -> Items.EYE_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Vex -> Items.VEX_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Rib -> Items.RIB_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Bolt -> Items.BOLT_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Wild -> Items.WILD_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Dune -> Items.DUNE_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Host -> Items.HOST_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Ward -> Items.WARD_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Tide -> Items.TIDE_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Flow -> Items.FLOW_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Coast -> Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Snout -> Items.SNOUT_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Spire -> Items.SPIRE_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Raiser -> Items.RAISER_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Shaper -> Items.SHAPER_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Sentry -> Items.SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Silence -> Items.SILENCE_ARMOR_TRIM_SMITHING_TEMPLATE;
            case Wayfinder -> Items.WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE;
        };
    }

    private Item getMaterialItem(AutoSmith.TrimMaterial material) {
        return switch (material) {
            case Iron -> Items.IRON_INGOT;
            case Gold -> Items.GOLD_INGOT;
            case Lapis -> Items.LAPIS_LAZULI;
            case Resin -> Items.RESIN_BRICK;
            case Copper -> Items.COPPER_INGOT;
            case Quartz -> Items.QUARTZ;
            case Emerald -> Items.EMERALD;
            case Diamond -> Items.DIAMOND;
            case Redstone -> Items.REDSTONE;
            case Amethyst -> Items.AMETHYST_SHARD;
            case Netherite -> Items.NETHERITE_INGOT;
        };
    }

    private boolean hasItem(Item needed) {
        if (this.mc.player == null) {
            return false;
        } else if (this.mc.player.currentScreenHandler instanceof SmithingScreenHandler ss) {
            for (int var5 = 0; var5 < this.getInvSize() + 4; var5++) {
                ItemStack stack = ss.getSlot(var5).getStack();
                if (stack.getItem() == needed) {
                    return true;
                }
            }

            return false;
        } else {
            return false;
        }
    }

    public void onDeactivate() {
        this.session.release();
        this.resetSmithing();
    }

    private void resetSmithing() {
        this.timer = 0;
        this.awaitingResult = this.takingResult = this.smithingConfirmed = this.notified = false;
        this.expectedSlots.clear();
        this.takenOutput = ItemStack.EMPTY;
        this.smithingPos = null;
        this.trimStack = this.materialStack = this.equipmentStack = null;
        this.currentlyLookingFor = null;
        this.processedSlots.clear();
        this.projectedEmpty.clear();
        this.exhaustedArmorTypes.clear();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        this.onDeactivate();
    }

    @EventHandler
    private void onScreenOpened(OpenScreenEvent event) {
        if (event.screen instanceof SmithingScreen && !this.session.active()) {
            this.resetSmithing();
        }
    }

    @EventHandler
    private void onReceive(Receive event) {
        if (this.mc.getNetworkHandler() != null && event.connection == this.mc.getNetworkHandler().getConnection()) {
            if (this.takingResult
                && !event.isCancelled()
                && event.packet instanceof WorldEventS2CPacket packet
                && packet.getEventId() == 1044
                && packet.getPos().equals(this.smithingPos)) {
                this.smithingConfirmed = true;
            }
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player == null
            || this.mc.world == null
            || this.mc.interactionManager == null
            || this.mc.getNetworkHandler() == null
            || this.mc.player.isDead()) {
            this.session.release();
            this.resetSmithing();
        } else if (this.session.failure() != null && this.session.active()) {
            this.abortSmithing(this.session.failure());
        } else if (!(this.mc.currentScreen instanceof SmithingScreen && this.mc.player.currentScreenHandler instanceof SmithingScreenHandler ss)) {
            this.session.release();
            this.resetSmithing();
        } else if (!this.notified) {
            if (this.moduleMode.get() == AutoSmith.ModuleMode.Packet) {
                this.packetBurst(ss);
            } else {
                if (!this.session.active()) {
                    if (!(this.mc.crosshairTarget instanceof BlockHitResult hit)
                        || !this.mc.world.getBlockState(hit.getBlockPos()).isOf(Blocks.SMITHING_TABLE)) {
                        this.abortSmithing("Keep the smithing table in view before starting AutoSmith.");
                        return;
                    }

                    if (!this.session.bind(ss, true)) {
                        return;
                    }

                    this.smithingPos = hit.getBlockPos().toImmutable();
                    this.captureState(ss);
                }

                if (this.session.menu() == ss && this.matchesState(ss) && ss.getCursorStack().isEmpty()) {
                    if (this.takingResult) {
                        if (!this.smithingConfirmed) {
                            if (BepSettings.pauseOnLag() && TickRate.INSTANCE.getTimeSinceLastTick() > 2.0F) {
                                this.takeStarted = System.nanoTime();
                            }

                            if (System.nanoTime() - this.takeStarted > 5000000000L) {
                                this.abortSmithing("No server confirmation for the smithing result; inspect the inventory.");
                            }

                            return;
                        }

                        if (this.countOutput(ss, this.takenOutput) <= this.outputBefore) {
                            this.abortSmithing("Smithing output did not reach your inventory.");
                            return;
                        }

                        this.takingResult = false;
                        this.takenOutput = ItemStack.EMPTY;
                    }

                    if (++this.timer >= BepSettings.containerClickDelay()) {
                        this.timer = 0;
                        if (InventoryAutomation.get().clean()) {
                            ItemStack base = ss.getSlot(1).getStack();
                            ItemStack output = ss.getSlot(3).getStack();
                            if (!base.isEmpty()) {
                                Item pattern = this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade
                                    ? Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE
                                    : this.getNeededPatternItem(base);
                                Item material = this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade
                                    ? Items.NETHERITE_INGOT
                                    : this.getNeededMaterialItem(base);
                                if (pattern == null || material == null) {
                                    this.abortSmithing("Invalid smithing base item.");
                                    return;
                                }

                                if (this.supply(ss, 0, pattern)) {
                                    return;
                                }

                                if (this.supply(ss, 2, material)) {
                                    return;
                                }
                            }

                            if (!output.isEmpty()) {
                                if (!this.awaitingResult || this.session.resultApplied(1, this.validOutput(base, output))) {
                                    if (!this.validOutput(base, output)) {
                                        this.abortSmithing("Unexpected smithing result.");
                                    } else {
                                        this.takenOutput = output.copy();
                                        this.outputBefore = this.countOutput(ss, this.takenOutput);
                                        int templateCount = ss.getSlot(0).getStack().getCount();
                                        int materialCount = ss.getSlot(2).getStack().getCount();
                                        this.smithingConfirmed = false;
                                        this.takingResult = true;
                                        this.takeStarted = System.nanoTime();
                                        if (!this.click(ss, 3)) {
                                            this.takingResult = false;
                                        } else {
                                            if (!ss.getSlot(1).getStack().isEmpty()
                                                || ss.getSlot(0).getStack().getCount() != templateCount - 1
                                                || ss.getSlot(2).getStack().getCount() != materialCount - 1
                                                || this.countOutput(ss, this.takenOutput) <= this.outputBefore) {
                                                this.abortSmithing("No room for the smithing output, or inputs were not consumed.");
                                            }

                                            this.awaitingResult = false;
                                        }
                                    }
                                }
                            } else if (base.isEmpty()) {
                                for (int slot = 4; slot < ss.slots.size(); slot++) {
                                    ItemStack stack = ss.getSlot(slot).getStack();
                                    boolean eligible = this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade
                                        ? this.isValidEquipmentForUpgrading(stack)
                                        : this.isValidEquipmentForTrimming(stack);
                                    if (eligible) {
                                        Item patternx = this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade
                                            ? Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE
                                            : this.getNeededPatternItem(stack);
                                        Item materialx = this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade
                                            ? Items.NETHERITE_INGOT
                                            : this.getNeededMaterialItem(stack);
                                        if (this.hasItem(patternx) && this.hasItem(materialx)) {
                                            this.click(ss, slot);
                                            return;
                                        }
                                    }
                                }

                                this.finished();
                            } else {
                                if (this.awaitingResult) {
                                    this.session.resultApplied(1, false);
                                } else {
                                    this.abortSmithing("The server supplied no smithing result for these inputs.");
                                }
                            }
                        }
                    }
                } else {
                    this.abortSmithing("Smithing inventory or cursor changed. Inspect the menu before restarting.");
                }
            }
        }
    }

    private boolean supply(SmithingScreenHandler menu, int input, Item item) {
        ItemStack stack = menu.getSlot(input).getStack();
        if (stack.isOf(item)) {
            return false;
        } else if (!stack.isEmpty()) {
            this.click(menu, input);
            return true;
        } else {
            for (int slot = 4; slot < menu.slots.size(); slot++) {
                if (menu.getSlot(slot).getStack().isOf(item)) {
                    this.click(menu, slot);
                    return true;
                }
            }

            this.abortSmithing("Required smithing supplies are no longer available.");
            return true;
        }
    }

    private boolean click(SmithingScreenHandler menu, int slot) {
        ItemStack before = menu.getSlot(slot).getStack().copy();
        if (!this.session.click(slot, 0, SlotActionType.QUICK_MOVE, slot == 3 ? -1 : 3)) {
            return false;
        } else if (ItemStack.areEqual(before, menu.getSlot(slot).getStack())) {
            this.abortSmithing("Smithing transfer made no progress. Free inventory space before restarting.");
            return false;
        } else {
            if (slot != 3) {
                this.awaitingResult = true;
            }

            this.captureState(menu);
            return true;
        }
    }

    static boolean withinPacketLimit(int sent, int limit) {
        return sent < limit;
    }

    private void packetBurst(SmithingScreenHandler ss) {
        if (InventoryAutomation.get().clean()) {
            ArrayDeque<ClickSlotC2SPacket> packetQueue = new ArrayDeque<>();

            while (true) {
                ClickSlotC2SPacket packet = this.generateSmithingPacket(ss);
                if (packet == null) {
                    break;
                }

                if (!withinPacketLimit(packetQueue.size(), (Integer)this.packetLimit.get())) {
                    MsgUtil.sendModuleMsg(Lang.tr("Packet limit was hit\u00a7c..! \u00a77You may need to run the module again\u00a7c..."), this.name);
                    break;
                }

                packetQueue.addLast(packet);
            }

            if (BepSettings.debug()) {
                MsgUtil.sendModuleMsg("Sending \u00a7e" + packetQueue.size() + " \u00a77packets" + Utils.rCC() + "..!", this.name);
            }

            while (!packetQueue.isEmpty()) {
                ((ClientConnectionAccessor)this.mc.getNetworkHandler().getConnection()).invokeSendImmediately((Packet<?>)packetQueue.removeFirst(), null, true);
            }

            this.finished();
        }
    }

    private boolean validOutput(ItemStack base, ItemStack output) {
        if (this.operatingMode.get() == AutoSmith.SmithingMode.Upgrade) {
            return output.isOf(this.upgradedItem(base.getItem()));
        } else {
            AutoSmith.ArmorType type = this.getArmorType(base);
            ArmorTrim trim = (ArmorTrim)output.get(DataComponentTypes.TRIM);
            if (type != null && trim != null && output.isOf(base.getItem())) {
                String pattern = switch (type) {
                    case HELMET -> ((AutoSmith.ArmorTrims)this.helmetTrim.get()).label;
                    case CHESTPLATE -> ((AutoSmith.ArmorTrims)this.chestplateTrim.get()).label;
                    case LEGGINGS -> ((AutoSmith.ArmorTrims)this.leggingsTrim.get()).label;
                    case BOOTS -> ((AutoSmith.ArmorTrims)this.bootsTrim.get()).label;
                };

                String material = switch (type) {
                    case HELMET -> ((AutoSmith.TrimMaterial)this.helmetTrimMaterial.get()).label;
                    case CHESTPLATE -> ((AutoSmith.TrimMaterial)this.chestplateTrimMaterial.get()).label;
                    case LEGGINGS -> ((AutoSmith.TrimMaterial)this.leggingsTrimMaterial.get()).label;
                    case BOOTS -> ((AutoSmith.TrimMaterial)this.bootsTrimMaterial.get()).label;
                };
                return pattern.equals(trim.pattern().getIdAsString()) && material.equals(trim.material().getIdAsString());
            } else {
                return false;
            }
        }
    }

    private Item upgradedItem(Item item) {
        if (item == Items.DIAMOND_HELMET) {
            return Items.NETHERITE_HELMET;
        } else if (item == Items.DIAMOND_CHESTPLATE) {
            return Items.NETHERITE_CHESTPLATE;
        } else if (item == Items.DIAMOND_LEGGINGS) {
            return Items.NETHERITE_LEGGINGS;
        } else if (item == Items.DIAMOND_BOOTS) {
            return Items.NETHERITE_BOOTS;
        } else if (item == Items.DIAMOND_SWORD) {
            return Items.NETHERITE_SWORD;
        } else if (item == Items.DIAMOND_PICKAXE) {
            return Items.NETHERITE_PICKAXE;
        } else if (item == Items.DIAMOND_AXE) {
            return Items.NETHERITE_AXE;
        } else if (item == Items.DIAMOND_SHOVEL) {
            return Items.NETHERITE_SHOVEL;
        } else {
            return item == Items.DIAMOND_HOE ? Items.NETHERITE_HOE : Items.AIR;
        }
    }

    private int countOutput(SmithingScreenHandler menu, ItemStack output) {
        int count = 0;

        for (int slot = 4; slot < menu.slots.size(); slot++) {
            ItemStack stack = menu.getSlot(slot).getStack();
            if (ItemStack.areItemsAndComponentsEqual(stack, output)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private void captureState(SmithingScreenHandler menu) {
        this.expectedSlots.clear();

        for (Slot slot : menu.slots) {
            this.expectedSlots.add(slot.getStack().copy());
        }
    }

    private boolean matchesState(SmithingScreenHandler menu) {
        if (this.expectedSlots.size() != menu.slots.size()) {
            return false;
        } else {
            for (int slot = 0; slot < menu.slots.size(); slot++) {
                if (slot != 3 && !ItemStack.areEqual(this.expectedSlots.get(slot), menu.getSlot(slot).getStack())) {
                    return false;
                }
            }

            return true;
        }
    }

    private void abortSmithing(String reason) {
        this.warning(reason, new Object[0]);
        this.session.release();
        this.notified = true;
    }

    private void finished() {
        if ((Boolean)this.closeOnDone.get()) {
            if (!this.session.active()) {
                this.mc.player.closeHandledScreen();
            } else if (!this.session.close()) {
                return;
            }
        }

        if (this.chatFeedback) {
            MsgUtil.sendModuleMsg(Lang.tr("Finished processing available items") + Utils.rCC() + "..!", this.name);
        }

        if ((Boolean)this.pingOnDone.get()) {
            this.mc
                .player
                .playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, ((Double)this.pingVolume.get()).floatValue(), ThreadLocalRandom.current().nextFloat(0.69F, 1.337F));
        }

        this.notified = true;
        this.session.release();
        if ((Boolean)this.disableOnDone.get()) {
            this.toggle();
        }
    }

    @Nullable
    private ClickSlotC2SPacket generateSmithingPacket(SmithingScreenHandler handler) {
        if (this.mc.player == null) {
            return null;
        } else {
            Int2ObjectMap<ItemStackHash> changedSlots = new Int2ObjectOpenHashMap();
            if (this.trimStack != null && this.materialStack != null && this.equipmentStack != null) {
                ItemStack armorToTrim = this.equipmentStack;
                if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim) && this.getArmorType(armorToTrim) == null) {
                    LogUtil.error("Item in equipment slot was not armor\u00a7c..!", this.name);
                    return null;
                } else {
                    Item neededPattern;
                    Item neededMaterial;
                    if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                        neededPattern = this.getNeededPatternItem(armorToTrim);
                        neededMaterial = this.getNeededMaterialItem(armorToTrim);
                    } else {
                        neededMaterial = Items.NETHERITE_INGOT;
                        neededPattern = Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE;
                    }

                    if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim) && !this.trimStack.isOf(neededPattern)) {
                        changedSlots.put(0, this.hashStack(ItemStack.EMPTY));
                        int shiftClickTargetSlot = this.predictEmptySlot(handler);
                        if (shiftClickTargetSlot == -1) {
                            return null;
                        } else {
                            changedSlots.put(shiftClickTargetSlot, this.hashStack(this.trimStack.copy()));
                            this.trimStack = null;
                            return new ClickSlotC2SPacket(
                                handler.syncId,
                                handler.getRevision(),
                                Shorts.checkedCast(0L),
                                SignedBytes.checkedCast(0L),
                                SlotActionType.QUICK_MOVE,
                                changedSlots,
                                this.hashStack(ItemStack.EMPTY)
                            );
                        }
                    } else if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)
                        && !this.materialStack.isOf(neededMaterial)) {
                        changedSlots.put(2, this.hashStack(ItemStack.EMPTY));
                        int shiftClickTargetSlot = this.predictEmptySlot(handler);
                        if (shiftClickTargetSlot == -1) {
                            return null;
                        } else {
                            changedSlots.put(shiftClickTargetSlot, this.hashStack(this.materialStack.copy()));
                            this.materialStack = null;
                            return new ClickSlotC2SPacket(
                                handler.syncId,
                                handler.getRevision(),
                                Shorts.checkedCast(2L),
                                SignedBytes.checkedCast(0L),
                                SlotActionType.QUICK_MOVE,
                                changedSlots,
                                this.hashStack(ItemStack.EMPTY)
                            );
                        }
                    } else {
                        int trimCount = this.trimStack.getCount();
                        int materialCount = this.materialStack.getCount();
                        changedSlots.put(3, this.hashStack(ItemStack.EMPTY));
                        changedSlots.put(1, this.hashStack(ItemStack.EMPTY));
                        if (trimCount - 1 > 0) {
                            ItemStack newTrimStack = this.trimStack.copyWithCount(trimCount - 1);
                            changedSlots.put(0, this.hashStack(newTrimStack));
                            this.trimStack = newTrimStack;
                        } else {
                            changedSlots.put(0, this.hashStack(ItemStack.EMPTY));
                            this.trimStack = null;
                        }

                        if (materialCount - 1 > 0) {
                            ItemStack newMaterialStack = this.materialStack.copyWithCount(materialCount - 1);
                            changedSlots.put(2, this.hashStack(newMaterialStack));
                            this.materialStack = newMaterialStack;
                        } else {
                            changedSlots.put(2, this.hashStack(ItemStack.EMPTY));
                            this.materialStack = null;
                        }

                        int shiftClickTargetSlot = this.predictEmptySlot(handler);
                        if (shiftClickTargetSlot == -1) {
                            return null;
                        } else {
                            if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                                ItemStack output = new ItemStack(
                                    Registries.ITEM.getEntry(armorToTrim.getItem()), armorToTrim.getCount(), armorToTrim.getComponentChanges()
                                );
                                changedSlots.put(shiftClickTargetSlot, this.hashStack(output));
                            } else {
                                ItemStack output = this.getUpgradedItem(armorToTrim);
                                changedSlots.put(shiftClickTargetSlot, this.hashStack(output));
                            }

                            this.equipmentStack = null;
                            return new ClickSlotC2SPacket(
                                handler.syncId,
                                handler.getRevision(),
                                Shorts.checkedCast(3L),
                                SignedBytes.checkedCast(0L),
                                SlotActionType.QUICK_MOVE,
                                changedSlots,
                                this.hashStack(ItemStack.EMPTY)
                            );
                        }
                    }
                }
            } else {
                if (this.equipmentStack != null) {
                    if (this.materialStack == null) {
                        ItemStack armorToTrim = this.equipmentStack;
                        if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim) && this.getArmorType(armorToTrim) == null) {
                            return null;
                        }

                        Item needed;
                        if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                            needed = this.getNeededMaterialItem(armorToTrim);
                        } else {
                            needed = Items.NETHERITE_INGOT;
                        }

                        for (int n = 4; n < this.getInvSize() + 4; n++) {
                            if (!this.processedSlots.contains(n)) {
                                ItemStack stack = handler.getSlot(n).getStack();
                                if (stack.isOf(needed)) {
                                    this.materialStack = stack;
                                    this.processedSlots.add(n);
                                    this.projectedEmpty.add(n);
                                    this.processedSlots.add(2);
                                    changedSlots.put(2, this.hashStack(stack));
                                    changedSlots.put(n, this.hashStack(ItemStack.EMPTY));
                                    return new ClickSlotC2SPacket(
                                        handler.syncId,
                                        handler.getRevision(),
                                        Shorts.checkedCast(n),
                                        SignedBytes.checkedCast(0L),
                                        SlotActionType.QUICK_MOVE,
                                        changedSlots,
                                        this.hashStack(ItemStack.EMPTY)
                                    );
                                }
                            }
                        }
                    } else {
                        ItemStack armorToTrimx = this.equipmentStack;
                        if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim) && this.getArmorType(armorToTrimx) == null) {
                            return null;
                        }

                        Item needed;
                        if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                            needed = this.getNeededPatternItem(armorToTrimx);
                        } else {
                            needed = Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE;
                        }

                        for (int nx = 4; nx < this.getInvSize() + 4; nx++) {
                            if (!this.processedSlots.contains(nx)) {
                                ItemStack stack = handler.getSlot(nx).getStack();
                                if (stack.isOf(needed)) {
                                    this.trimStack = stack;
                                    this.processedSlots.add(nx);
                                    this.projectedEmpty.add(nx);
                                    this.processedSlots.add(0);
                                    changedSlots.put(0, this.hashStack(stack));
                                    changedSlots.put(nx, this.hashStack(ItemStack.EMPTY));
                                    return new ClickSlotC2SPacket(
                                        handler.syncId,
                                        handler.getRevision(),
                                        Shorts.checkedCast(nx),
                                        SignedBytes.checkedCast(0L),
                                        SlotActionType.QUICK_MOVE,
                                        changedSlots,
                                        this.hashStack(ItemStack.EMPTY)
                                    );
                                }
                            }
                        }
                    }
                } else {
                    if (this.currentlyLookingFor == null && ((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                        this.currentlyLookingFor = this.computeLookingFor();
                    }

                    for (int nxx = 4; nxx < this.getInvSize() + 4; nxx++) {
                        if (!this.processedSlots.contains(nxx)) {
                            ItemStack stack = handler.getSlot(nxx).getStack();
                            if ((
                                    ((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)
                                            && this.isValidEquipmentForTrimming(stack)
                                        || ((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Upgrade)
                                            && this.isValidEquipmentForUpgrading(stack)
                                )
                                && (
                                    !((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)
                                        || this.packetSupplyLeft(handler, this.trimStack, this.getNeededPatternItem(stack))
                                            && this.packetSupplyLeft(handler, this.materialStack, this.getNeededMaterialItem(stack))
                                )) {
                                this.equipmentStack = stack;
                                this.processedSlots.add(nxx);
                                this.projectedEmpty.add(nxx);
                                this.processedSlots.add(1);
                                changedSlots.put(1, this.hashStack(stack));
                                changedSlots.put(nxx, this.hashStack(ItemStack.EMPTY));
                                return new ClickSlotC2SPacket(
                                    handler.syncId,
                                    handler.getRevision(),
                                    Shorts.checkedCast(nxx),
                                    SignedBytes.checkedCast(0L),
                                    SlotActionType.QUICK_MOVE,
                                    changedSlots,
                                    this.hashStack(ItemStack.EMPTY)
                                );
                            }
                        }
                    }

                    if (((AutoSmith.SmithingMode)this.operatingMode.get()).equals(AutoSmith.SmithingMode.Trim)) {
                        this.exhaustedArmorTypes.add(this.currentlyLookingFor);
                        this.currentlyLookingFor = null;
                        if (this.exhaustedArmorTypes.size() < 4) {
                            return this.generateSmithingPacket(handler);
                        }
                    }
                }

                return null;
            }
        }
    }

    private ItemStack getUpgradedItem(ItemStack original) {
        if (original.isOf(Items.DIAMOND_HELMET)) {
            return new ItemStack(Items.NETHERITE_HELMET.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_CHESTPLATE)) {
            return new ItemStack(Items.NETHERITE_CHESTPLATE.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_LEGGINGS)) {
            return new ItemStack(Items.NETHERITE_LEGGINGS.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_BOOTS)) {
            return new ItemStack(Items.NETHERITE_BOOTS.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_SWORD)) {
            return new ItemStack(Items.NETHERITE_SWORD.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_PICKAXE)) {
            return new ItemStack(Items.NETHERITE_PICKAXE.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_AXE)) {
            return new ItemStack(Items.NETHERITE_AXE.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else if (original.isOf(Items.DIAMOND_SHOVEL)) {
            return new ItemStack(Items.NETHERITE_SHOVEL.getRegistryEntry(), original.getCount(), original.getComponentChanges());
        } else {
            return original.isOf(Items.DIAMOND_HOE)
                ? new ItemStack(Items.NETHERITE_HOE.getRegistryEntry(), original.getCount(), original.getComponentChanges())
                : original;
        }
    }

    private boolean packetSupplyLeft(SmithingScreenHandler handler, @Nullable ItemStack loaded, @Nullable Item item) {
        if (item == null) {
            return false;
        } else if (loaded != null && loaded.isOf(item)) {
            return true;
        } else {
            for (int n = 4; n < this.getInvSize() + 4; n++) {
                if (!this.processedSlots.contains(n) && handler.getSlot(n).getStack().isOf(item)) {
                    return true;
                }
            }

            return false;
        }
    }

    private AutoSmith.ArmorType computeLookingFor() {
        if (!this.exhaustedArmorTypes.contains(AutoSmith.ArmorType.HELMET)) {
            return AutoSmith.ArmorType.HELMET;
        } else if (!this.exhaustedArmorTypes.contains(AutoSmith.ArmorType.CHESTPLATE)) {
            return AutoSmith.ArmorType.CHESTPLATE;
        } else {
            return !this.exhaustedArmorTypes.contains(AutoSmith.ArmorType.LEGGINGS) ? AutoSmith.ArmorType.LEGGINGS : AutoSmith.ArmorType.BOOTS;
        }
    }

    private int predictEmptySlot(SmithingScreenHandler handler) {
        if (this.mc.player == null) {
            return -1;
        } else {
            for (int n = this.getInvSize() + 3; n >= 4; n--) {
                if (!this.processedSlots.contains(n) || this.projectedEmpty.contains(n)) {
                    if (this.projectedEmpty.contains(n)) {
                        this.projectedEmpty.rem(n);
                        return n;
                    }

                    if (handler.getSlot(n).getStack().isEmpty()) {
                        this.processedSlots.add(n);
                        return n;
                    }
                }
            }

            return -1;
        }
    }

    @Nullable
    private Item getNeededPatternItem(ItemStack armorToTrim) {
        AutoSmith.ArmorType armorType = this.getArmorType(armorToTrim);
        if (armorType == null) {
            return null;
        } else {
            AutoSmith.ArmorTrims trim = switch (armorType) {
                case HELMET -> (AutoSmith.ArmorTrims)this.helmetTrim.get();
                case CHESTPLATE -> (AutoSmith.ArmorTrims)this.chestplateTrim.get();
                case LEGGINGS -> (AutoSmith.ArmorTrims)this.leggingsTrim.get();
                case BOOTS -> (AutoSmith.ArmorTrims)this.bootsTrim.get();
            };
            return this.getTemplateItem(trim);
        }
    }

    @Nullable
    private Item getNeededMaterialItem(ItemStack armorToTrim) {
        AutoSmith.ArmorType armorType = this.getArmorType(armorToTrim);
        if (armorType == null) {
            return null;
        } else {
            AutoSmith.TrimMaterial material = switch (armorType) {
                case HELMET -> (AutoSmith.TrimMaterial)this.helmetTrimMaterial.get();
                case CHESTPLATE -> (AutoSmith.TrimMaterial)this.chestplateTrimMaterial.get();
                case LEGGINGS -> (AutoSmith.TrimMaterial)this.leggingsTrimMaterial.get();
                case BOOTS -> (AutoSmith.TrimMaterial)this.bootsTrimMaterial.get();
            };
            return this.getMaterialItem(material);
        }
    }

    public static enum ArmorMaterials {
        Iron,
        Gold,
        Chain,
        Turtle,
        Leather,
        Diamond,
        Netherite;

        private ArmorMaterials() {
        }
    }

    public static enum ArmorTrims implements Lang.Keyed {
        Eye("minecraft:eye"),
        Vex("minecraft:vex"),
        Rib("minecraft:rib"),
        Bolt("minecraft:bolt"),
        Wild("minecraft:wild"),
        Dune("minecraft:dune"),
        Host("minecraft:host"),
        Ward("minecraft:ward"),
        Tide("minecraft:tide"),
        Flow("minecraft:flow"),
        Coast("minecraft:coast"),
        Snout("minecraft:snout"),
        Spire("minecraft:spire"),
        Raiser("minecraft:raiser"),
        Shaper("minecraft:shaper"),
        Sentry("minecraft:sentry"),
        Silence("minecraft:silence"),
        Wayfinder("minecraft:wayfinder");

        public final String label;

        private ArmorTrims(String label) {
            this.label = label;
        }

        @Override
        public String langKey() {
            return this == Host ? "Host (armor trim)" : this.toString();
        }
    }

    public static enum ArmorType {
        HELMET(3),
        CHESTPLATE(2),
        LEGGINGS(1),
        BOOTS(0);

        public final int slotId;

        private ArmorType(int slotId) {
            this.slotId = slotId;
        }

        public static AutoSmith.ArmorType fromSlotId(int id) {
            return switch (id) {
                case 0 -> BOOTS;
                case 1 -> LEGGINGS;
                case 2 -> CHESTPLATE;
                case 3 -> HELMET;
                default -> null;
            };
        }
    }

    public static enum ModuleMode {
        Packet,
        Interact;

        private ModuleMode() {
        }
    }

    public static enum SmithingMode {
        Trim,
        Upgrade;

        private SmithingMode() {
        }
    }

    public static enum TrimMaterial {
        Iron("minecraft:iron"),
        Gold("minecraft:gold"),
        Lapis("minecraft:lapis"),
        Resin("minecraft:resin"),
        Copper("minecraft:copper"),
        Quartz("minecraft:quartz"),
        Emerald("minecraft:emerald"),
        Diamond("minecraft:diamond"),
        Redstone("minecraft:redstone"),
        Amethyst("minecraft:amethyst"),
        Netherite("minecraft:netherite");

        public final String label;

        private TrimMaterial(String label) {
            this.label = label;
        }
    }
}
