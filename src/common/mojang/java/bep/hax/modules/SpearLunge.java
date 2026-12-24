package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.util.RotationUtils;
import bep.hax.util.SpearCompat;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The spear lunge. A Lunge spear's dash is not a client velocity: the client sends the plain stab the game
 * already sends for a spear, and the server works the dash out from the look it holds and hands it back as
 * a velocity. This module fabricates nothing: it waits for the charge the server gate reads, puts a level
 * look on the wire for the stab's tick, sends the stab at Post (after this tick's move), then hands the
 * hotbar slot back.
 * <p>
 * The slot the server holds is learned from every {@code ServerboundSetCarriedItemPacket} that goes out
 * (vanilla, other modules and this one), so a hotbar key pressed at any point cancels a pending swap instead
 * of letting a stab go out with an item the server no longer has in hand. 26.x also gates the lunge on food:
 * creative or a food level of 7 or more, checked here so a stab never goes out when the server would drop it.
 */
public class SpearLunge extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();

    private final Setting<Integer> amount = this.sgGeneral.add(
        new IntSetting.Builder()
            .name("amount")
            .description("Lunges to spend per airborne trip. Each one costs four points of food exhaustion per enchantment level.")
            .defaultValue(1)
            .range(1, 4)
            .sliderRange(1, 4)
            .build()
    );
    private final Setting<Boolean> swap = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("swap")
            .description("Reach the Lunge spear wherever it sits in the hotbar and hand the slot back once the stab is out. The stab goes out on the last tick the old item's charge still counts, the way a hotbar key and a click land together.")
            .defaultValue(true)
            .build()
    );
    private final Setting<Boolean> levelPitch = this.sgGeneral.add(
        new BoolSetting.Builder()
            .name("level-pitch")
            .description("Put a level look on the wire for the stab and give the camera back the tick after. The dash keeps its heading but loses nothing to the pitch: flat is the whole impulse.")
            .defaultValue(true)
            .build()
    );

    /** Ticks between two stabs. Shorter than any spear charge: it only keeps a spear with no charge gate off a pile. */
    private static final int MIN_INTERVAL = 4;
    /** A wire pitch at or below this is level: the horizontal impulse loses nothing to the look. */
    private static final float WIRE_PITCH = 0.5F;
    /** Below the aura and placement owners: the lunge yields a look another owner already holds. */
    private static final int AIM_PRIORITY = 15;
    /** The 26.x lunge condition: creative, or a food level of at least 7. */
    private static final int MIN_FOOD = 7;

    private int ticks;
    private int uses;
    private int lastStabTick = -100;
    private boolean firing;
    private boolean lookClaimed;
    private boolean restoreAfterStab;
    /** Last hotbar slot seen on the wire: what the server holds in its hand. */
    private int wireSlot = -1;
    /** Slot our temporary swap replaced, or -1 when no swap of ours owns the wire slot. */
    private int swapFrom = -1;
    /** True only while this module sends its own slot packet, so the packet listener can tell it apart. */
    private boolean selfSlotPacket;
    /** Pitch of the last rotation-carrying move packet, or NaN before one goes out. */
    private float sentPitch = Float.NaN;

    public SpearLunge() {
        super(
            Bep.CATEGORY,
            "spear-lunge",
            "Hold jump in the air with a spear enchanted with Lunge: on a full charge the spear's own stab goes out and the server works the dash out from the look it holds. Optional hotbar swap and level look; the count resets when you touch the ground."
        );
    }

    @Override
    public void onActivate() {
        this.ticks = 0;
        this.uses = 0;
        this.lastStabTick = -100;
        this.firing = false;
        this.lookClaimed = false;
        this.restoreAfterStab = false;
        this.swapFrom = -1;
        this.selfSlotPacket = false;
        this.sentPitch = Float.NaN;
        // The client and server start in step; every slot packet that goes out from here on corrects this.
        this.wireSlot = this.mc.player == null ? -1 : this.localSlot();
    }

    @Override
    public void onDeactivate() {
        this.standDown();
        this.uses = 0;
        this.wireSlot = -1;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player == null || this.mc.level == null) {
            return;
        }

        this.ticks++;
        if (this.restoreAfterStab) {
            this.restoreAfterStab = false;
            this.restoreSlot();
        }

        if (!this.wanted()) {
            this.standDown();
            return;
        }

        if (this.uses >= (Integer)this.amount.get() || this.ticks - this.lastStabTick < MIN_INTERVAL) {
            return;
        }

        if (!this.spearReady()) {
            return;
        }

        if (!this.claimLook()) {
            this.standDown();
            return;
        }

        this.firing = true;
    }

    @EventHandler
    private void onTickPost(Post event) {
        if (!this.firing) {
            return;
        }

        this.firing = false;
        if (this.wireLevel()) {
            this.sendStab();
        } else {
            this.standDown();
        }
    }

    @EventHandler(priority = -200)
    private void onPacketSend(Send event) {
        if (event.isCancelled() || !(event.packet instanceof ServerboundSetCarriedItemPacket packet)) {
            return;
        }

        int slot = packet.getSlot();
        if (this.selfSlotPacket) {
            this.wireSlot = slot;
            return;
        }

        // A slot packet from vanilla (hotbar key, slot resync) or another module: that choice owns the slot.
        this.wireSlot = slot;
        this.swapFrom = -1;
    }

    @EventHandler
    private void onSent(Sent event) {
        if (this.mc.player != null && this.mc.level != null && event.packet instanceof ServerboundMovePlayerPacket packet && packet.hasRotation()) {
            this.sentPitch = packet.getXRot(0.0F);
        }
    }

    private boolean wanted() {
        LocalPlayer player = this.mc.player;
        return player != null
            && this.mc.level != null
            && this.mc.getConnection() != null
            && this.mc.gui.screen() == null
            && this.mc.options.keyJump.isDown()
            && !player.isUsingItem()
            && player.isAlive()
            && !player.isSpectator()
            && !player.isFallFlying()
            && !player.onGround()
            && !player.isPassenger()
            && !player.isInWater()
            && !player.isInLava()
            && (player.isCreative() || player.getFoodData().getFoodLevel() >= MIN_FOOD)
            && this.synced();
    }

    /** Our swap is on the wire, or the wire holds the same slot as the player's own selection. */
    private boolean synced() {
        return this.swapFrom >= 0 || this.wireSlot == this.localSlot();
    }

    /**
     * The Lunge spear in the server's hand and charged enough for the stab the server would take. When the
     * spear is only in the hotbar the swap goes out here, in the same tick as the stab, so the server reads
     * the spear in its hand and the charge the player already holds: a slot change resets no attack ticker.
     */
    private boolean spearReady() {
        LocalPlayer player = this.mc.player;
        int slot = this.wireSlot;
        ItemStack current = player.getInventory().getItem(slot);
        if (SpearCompat.lungeLevel(current) > 0) {
            return SpearCompat.ready(player, current);
        }

        if (!(Boolean)this.swap.get() || this.swapFrom >= 0) {
            return false;
        }

        int spear = this.lungeSpearSlot();
        if (spear < 0) {
            return false;
        }

        ItemStack stack = player.getInventory().getItem(spear);
        if (!SpearCompat.chargedForSwap(player, stack)) {
            return false;
        }

        this.swapFrom = slot;
        this.sendSlot(spear);
        return true;
    }

    private boolean claimLook() {
        if (!(Boolean)this.levelPitch.get()) {
            return true;
        }

        RotationUtils rotation = RotationUtils.getInstance();
        this.lookClaimed = rotation.setRotationSilentInstant(this, AIM_PRIORITY, rotation.getServerYaw(), 0.0F);
        return this.lookClaimed;
    }

    private boolean wireLevel() {
        return !(Boolean)this.levelPitch.get() || !Float.isNaN(this.sentPitch) && Math.abs(this.sentPitch) <= WIRE_PITCH;
    }

    private void dropLook() {
        if (this.lookClaimed) {
            this.lookClaimed = false;
            RotationUtils.getInstance().clearRotations(this);
        }
    }

    private void sendStab() {
        LocalPlayer player = this.mc.player;
        if (player == null || this.mc.getConnection() == null) {
            this.standDown();
            return;
        }

        // Read the server's hand again: a slot packet sent since Pre has the last word on what is held.
        int slot = this.wireSlot;
        ItemStack spear = player.getInventory().getItem(slot);
        if (SpearCompat.lungeLevel(spear) <= 0) {
            this.standDown();
            return;
        }

        boolean swappedIn = slot != this.localSlot();
        if (swappedIn ? !SpearCompat.chargedForSwap(player, spear) : !SpearCompat.ready(player, spear)) {
            this.standDown();
            return;
        }

        SpearCompat.stab(player, spear);
        this.uses++;
        this.lastStabTick = this.ticks;
        this.restoreAfterStab = this.swapFrom >= 0;
        this.dropLook();
        this.dbg(String.format("spear-lunge: stab, level %d, slot %d", SpearCompat.lungeLevel(spear), slot));
    }

    private void sendSlot(int slot) {
        ClientPacketListener connection = this.mc.getConnection();
        if (connection == null) {
            return;
        }

        this.selfSlotPacket = true;
        try {
            connection.send(new ServerboundSetCarriedItemPacket(slot));
        } finally {
            this.selfSlotPacket = false;
        }

        this.wireSlot = slot;
    }

    /** Hands the slot back to where it was before our swap, unless the player has moved the slot since. */
    private void restoreSlot() {
        int from = this.swapFrom;
        this.swapFrom = -1;
        if (from < 0 || this.wireSlot == from) {
            return;
        }

        if (this.localSlot() != from) {
            return;
        }

        this.sendSlot(from);
    }

    private void standDown() {
        this.firing = false;
        this.restoreAfterStab = false;
        this.dropLook();
        this.restoreSlot();
        if (this.mc.player == null || this.mc.player.onGround()) {
            this.uses = 0;
        }
    }

    private int lungeSpearSlot() {
        LocalPlayer player = this.mc.player;
        int best = -1;
        int bestLevel = 0;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            int level = SpearCompat.lungeLevel(player.getInventory().getItem(i));
            if (level > bestLevel) {
                bestLevel = level;
                best = i;
            }
        }

        return best;
    }

    private int localSlot() {
        return SpearCompat.selectedSlot(this.mc.player);
    }

    private void dbg(String msg) {
        if (BepSettings.debug()) {
            this.info("%s", new Object[]{msg});
        }
    }
}
