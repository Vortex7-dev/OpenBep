package bep.hax.modules;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.util.Identifier;
import net.minecraft.entity.attribute.EntityAttributeModifier.Operation;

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

    static double efficiency(EntityAttributeInstance attribute, Set<Identifier> handIds, Collection<EntityAttributeModifier> stackModifiers) {
        Map<Identifier, EntityAttributeModifier> modifiers = new HashMap<>();

        for (EntityAttributeModifier modifier : attribute.getModifiers()) {
            if (!handIds.contains(modifier.id())) {
                modifiers.put(modifier.id(), modifier);
            }
        }

        for (EntityAttributeModifier modifierx : stackModifiers) {
            modifiers.put(modifierx.id(), modifierx);
        }

        double base = attribute.getBaseValue();

        for (EntityAttributeModifier modifierx : modifiers.values()) {
            if (modifierx.operation() == Operation.ADD_VALUE) {
                base += modifierx.value();
            }
        }

        double value = base;

        for (EntityAttributeModifier modifierxx : modifiers.values()) {
            if (modifierxx.operation() == Operation.ADD_MULTIPLIED_BASE) {
                value += base * modifierxx.value();
            }
        }

        for (EntityAttributeModifier modifierxxx : modifiers.values()) {
            if (modifierxxx.operation() == Operation.ADD_MULTIPLIED_TOTAL) {
                value *= 1.0 + modifierxxx.value();
            }
        }

        return ((EntityAttribute)attribute.getAttribute().value()).clamp(value);
    }
}
