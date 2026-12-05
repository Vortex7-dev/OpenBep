package bep.hax.mixin.meteor;

import bep.hax.managers.DeepSwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.InventoryManager;
import bep.hax.util.TickPacer;
import bep.hax.util.combat.TotemRefill;
import java.util.Arrays;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.combat.AutoTotem;
import meteordevelopment.meteorclient.systems.modules.combat.AutoTotem.Mode;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(
    value = {AutoTotem.class},
    remap = false
)
public abstract class AutoTotemMixin extends Module {
    @Shadow
    @Final
    private Setting<Mode> mode;
    @Shadow
    @Final
    private Setting<Integer> delay;
    @Shadow
    @Final
    private Setting<Integer> health;
    @Shadow
    @Final
    private Setting<Boolean> elytra;
    @Shadow
    @Final
    private Setting<Boolean> fall;
    @Shadow
    @Final
    private Setting<Boolean> explosion;
    @Shadow
    public boolean locked;
    @Shadow
    private int totems;
    @Shadow
    private int ticks;
    @Unique
    private Setting<Boolean> bephax$atomicSwap;
    @Unique
    private Setting<Boolean> bephax$popRefill;
    @Unique
    private boolean bephax$refillPending;
    @Unique
    private boolean bephax$refillAfterPop;
    @Unique
    private ClientPlayerEntity bephax$refillPlayer;
    @Unique
    private ClientWorld bephax$refillWorld;
    @Unique
    private final int[] bephax$answeredAt = new int[41];

    public AutoTotemMixin(Category category, String name, String description) {
        super(category, name, description);
    }

    @Inject(
        method = {"<init>"},
        at = {@At("TAIL")}
    )
    private void bephax$init(CallbackInfo ci) {
        DeepSwapManager.getInstance();
        SettingGroup sg = this.settings.createGroup("Grim Swap");
        this.bephax$atomicSwap = sg.add(
            ((Builder)((Builder)((Builder)new Builder().name("atomic-swap"))
                        .description("Equip the totem with a single offhand swap click instead of two cursor clicks. Safe with a container open."))
                    .defaultValue(true))
                .build()
        );
        this.bephax$popRefill = sg.add(
            ((Builder)((Builder)((Builder)new Builder().name("instant-pop-refill"))
                        .description("Requests an immediate refill on a pop, settling movement before the swap when needed."))
                    .defaultValue(true))
                .build()
        );
    }

    @Unique
    @EventHandler(
        priority = 201
    )
    private void bephax$onTickHead(Pre event) {
        if (this.mc.player != null && this.mc.world != null && this.mc.player.isAlive()) {
            if ((Boolean)this.bephax$atomicSwap.get()) {
                this.bephax$updateLock();
            }

            this.bephax$tryRefill(false);
        }
    }

    @Inject(
        method = {"onTick"},
        at = {@At("HEAD")},
        cancellable = true
    )
    private void bephax$onTick(Pre event, CallbackInfo ci) {
        if (this.mc.player != null && this.mc.world != null && this.mc.player.isAlive()) {
            if (this.bephax$refillPending) {
                ci.cancel();
                this.bephax$tryRefill(true);
                if (this.bephax$refillPending || !(Boolean)this.bephax$atomicSwap.get()) {
                    return;
                }
            }

            if ((Boolean)this.bephax$atomicSwap.get()) {
                ci.cancel();
            }
        } else {
            this.bephax$clearRefill();
            ci.cancel();
        }
    }

    @Unique
    private void bephax$updateLock() {
        FindItemResult result = InvUtils.find(new Item[]{Items.TOTEM_OF_UNDYING});
        this.totems = result.count();
        if (this.totems <= 0) {
            this.locked = false;
        } else if (this.ticks >= (Integer)this.delay.get()) {
            boolean low = this.mc.player.getHealth()
                    + this.mc.player.getAbsorptionAmount()
                    - PlayerUtils.possibleHealthReductions((Boolean)this.explosion.get(), (Boolean)this.fall.get())
                <= ((Integer)this.health.get()).intValue();
            boolean ely = (Boolean)this.elytra.get() && this.mc.player.isGliding();
            this.locked = this.mode.get() == Mode.Strict || this.mode.get() == Mode.Smart && (low || ely);
            if (this.locked && !this.mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING) && !this.bephax$unanswered(40)) {
                this.bephax$refillPending = true;
                this.bephax$refillPlayer = this.mc.player;
                this.bephax$refillWorld = this.mc.world;
            }

            this.ticks = 0;
            return;
        }

        this.ticks++;
    }

    @Unique
    @EventHandler(
        priority = 200
    )
    private void bephax$onPop(Receive event) {
        if (this.isActive() && (Boolean)this.bephax$popRefill.get()) {
            if (event.packet instanceof EntityStatusS2CPacket p && p.getStatus() == 35) {
                ClientPlayerEntity player = this.mc.player;
                ClientWorld world = this.mc.world;
                if (player != null && world != null) {
                    this.mc
                        .execute(
                            () -> {
                                if (this.isActive()
                                    && (Boolean)this.bephax$popRefill.get()
                                    && this.mc.player == player
                                    && this.mc.world == world
                                    && p.getEntity(world) == player) {
                                    if (!player.getInventory().getStack(this.bephax$heldSlot()).contains(DataComponentTypes.DEATH_PROTECTION)) {
                                        this.bephax$refillPending = true;
                                        this.bephax$refillAfterPop = true;
                                        this.bephax$refillPlayer = player;
                                        this.bephax$refillWorld = world;
                                        this.bephax$tryRefill(true);
                                    }
                                }
                            }
                        );
                }
            }
        }
    }

    @Unique
    @EventHandler(
        priority = 200
    )
    private void bephax$onTickPost(Post event) {
        this.bephax$tryRefill(true);
    }

    @Unique
    private void bephax$tryRefill(boolean click) {
        if (this.bephax$refillPending) {
            if (this.isActive()
                && this.mc.player != null
                && this.mc.world != null
                && this.mc.player.isAlive()
                && this.mc.player == this.bephax$refillPlayer
                && this.mc.world == this.bephax$refillWorld) {
                if (!this.bephax$refillAfterPop && this.mc.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
                    this.bephax$clearRefill();
                } else {
                    int source = this.bephax$source();
                    if (source < 0) {
                        if (!this.bephax$hasTotem()) {
                            this.bephax$clearRefill();
                        }
                    } else if (!click) {
                        if (this.bephax$clickSlot(source) >= 0) {
                            DeepSwapManager.getInstance().claimUrgentClick();
                        }
                    } else {
                        if (this.bephax$offhandSwap(source)) {
                            this.bephax$clearRefill();
                        }
                    }
                }
            } else {
                this.bephax$clearRefill();
            }
        }
    }

    @Unique
    private int bephax$source() {
        PlayerInventory inventory = this.mc.player.getInventory();
        DeepSwapManager deepSwap = DeepSwapManager.getInstance();
        int held = this.bephax$heldSlot();
        int selected = inventory.getSelectedSlot();
        int best = -1;
        int bestRank = Integer.MAX_VALUE;

        for (int slot = 0; slot < 36; slot++) {
            if (inventory.getStack(slot).isOf(Items.TOTEM_OF_UNDYING) && !this.bephax$unanswered(slot)) {
                int rank = TotemRefill.sourceRank(slot, held, selected, deepSwap.isReservedByOther(this, slot) || deepSwap.heldByOther(this, slot));
                if (rank < bestRank) {
                    best = slot;
                    bestRank = rank;
                }
            }
        }

        return best;
    }

    @Unique
    private boolean bephax$hasTotem() {
        PlayerInventory inventory = this.mc.player.getInventory();

        for (int slot = 0; slot < 36; slot++) {
            if (inventory.getStack(slot).isOf(Items.TOTEM_OF_UNDYING)) {
                return true;
            }
        }

        return false;
    }

    @Unique
    private int bephax$heldSlot() {
        int server = InventoryManager.getInstance().getServerSlot();
        return PlayerInventory.isValidHotbarIndex(server) ? server : ((PlayerInventoryAccessor)this.mc.player.getInventory()).getSelectedSlot();
    }

    @Unique
    private boolean bephax$unanswered(int slot) {
        return TickPacer.clientTick() < this.bephax$answeredAt[slot];
    }

    @Unique
    private int bephax$roundTripTicks() {
        PlayerListEntry info = this.mc.getNetworkHandler() == null ? null : this.mc.getNetworkHandler().getPlayerListEntry(this.mc.player.getUuid());
        return Math.max(0, info == null ? 0 : info.getLatency()) / 50 + 2;
    }

    public void onDeactivate() {
        this.bephax$clearRefill();
    }

    @Unique
    @EventHandler
    private void bephax$onGameLeft(GameLeftEvent event) {
        this.bephax$clearRefill();
        Arrays.fill(this.bephax$answeredAt, 0);
    }

    @Unique
    private void bephax$clearRefill() {
        DeepSwapManager.getInstance().releaseUrgentClick();
        this.bephax$refillPending = false;
        this.bephax$refillAfterPop = false;
        this.bephax$refillPlayer = null;
        this.bephax$refillWorld = null;
    }

    @Unique
    private int bephax$clickSlot(int invSlot) {
        if (this.mc.interactionManager == null) {
            return -1;
        } else if (this.mc.player.isUsingItem() && this.mc.player.getActiveHand() == Hand.OFF_HAND) {
            return -1;
        } else {
            ScreenHandler menu = this.mc.player.currentScreenHandler;
            return !menu.getCursorStack().isEmpty() ? -1 : this.bephax$containerSlotId(menu, invSlot);
        }
    }

    @Unique
    private boolean bephax$offhandSwap(int invSlot) {
        int slotId = this.bephax$clickSlot(invSlot);
        if (slotId >= 0 && DeepSwapManager.getInstance().reserveUrgentClick()) {
            if (!InventoryManager.getInstance().click(this.mc.player.currentScreenHandler, slotId, 40, SlotActionType.SWAP)) {
                return false;
            } else {
                this.bephax$answeredAt[invSlot] = this.bephax$answeredAt[40] = TickPacer.clientTick() + this.bephax$roundTripTicks();
                return true;
            }
        } else {
            return false;
        }
    }

    @Unique
    private int bephax$containerSlotId(ScreenHandler menu, int invSlot) {
        if (menu instanceof PlayerScreenHandler) {
            return SlotUtils.indexToId(invSlot);
        } else {
            for (Slot slot : menu.slots) {
                if (slot.inventory == this.mc.player.getInventory() && slot.getIndex() == invSlot) {
                    return slot.id;
                }
            }

            return -1;
        }
    }
}
