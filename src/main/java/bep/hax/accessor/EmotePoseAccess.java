package bep.hax.accessor;

import bep.hax.util.prox.emote.EmoteInstance;
import bep.hax.util.prox.emote.EmotePose;

public interface EmotePoseAccess {
    EmotePose bephax$getEmotePose();

    void bephax$setEmotePose(EmotePose var1);

    EmoteInstance bephax$getEmoteInstance();

    void bephax$setEmoteInstance(EmoteInstance var1);
}
