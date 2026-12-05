package bep.hax.modules;

import bep.hax.Bep;
import bep.hax.util.Lang;
import bep.hax.util.MsgUtil;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.util.Hand;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.block.BedBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.BlockState;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.block.RespawnAnchorBlock;

public class AntiSpawnSet extends Module {
    private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
    private final Setting<Boolean> blockBeds = this.sgGeneral
        .add(((Builder)((Builder)((Builder)new Builder().name("block-beds")).description("Prevents setting spawn on beds.")).defaultValue(true)).build());
    private final Setting<Boolean> blockAnchors = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("block-anchors")).description("Prevents setting spawn on respawn anchors.")).defaultValue(true))
                .build()
        );
    private final Setting<Boolean> notify = this.sgGeneral
        .add(
            ((Builder)((Builder)((Builder)new Builder().name("notify")).description("Sends a chat message when a spawn set attempt is blocked."))
                    .defaultValue(true))
                .build()
        );

    public AntiSpawnSet() {
        super(Bep.CATEGORY, "anti-spawn-set", "Prevents setting your spawn point on beds or respawn anchors.");
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (this.mc.player != null && this.mc.world != null) {
            Hand hand = this.mc.player.getMainHandStack().isEmpty() ? Hand.MAIN_HAND : event.hand;
            if (this.blocksInteraction(event.result, hand, this.mc.player.getMainHandStack(), this.mc.player.getOffHandStack())) {
                event.cancel();
            }
        }
    }

    public boolean blocksInteraction(BlockHitResult hit, Hand hand, ItemStack mainHand, ItemStack offhand) {
        if (this.isActive() && this.mc.player != null && this.mc.world != null && hand == Hand.MAIN_HAND) {
            if (ScaffoldPlacementRules.suppressesBlockUse(this.mc.player.shouldCancelInteraction(), mainHand.isEmpty(), offhand.isEmpty())) {
                return false;
            } else {
                BlockPos pos = hit.getBlockPos();
                BlockState state = this.mc.world.getBlockState(pos);
                if ((Boolean)this.blockBeds.get() && state.getBlock() instanceof BedBlock) {
                    if ((Boolean)this.notify.get()) {
                        MsgUtil.sendModuleMsg(Lang.tr("Blocked bed spawn set."), this.name);
                    }

                    return true;
                } else if ((Boolean)this.blockAnchors.get()
                    && state.getBlock() instanceof RespawnAnchorBlock
                    && ScaffoldPlacementRules.anchorMaySetSpawn(
                        (Integer)state.get(RespawnAnchorBlock.CHARGES),
                        mainHand.isOf(Items.GLOWSTONE),
                        offhand.isOf(Items.GLOWSTONE)
                    )) {
                    if ((Boolean)this.notify.get()) {
                        MsgUtil.sendModuleMsg(Lang.tr("Blocked respawn anchor interaction."), this.name);
                    }

                    return true;
                } else {
                    return false;
                }
            }
        } else {
            return false;
        }
    }
}
