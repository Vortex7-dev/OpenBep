package bep.hax.mixin;

import bep.hax.accessor.EmotePoseAccess;
import bep.hax.util.prox.emote.EmoteInstance;
import bep.hax.util.prox.emote.EmotePose;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin({PlayerEntityRenderState.class})
public class PlayerEntityRenderStateEmoteMixin implements EmotePoseAccess {
    @Unique
    private EmotePose bephax$emotePose;
    @Unique
    private EmoteInstance bephax$emoteInstance;

    public PlayerEntityRenderStateEmoteMixin() {
    }

    @Override
    public EmotePose bephax$getEmotePose() {
        return this.bephax$emotePose;
    }

    @Override
    public void bephax$setEmotePose(EmotePose pose) {
        this.bephax$emotePose = pose;
    }

    @Override
    public EmoteInstance bephax$getEmoteInstance() {
        return this.bephax$emoteInstance;
    }

    @Override
    public void bephax$setEmoteInstance(EmoteInstance instance) {
        this.bephax$emoteInstance = instance;
    }
}
