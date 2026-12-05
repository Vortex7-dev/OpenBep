package bep.hax.util;

import bep.hax.config.BepSettings;
import com.google.common.base.Suppliers;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.TelemetryEventType;
import net.minecraft.client.telemetry.TelemetryPropertyMap.Builder;

public final class TelemetryGate implements TelemetryEventSender {
    private static final Set<TelemetryEventType> REPORTED = ConcurrentHashMap.newKeySet();
    private final Supplier<TelemetryEventSender> sender;

    public TelemetryGate(Supplier<TelemetryEventSender> factory) {
        this.sender = Suppliers.memoize(factory::get);
    }

    public void send(TelemetryEventType type, Consumer<Builder> buildFunction) {
        if (BepSettings.Early.blockTelemetry()) {
            if (BepSettings.Early.debug() && REPORTED.add(type)) {
                BepSettings.Early.log("block-telemetry kept the " + type.id() + " telemetry event in the client.");
            }
        } else {
            this.sender.get().send(type, buildFunction);
        }
    }
}
