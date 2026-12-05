package bep.hax.modules;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult.Type;

public class StashMoverSelectionHandler {
    private static StashMoverSelectionHandler INSTANCE;
    private final StashMoverSelectionHandler.SelectionClick selectionClick = new StashMoverSelectionHandler.SelectionClick();

    public StashMoverSelectionHandler() {
    }

    public static void init() {
        if (INSTANCE == null) {
            INSTANCE = new StashMoverSelectionHandler();
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onInteractBlock(InteractBlockEvent event) {
        StashMover module = (StashMover)Modules.get().get(StashMover.class);
        if (module != null) {
            if (this.selectionClick.shouldCancel(module.isSelecting())) {
                event.cancel();
                this.selectBlock(module, event.result.getBlockPos());
            }
        }
    }

    @EventHandler(
        priority = 200
    )
    private void onStartBreakingBlock(StartBreakingBlockEvent event) {
        StashMover module = (StashMover)Modules.get().get(StashMover.class);
        if (module != null) {
            if (this.selectionClick.shouldCancel(module.isSelecting())) {
                event.cancel();
                this.selectBlock(module, event.blockPos);
            }
        }
    }

    private void selectBlock(StashMover module, BlockPos pos) {
        if (module.isSelecting() && this.selectionClick.select()) {
            module.handleBlockSelectionPublic(pos);
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        this.selectionClick.reset();
    }

    @EventHandler
    private void onTick(Pre event) {
        this.selectionClick.reset();
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            StashMover module = (StashMover)Modules.get().get(StashMover.class);
            if (module != null) {
                if (module.isSelecting()) {
                    if (MeteorClient.mc.options.attackKey.isPressed()) {
                        MeteorClient.mc.options.attackKey.setPressed(false);
                        if (MeteorClient.mc.crosshairTarget != null && MeteorClient.mc.crosshairTarget.getType() == Type.BLOCK) {
                            BlockHitResult hit = (BlockHitResult)MeteorClient.mc.crosshairTarget;
                            BlockPos pos = hit.getBlockPos();
                            this.selectBlock(module, pos);
                        }
                    }

                    if (MeteorClient.mc.options.inventoryKey.wasPressed()) {
                        module.cancelSelection();
                        ChatUtils.info("\u00a7cSelection cancelled", new Object[0]);
                        return;
                    }
                }
            }
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            StashMover module = (StashMover)Modules.get().get(StashMover.class);
            if (module != null && !module.isActive() && module.isSelecting()) {
                if (module.getSelectionMode() != StashMover.SelectionMode.NONE) {
                    BlockPos selectionPos1 = module.getSelectionPos1();
                    if (selectionPos1 != null) {
                        BlockPos currentPos = MeteorClient.mc.crosshairTarget != null && MeteorClient.mc.crosshairTarget.getType() == Type.BLOCK
                            ? ((BlockHitResult)MeteorClient.mc.crosshairTarget).getBlockPos()
                            : MeteorClient.mc.player.getBlockPos();
                        Box selectionBox = new Box(
                            Math.min(selectionPos1.getX(), currentPos.getX()),
                            Math.min(selectionPos1.getY(), currentPos.getY()),
                            Math.min(selectionPos1.getZ(), currentPos.getZ()),
                            Math.max(selectionPos1.getX(), currentPos.getX()) + 1,
                            Math.max(selectionPos1.getY(), currentPos.getY()) + 1,
                            Math.max(selectionPos1.getZ(), currentPos.getZ()) + 1
                        );
                        boolean isInput = module.getSelectionMode() == StashMover.SelectionMode.INPUT_FIRST
                            || module.getSelectionMode() == StashMover.SelectionMode.INPUT_SECOND;
                        SettingColor color = isInput ? new SettingColor(0, 255, 0, 100) : new SettingColor(0, 100, 255, 100);
                        event.renderer.box(selectionBox, color, color, ShapeMode.Both, 0);
                        Box corner1 = new Box(
                            selectionPos1.getX(),
                            selectionPos1.getY(),
                            selectionPos1.getZ(),
                            selectionPos1.getX() + 1,
                            selectionPos1.getY() + 1,
                            selectionPos1.getZ() + 1
                        );
                        event.renderer.box(corner1, new SettingColor(255, 255, 0, 200), new SettingColor(255, 255, 0, 100), ShapeMode.Both, 0);
                    }
                }

                module.renderAreas(event);
            }
        }
    }

    static final class SelectionClick {
        private boolean consumed;

        SelectionClick() {
        }

        boolean shouldCancel(boolean selecting) {
            return selecting || this.consumed;
        }

        boolean select() {
            if (this.consumed) {
                return false;
            } else {
                this.consumed = true;
                return true;
            }
        }

        void reset() {
            this.consumed = false;
        }
    }
}
