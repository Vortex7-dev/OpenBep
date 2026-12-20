package bep.hax.mixin.accessor;

import com.mojang.realmsclient.client.Request;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({Request.class})
public interface RealmsRequestAccessor {
    @Accessor("url")
    String getUrl();
}
