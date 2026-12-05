package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.config.BepSettings;
import bep.hax.managers.SwapManager;
import bep.hax.mixin.accessor.PlayerInventoryAccessor;
import bep.hax.util.GrimUtils;
import bep.hax.util.Lang;
import bep.hax.util.PlacementUtils;
import bep.hax.util.RotationUtils;
import java.util.Set;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.item.AxeItem;
import net.minecraft.item.ItemStack;
import net.minecraft.block.Blocks;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.block.BlockState;
import net.minecraft.util.hit.BlockHitResult;

public class Stripper extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Integer> axeSlot = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("axe-slot")).description("Hotbar slot for axe (1-9)")).defaultValue(1))
                .range(1, 9)
                .sliderRange(1, 9)
                .build()
        );
    private final Setting<Integer> stripDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("strip-delay")).description("Ticks to wait before stripping")).defaultValue(1))
                .range(0, 40)
                .sliderRange(0, 40)
                .build()
        );
    private final Setting<Integer> breakDelay = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("break-delay")).description("Ticks to wait before breaking")).defaultValue(1))
                .range(0, 40)
                .sliderRange(0, 40)
                .build()
        );
    private final Setting<Integer> rotationTime = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("rotation-time")).description("Ticks to hold rotation before action")).defaultValue(1))
                .range(0, 20)
                .sliderRange(0, 20)
                .build()
        );
    private final Setting<Boolean> autoMine = this.sgGeneral
        .add(
            ((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)((meteordevelopment.meteorclient.settings.BoolSetting.Builder)new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                            .name("auto-mine"))
                        .description("Automatically mine the stripped log"))
                    .defaultValue(true))
                .build()
        );
    private Stripper.State state = Stripper.State.WAITING_FOR_FIRST_LOG;
    private BlockPos targetPos = null;
    private BlockPos workingPos = null;
    private int tickTimer = 0;
    private int rotationTimer = 0;
    private boolean firstLogDetected = false;
    private static final Set<Block> LOGS = Set.of(
        Blocks.OAK_LOG,
        Blocks.SPRUCE_LOG,
        Blocks.BIRCH_LOG,
        Blocks.JUNGLE_LOG,
        Blocks.ACACIA_LOG,
        Blocks.DARK_OAK_LOG,
        Blocks.MANGROVE_LOG,
        Blocks.CHERRY_LOG,
        Blocks.PALE_OAK_LOG,
        Blocks.BAMBOO_BLOCK,
        Blocks.CRIMSON_STEM,
        Blocks.WARPED_STEM,
        Blocks.OAK_WOOD,
        Blocks.SPRUCE_WOOD,
        Blocks.BIRCH_WOOD,
        Blocks.JUNGLE_WOOD,
        Blocks.ACACIA_WOOD,
        Blocks.DARK_OAK_WOOD,
        Blocks.MANGROVE_WOOD,
        Blocks.CHERRY_WOOD,
        Blocks.PALE_OAK_WOOD,
        Blocks.CRIMSON_HYPHAE,
        Blocks.WARPED_HYPHAE
    );
    private static final Set<Block> STRIPPED_LOGS = Set.of(
        Blocks.STRIPPED_OAK_LOG,
        Blocks.STRIPPED_SPRUCE_LOG,
        Blocks.STRIPPED_BIRCH_LOG,
        Blocks.STRIPPED_JUNGLE_LOG,
        Blocks.STRIPPED_ACACIA_LOG,
        Blocks.STRIPPED_DARK_OAK_LOG,
        Blocks.STRIPPED_MANGROVE_LOG,
        Blocks.STRIPPED_CHERRY_LOG,
        Blocks.STRIPPED_PALE_OAK_LOG,
        Blocks.STRIPPED_BAMBOO_BLOCK,
        Blocks.STRIPPED_CRIMSON_STEM,
        Blocks.STRIPPED_WARPED_STEM,
        Blocks.STRIPPED_OAK_WOOD,
        Blocks.STRIPPED_SPRUCE_WOOD,
        Blocks.STRIPPED_BIRCH_WOOD,
        Blocks.STRIPPED_JUNGLE_WOOD,
        Blocks.STRIPPED_ACACIA_WOOD,
        Blocks.STRIPPED_DARK_OAK_WOOD,
        Blocks.STRIPPED_MANGROVE_WOOD,
        Blocks.STRIPPED_CHERRY_WOOD,
        Blocks.STRIPPED_PALE_OAK_WOOD,
        Blocks.STRIPPED_CRIMSON_HYPHAE,
        Blocks.STRIPPED_WARPED_HYPHAE
    );

    public Stripper() {
        super(Bep.CATEGORY, "stripper", "Strips and breaks logs after you place the first one");
    }

    public void onActivate() {
        this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
        this.targetPos = null;
        this.workingPos = null;
        this.tickTimer = 0;
        this.rotationTimer = 0;
        this.firstLogDetected = false;
        MiningInput.getInstance();
        this.info("Place a log to set the working position", new Object[0]);
    }

    public void onDeactivate() {
        this.cancelMining();
        SwapManager.getInstance().releaseNow(this);
        this.targetPos = null;
        this.workingPos = null;
        this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
        this.firstLogDetected = false;
    }

    @EventHandler
    private void onTick(Pre event) {
        if (this.mc.player != null && this.mc.world != null && this.mc.interactionManager != null) {
            Miner miner = (Miner)Modules.get().get(Miner.class);
            if (this.mc.player.isAlive()
                && this.mc.currentScreen == null
                && !this.mc.player.isUsingItem()
                && !MiningInput.baritoneActive()
                && (miner == null || !miner.isActive())) {
                if (this.tickTimer > 0) {
                    this.tickTimer--;
                } else if (this.state == Stripper.State.WAITING_FOR_FIRST_LOG || this.targetPos != null && this.workingPos != null) {
                    if (this.targetPos != null) {
                        Stripper.State recovered = recoverTargetState(this.state, this.mc.world.getBlockState(this.targetPos));
                        if (recovered != this.state) {
                            this.cancelMining();
                            this.state = recovered;
                            this.rotationTimer = (Integer)this.rotationTime.get();
                            this.tickTimer = recovered == Stripper.State.WAIT_BEFORE_NEXT ? (Integer)this.breakDelay.get() : 0;
                            if (recovered == Stripper.State.WAITING_FOR_FIRST_LOG) {
                                this.targetPos = null;
                                this.workingPos = null;
                                this.firstLogDetected = false;
                            }

                            return;
                        }
                    }

                    switch (this.state) {
                        case WAITING_FOR_FIRST_LOG:
                            BlockPos playerPos = this.mc.player.getBlockPos();

                            for (int x = -3; x <= 3; x++) {
                                for (int y = -1; y <= 2; y++) {
                                    for (int z = -3; z <= 3; z++) {
                                        BlockPos checkPos = playerPos.add(x, y, z);
                                        Block block = this.mc.world.getBlockState(checkPos).getBlock();
                                        if (LOGS.contains(block) && !this.firstLogDetected) {
                                            this.workingPos = checkPos;
                                            this.targetPos = checkPos;
                                            this.firstLogDetected = true;
                                            this.info("Working position set", new Object[0]);
                                            this.state = Stripper.State.ROTATING_TO_STRIP;
                                            this.rotationTimer = (Integer)this.rotationTime.get();
                                            return;
                                        }
                                    }
                                }
                            }
                            break;
                        case ROTATING_TO_PLACE:
                            if (this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            BlockHitResult hit = PlacementUtils.getSupportHit(this.workingPos, this.mc.player.getBlockInteractionRange());
                            if (hit == null) {
                                return;
                            }

                            Vec3d target = hit.getPos();
                            if (!this.aimedAt(target, hit.getBlockPos())) {
                                return;
                            }

                            this.rotationTimer--;
                            if (this.rotationTimer <= 0) {
                                this.state = Stripper.State.PLACING_LOG;
                            }
                            break;
                        case PLACING_LOG:
                            if (this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            int logSlot = this.findLogInInventory();
                            if (logSlot == -1) {
                                this.error("No logs in inventory", new Object[0]);
                                this.toggle();
                                return;
                            }

                            BlockHitResult hitResult = PlacementUtils.getSupportHit(this.workingPos, this.mc.player.getBlockInteractionRange());
                            if (hitResult == null || !this.mc.world.getBlockState(this.workingPos).isReplaceable()) {
                                return;
                            }

                            if (!SwapManager.getInstance().hold(this, logSlot, 35, false, 2)) {
                                return;
                            }

                            ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(logSlot);
                            Vec3d targetx = hitResult.getPos();
                            if (!this.aimedAt(targetx, hitResult.getBlockPos())) {
                                return;
                            }

                            this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hitResult);
                            this.mc.player.swingHand(Hand.MAIN_HAND);
                            this.state = Stripper.State.WAIT_AFTER_PLACE;
                            this.tickTimer = BepSettings.placeDelay();
                            this.targetPos = this.workingPos;
                            break;
                        case WAIT_AFTER_PLACE:
                            if (this.workingPos != null && LOGS.contains(this.mc.world.getBlockState(this.workingPos).getBlock())) {
                                this.state = Stripper.State.ROTATING_TO_STRIP;
                                this.rotationTimer = (Integer)this.rotationTime.get();
                            } else {
                                this.state = Stripper.State.ROTATING_TO_PLACE;
                                this.rotationTimer = (Integer)this.rotationTime.get();
                            }
                            break;
                        case ROTATING_TO_STRIP:
                            if (this.targetPos == null || this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            BlockHitResult hitx = PlacementUtils.getBlockHit(this.targetPos, this.mc.player.getBlockInteractionRange());
                            if (hitx == null) {
                                return;
                            }

                            Vec3d targetx2 = hitx.getPos();
                            if (!this.aimedAt(targetx2, hitx.getBlockPos())) {
                                return;
                            }

                            this.rotationTimer--;
                            if (this.rotationTimer <= 0) {
                                this.state = Stripper.State.STRIPPING;
                            }
                            break;
                        case STRIPPING:
                            if (this.targetPos == null || this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            int slot = (Integer)this.axeSlot.get() - 1;
                            ItemStack stack = this.mc.player.getInventory().getStack(slot);
                            if (stack.isEmpty() || !(stack.getItem() instanceof AxeItem)) {
                                this.error("No axe in slot %s", new Object[]{this.axeSlot.get()});
                                this.toggle();
                                return;
                            }

                            BlockHitResult hitResultx = PlacementUtils.getBlockHit(this.targetPos, this.mc.player.getBlockInteractionRange());
                            if (hitResultx == null) {
                                return;
                            }

                            if (!SwapManager.getInstance().hold(this, slot, 35, false, 2)) {
                                return;
                            }

                            ((PlayerInventoryAccessor)this.mc.player.getInventory()).setSelectedSlot(slot);
                            Vec3d targetxx = hitResultx.getPos();
                            if (!this.aimedAt(targetxx, hitResultx.getBlockPos())) {
                                return;
                            }

                            this.mc.interactionManager.interactBlock(this.mc.player, Hand.MAIN_HAND, hitResultx);
                            this.mc.player.swingHand(Hand.MAIN_HAND);
                            this.state = Stripper.State.WAIT_AFTER_STRIP;
                            this.tickTimer = (Integer)this.stripDelay.get();
                            break;
                        case WAIT_AFTER_STRIP:
                            if (this.targetPos != null && STRIPPED_LOGS.contains(this.mc.world.getBlockState(this.targetPos).getBlock())) {
                                if ((Boolean)this.autoMine.get()) {
                                    this.state = Stripper.State.ROTATING_TO_BREAK;
                                    this.rotationTimer = (Integer)this.rotationTime.get();
                                } else {
                                    this.state = Stripper.State.WAIT_BEFORE_NEXT;
                                    this.tickTimer = (Integer)this.breakDelay.get();
                                }
                            } else if (this.targetPos != null && LOGS.contains(this.mc.world.getBlockState(this.targetPos).getBlock())) {
                                this.state = Stripper.State.ROTATING_TO_STRIP;
                                this.rotationTimer = (Integer)this.rotationTime.get();
                            } else {
                                this.state = Stripper.State.WAIT_BEFORE_NEXT;
                                this.tickTimer = (Integer)this.breakDelay.get();
                            }
                            break;
                        case ROTATING_TO_BREAK:
                            if (this.targetPos == null || this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            BlockHitResult hitxx = PlacementUtils.getBlockHit(this.targetPos, this.mc.player.getBlockInteractionRange());
                            if (hitxx == null) {
                                return;
                            }

                            Vec3d targetxx2 = hitxx.getPos();
                            if (!this.aimedAt(targetxx2, hitxx.getBlockPos())) {
                                return;
                            }

                            this.rotationTimer--;
                            if (this.rotationTimer <= 0) {
                                this.state = Stripper.State.BREAKING;
                            }
                            break;
                        case BREAKING:
                            if (this.targetPos == null || this.workingPos == null) {
                                this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                                return;
                            }

                            if (this.mc.world.getBlockState(this.targetPos).isReplaceable()) {
                                this.finishBreak();
                                return;
                            }

                            if (!STRIPPED_LOGS.contains(this.mc.world.getBlockState(this.targetPos).getBlock()) || this.mc.player.isUsingItem()) {
                                return;
                            }

                            BlockHitResult hitxxx = PlacementUtils.getBlockHit(this.targetPos, this.mc.player.getBlockInteractionRange());
                            if (hitxxx == null) {
                                return;
                            }

                            MiningInput.getInstance().mine(this, this.targetPos, (Integer)this.axeSlot.get() - 1);
                            if (this.mc.world.getBlockState(this.targetPos).isReplaceable()) {
                                this.state = Stripper.State.WAIT_AFTER_BREAK;
                                this.tickTimer = 2;
                            }
                            break;
                        case WAIT_AFTER_BREAK:
                            if (this.targetPos != null && !this.mc.world.getBlockState(this.targetPos).isReplaceable()) {
                                this.state = Stripper.State.BREAKING;
                                this.tickTimer = 1;
                            } else {
                                this.finishBreak();
                            }
                            break;
                        case WAIT_BEFORE_NEXT:
                            if (this.findLogInInventory() != -1) {
                                this.state = Stripper.State.ROTATING_TO_PLACE;
                                this.rotationTimer = (Integer)this.rotationTime.get();
                            } else {
                                this.info("No more logs in inventory", new Object[0]);
                                this.toggle();
                            }
                    }
                } else {
                    this.cancelMining();
                    this.state = Stripper.State.WAITING_FOR_FIRST_LOG;
                    this.targetPos = null;
                    this.workingPos = null;
                    this.firstLogDetected = false;
                }
            } else {
                this.cancelMining();
            }
        } else {
            this.cancelMining();
        }
    }

    static Stripper.State recoverTargetState(Stripper.State phase, BlockState target) {
        boolean log = LOGS.contains(target.getBlock());
        boolean stripped = STRIPPED_LOGS.contains(target.getBlock());

        return switch (phase) {
            case ROTATING_TO_PLACE, PLACING_LOG -> log
                ? Stripper.State.ROTATING_TO_STRIP
                : (stripped ? Stripper.State.WAIT_AFTER_STRIP : (target.isReplaceable() ? phase : Stripper.State.WAITING_FOR_FIRST_LOG));
            default -> phase;
            case ROTATING_TO_STRIP, STRIPPING -> log
                ? phase
                : (
                    stripped
                        ? Stripper.State.WAIT_AFTER_STRIP
                        : (target.isReplaceable() ? Stripper.State.WAIT_BEFORE_NEXT : Stripper.State.WAITING_FOR_FIRST_LOG)
                );
            case ROTATING_TO_BREAK, BREAKING, WAIT_AFTER_BREAK -> stripped
                ? phase
                : (log ? Stripper.State.ROTATING_TO_STRIP : (target.isReplaceable() ? Stripper.State.WAIT_BEFORE_NEXT : Stripper.State.WAITING_FOR_FIRST_LOG));
        };
    }

    private void cancelMining() {
        MiningInput.getInstance().release(this);
        RotationUtils.getInstance().release(this);
    }

    private void finishBreak() {
        this.cancelMining();
        this.state = Stripper.State.WAIT_BEFORE_NEXT;
        this.tickTimer = (Integer)this.breakDelay.get();
    }

    private boolean aimedAt(Vec3d point, BlockPos pos) {
        RotationUtils rotation = RotationUtils.getInstance();
        float[] aim = RotationUtils.getRotationsTo(this.mc.player.getEyePos(), point);
        return rotation.setRotationSilent(this, 35, aim[0], aim[1], BepSettings.aimTurnSpeed())
            && rotation.isAlignedFor(this)
            && GrimUtils.sentAimHitsBlock(pos);
    }

    private int findLogInInventory() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.mc.player.getInventory().getStack(i);
            if (!stack.isEmpty()) {
                Block block = Block.getBlockFromItem(stack.getItem());
                if (LOGS.contains(block)) {
                    return i;
                }
            }
        }

        return -1;
    }

    public String getInfoString() {
        return Lang.tr(this.state.toString().replace("_", " "));
    }

    static enum State {
        WAITING_FOR_FIRST_LOG,
        ROTATING_TO_PLACE,
        PLACING_LOG,
        WAIT_AFTER_PLACE,
        ROTATING_TO_STRIP,
        STRIPPING,
        WAIT_AFTER_STRIP,
        ROTATING_TO_BREAK,
        BREAKING,
        WAIT_AFTER_BREAK,
        WAIT_BEFORE_NEXT;

        private State() {
        }
    }
}
