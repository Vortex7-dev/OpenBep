package bep.hax.modules.macro;

import bep.hax.util.ContainerGeometry;
import bep.hax.util.InventoryManager;
import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.entity.Entity;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.network.packet.Packet;
import net.minecraft.block.BlockState;
import net.minecraft.network.packet.c2s.play.ButtonClickC2SPacket;
import net.minecraft.network.packet.c2s.play.ClickSlotC2SPacket;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.RenameItemC2SPacket;
import net.minecraft.network.packet.c2s.play.SelectMerchantTradeC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;

final class MacroMenuTracker {
    private ScreenHandler menu;
    private MacroMenuIdentity identity;
    private final MacroMenuIdentity.Opening opening = new MacroMenuIdentity.Opening();
    private int session;
    private String lastEntitySource;
    private int lastEntityAge = -1;

    MacroMenuTracker() {
    }

    static boolean affectsMenu(Packet<?> packet) {
        return packet instanceof PlayerInteractBlockC2SPacket
            || packet instanceof PlayerInteractEntityC2SPacket interact && !((InventoryManager.IPlayerInteractEntityC2SPacket)interact).isAttackPacket()
            || packet instanceof CloseHandledScreenC2SPacket
            || packet instanceof ClickSlotC2SPacket
            || packet instanceof ButtonClickC2SPacket
            || packet instanceof RenameItemC2SPacket
            || packet instanceof SelectMerchantTradeC2SPacket;
    }

    void tick() {
        this.opening.tick();
    }

    void onSent(Packet<?> packet) {
        if (packet instanceof CloseHandledScreenC2SPacket) {
            this.clear();
        } else if (MeteorClient.mc.player != null && MeteorClient.mc.world != null) {
            String source;
            if (packet instanceof PlayerInteractBlockC2SPacket use) {
                BlockPos hit = use.getBlockHitResult().getBlockPos();
                BlockState state = MeteorClient.mc.world.getBlockState(hit);
                if (state.createScreenHandlerFactory(MeteorClient.mc.world, hit) == null && !(state.getBlock() instanceof EnderChestBlock)) {
                    return;
                }

                BlockPos pos = ContainerGeometry.canonical(MeteorClient.mc.world, hit);
                source = MeteorClient.mc.world.getRegistryKey().getValue()
                    + ":block:"
                    + pos.getX()
                    + ":"
                    + pos.getY()
                    + ":"
                    + pos.getZ();
            } else {
                if (!(packet instanceof PlayerInteractEntityC2SPacket interact)) {
                    return;
                }

                if (((InventoryManager.IPlayerInteractEntityC2SPacket)interact).isAttackPacket()) {
                    return;
                }

                Entity entity = MeteorClient.mc.world.getEntityById(((InventoryManager.IPlayerInteractEntityC2SPacket)interact).getTargetEntityId());
                source = entity == null ? null : MeteorClient.mc.world.getRegistryKey().getValue() + ":entity:" + entity.getUuidAsString();
                if (source != null && source.equals(this.lastEntitySource) && MeteorClient.mc.player.age == this.lastEntityAge) {
                    return;
                }

                this.lastEntitySource = source;
                this.lastEntityAge = MeteorClient.mc.player.age;
            }

            this.opening.arm(source);
        }
    }

    void onScreen(Screen screen) {
        if (screen instanceof HandledScreen<?> container && MeteorClient.mc.player != null) {
            ScreenHandler opened = container.getScreenHandler();
            if (opened != this.menu) {
                String pendingSource = this.opening.consume();
                String source = opened == MeteorClient.mc.player.playerScreenHandler ? "player-inventory" : pendingSource;
                this.menu = opened;
                this.identity = new MacroMenuIdentity(
                    ++this.session,
                    screen.getClass().getSimpleName(),
                    this.menu.getClass().getSimpleName(),
                    screen.getTitle().getString(),
                    this.menu.slots.size(),
                    source
                );
            }
        } else {
            this.clear();
        }
    }

    MacroMenuIdentity current() {
        if (MeteorClient.mc.player != null
            && MeteorClient.mc.currentScreen instanceof HandledScreen<?> screen
            && screen.getScreenHandler() == MeteorClient.mc.player.currentScreenHandler) {
            if (screen.getScreenHandler() != this.menu) {
                this.onScreen(screen);
            }

            return this.identity;
        } else {
            return null;
        }
    }

    void clear() {
        this.menu = null;
        this.identity = null;
        this.opening.clear();
    }
}
