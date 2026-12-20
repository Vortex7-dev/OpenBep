package bep.hax.modules;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;

final class BepMineProgress {
    BepMineProgress() {
    }

    static double reach(double configured, double attribute) {
        return Double.isFinite(configured) && Double.isFinite(attribute) ? Math.max(0.0, Math.min(configured, attribute + 1.0 - 0.2)) : 0.0;
    }

    static boolean targetAllowed(boolean breakable, boolean inRange, boolean withinBorder, boolean restricted) {
        return breakable && inRange && withinBorder && !restricted;
    }

    static float speedWithEfficiency(float speed, double efficiency) {
        return speed > 1.0F ? speed + (float)efficiency : speed;
    }

    static double efficiency(AttributeInstance attribute, Set<Identifier> handIds, Collection<AttributeModifier> stackModifiers) {
        Map<Identifier, AttributeModifier> modifiers = new HashMap<>();

        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (!handIds.contains(modifier.id())) {
                modifiers.put(modifier.id(), modifier);
            }
        }

        for (AttributeModifier modifierx : stackModifiers) {
            modifiers.put(modifierx.id(), modifierx);
        }

        double base = attribute.getBaseValue();

        for (AttributeModifier modifierx : modifiers.values()) {
            if (modifierx.operation() == Operation.ADD_VALUE) {
                base += modifierx.amount();
            }
        }

        double value = base;

        for (AttributeModifier modifierxx : modifiers.values()) {
            if (modifierxx.operation() == Operation.ADD_MULTIPLIED_BASE) {
                value += base * modifierxx.amount();
            }
        }

        for (AttributeModifier modifierxxx : modifiers.values()) {
            if (modifierxxx.operation() == Operation.ADD_MULTIPLIED_TOTAL) {
                value *= 1.0 + modifierxxx.amount();
            }
        }

        return ((Attribute)attribute.getAttribute().value()).sanitizeValue(value);
    }
}
