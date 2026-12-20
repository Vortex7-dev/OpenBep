package bep.hax.util;

import bep.hax.config.BepSettings;
import com.google.common.base.Suppliers;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.session.telemetry.TelemetrySender;
import net.minecraft.client.session.telemetry.TelemetryEventType;
import net.minecraft.client.session.telemetry.PropertyMap.Builder;

public final class TelemetryGate implements TelemetrySender {
    private static final Set<TelemetryEventType> REPORTED = ConcurrentHashMap.newKeySet();
    private final Supplier<TelemetrySender> sender;

    public TelemetryGate(Supplier<TelemetrySender> factory) {
        this.sender = Suppliers.memoize(factory::get);
    }

    public void send(TelemetryEventType type, Consumer<Builder> buildFunction) {
        if (BepSettings.Early.blockTelemetry()) {
            if (BepSettings.Early.debug() && REPORTED.add(type)) {
                BepSettings.Early.log("block-telemetry kept the " + type.getId() + " telemetry event in the client.");
            }
        } else {
            this.sender.get().send(type, buildFunction);
        }
    }
}
