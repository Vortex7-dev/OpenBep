package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.util.InventoryManager;
import bep.hax.util.RotationUtils;
import bep.hax.util.SpearCompat;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Sent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The spear lunge. A Lunge spear's dash is not a client velocity: the client sends the plain stab the game
 * already sends for a spear, and the server works the dash out from the look it holds and hands it back as
 * a velocity. This module fabricates nothing: it waits for the charge the server gate reads, puts a level
 * look on the wire one tick ahead, sends the swap and then the stab at the head of the next tick (before
 * that tick's move, the order vanilla uses), then hands the hotbar slot back.
 * <p>
 * The held slot is never guessed: the server slot comes from InventoryManager (kept in step with every slot
 * packet, the join and the server's own slot packets) and a swap goes through SwapManager, which reserves the
 * slot, refuses to act while an item is in use or a higher-priority owner holds it, and gives the slot back
 * to the player's current selection once the stab is out. 26.x also gates the lunge on food: creative or a
 * food level of 7 or more, checked here so a stab never goes out when the server would drop it.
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
            .description("Reach the Lunge spear wherever it sits in the hotbar, stab with the spear in the server's hand, then hand the slot back to your selection.")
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
    private boolean lookClaimed;
    /** Pitch of the last look the server holds: the camera pitch at activation, then every rotation packet seen. */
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
        this.lookClaimed = false;
        this.sentPitch = this.mc.player == null ? Float.NaN : this.mc.player.getXRot();
    }

    @Override
    public void onDeactivate() {
        this.standDown();
        this.uses = 0;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player == null || this.mc.level == null) {
            return;
        }

        this.ticks++;
        if (!this.wanted()) {
            this.standDown();
            return;
        }

        if (this.uses >= (Integer)this.amount.get()
            || this.ticks - this.lastStabTick < MIN_INTERVAL
            || !this.spearCharged()) {
            if (this.lookClaimed) {
                this.standDown();
            }
            return;
        }

        // The STAB goes out here, at the head of the tick and before its movement packet, so the look the
        // server holds when it reads the STAB is the one this tick started with. Put the level look on the
        // wire one tick ahead and stab once the sent look is level; this tick's own movement packet then
        // gives the camera look back, after the STAB.
        if (!this.wireLevel()) {
            if (!this.claimLook()) {
                this.standDown();
            }
            return;
        }

        // The swap, when one is needed, goes out here too: HELD_ITEM_CHANGE then STAB, as vanilla sends a
        // hotbar key followed by an attack in the same tick, and before this tick's end counts the charge.
        if (!this.spearReady()) {
            return;
        }

        this.sendStab();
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
            && (player.isCreative() || player.getFoodData().getFoodLevel() >= MIN_FOOD);
    }

    /**
     * The charge gate alone: the Lunge spear in the server's hand is charged enough for the stab the server
     * would take, or (swap on) a Lunge spear in the hotbar is charged for the swap. Never swaps, so the look
     * can be levelled a tick before the slot moves. Without the swap, a selection vanilla has not sent yet is
     * synced here first. The charge is judged against the spear's own attack speed when the local hand holds
     * another item, since the local attack-speed attribute belongs to that item.
     */
    private boolean spearCharged() {
        LocalPlayer player = this.mc.player;
        SwapManager swaps = SwapManager.getInstance();
        int slot = swaps.getServerSlot();
        if (!this.validSlot(slot)) {
            return false;
        }

        ItemStack current = player.getInventory().getItem(slot);
        if (SpearCompat.lungeLevel(current) > 0) {
            return SpearCompat.lungeLevel(player.getMainHandItem()) > 0
                ? SpearCompat.ready(player, current)
                : SpearCompat.chargedForSwap(player, current);
        }

        if (swaps.isHolding(this)) {
            return false;
        }

        if ((Boolean)this.swap.get()) {
            int spear = this.lungeSpearSlot();
            return spear >= 0 && spear != slot && SpearCompat.chargedForSwap(player, player.getInventory().getItem(spear));
        }

        // No swap: the spear must be the item the player actually holds. Vanilla sends no slot packet for a
        // hotbar key until the next action, so bring the server's hand up to the local selection first.
        if (InventoryManager.getInstance().isDesynced() && SpearCompat.lungeLevel(player.getMainHandItem()) > 0) {
            swaps.syncSelection();
        }

        return false;
    }

    /**
     * Brings the Lunge spear into the server's hand when it is only in the hotbar: the swap goes through
     * SwapManager here, in the same tick as the stab, so the server reads the spear in its hand and the
     * charge the player already holds: a slot change resets no attack ticker.
     */
    private boolean spearReady() {
        LocalPlayer player = this.mc.player;
        SwapManager swaps = SwapManager.getInstance();
        int slot = swaps.getServerSlot();
        if (!this.validSlot(slot)) {
            return false;
        }

        ItemStack current = player.getInventory().getItem(slot);
        if (SpearCompat.lungeLevel(current) > 0) {
            return SpearCompat.lungeLevel(player.getMainHandItem()) > 0
                ? SpearCompat.ready(player, current)
                : SpearCompat.chargedForSwap(player, current);
        }

        if (swaps.isHolding(this) || !(Boolean)this.swap.get()) {
            return false;
        }

        int spear = this.lungeSpearSlot();
        if (spear < 0 || spear == slot) {
            return false;
        }

        ItemStack stack = player.getInventory().getItem(spear);
        if (!SpearCompat.chargedForSwap(player, stack)) {
            return false;
        }

        return swaps.hold(this, spear, SwapManager.Priority.STRIKE, 1) && swaps.getServerSlot() == spear;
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
        return !(Boolean)this.levelPitch.get()
            || !Float.isNaN(this.sentPitch) && Math.abs(this.sentPitch) <= WIRE_PITCH;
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

        // The server's hand is the one that stabs: read its slot again, a swap or another owner may have moved it.
        int slot = SwapManager.getInstance().getServerSlot();
        if (!this.validSlot(slot)) {
            this.standDown();
            return;
        }

        ItemStack spear = player.getInventory().getItem(slot);
        if (SpearCompat.lungeLevel(spear) <= 0) {
            this.standDown();
            return;
        }

        // The local attack-speed attribute belongs to the item in the local hand: with a Lunge spear there the
        // vanilla gate is exact, otherwise the charge is judged against the spear's own attack speed.
        boolean spearInHand = SpearCompat.lungeLevel(player.getMainHandItem()) > 0;
        if (spearInHand ? !SpearCompat.ready(player, spear) : !SpearCompat.chargedForSwap(player, spear)) {
            this.standDown();
            return;
        }

        SpearCompat.stab(player, spear);
        this.uses++;
        this.lastStabTick = this.ticks;
        this.dropLook();
        this.dbg(String.format("spear-lunge: stab, level %d, slot %d", SpearCompat.lungeLevel(spear), slot));
    }

    private void standDown() {
        this.dropLook();
        // Gives a slot this module borrowed back to the player's current selection, as soon as the tick allows.
        SwapManager.getInstance().releaseNow(this);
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

    private boolean validSlot(int slot) {
        return this.mc.player != null && slot >= 0 && slot < Inventory.getSelectionSize();
    }

    private void dbg(String msg) {
        if (BepSettings.debug()) {
            this.info("%s", new Object[]{msg});
        }
    }
}
