package bep.hax.accessor;

import meteordevelopment.meteorclient.utils.misc.MBlockPos;

public interface IHighwayBuilder {
    boolean bephax$isPavingPlace();

    void bephax$stallPlacement(int ticks);

    boolean bephax$shouldLockLine();

    void bephax$snapToLine(MBlockPos pos);
}
