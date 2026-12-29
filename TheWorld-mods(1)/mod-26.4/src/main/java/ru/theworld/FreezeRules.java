package ru.theworld;

import java.util.UUID;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Кто двигается в остановленном времени. */
public final class FreezeRules {
    /** Сколько тиков успевает пролететь брошенное в остановке, прежде чем зависнуть. */
    private static final int FLIGHT_TICKS = 4;

    public static volatile UUID serverStopper;
    public static volatile UUID clientStopper;

    private FreezeRules() {
    }

    private static UUID stopper(Level level) {
        return level.isClientSide() ? clientStopper : serverStopper;
    }

    /** Может ли этот игрок действовать прямо сейчас. */
    public static boolean isHeld(Player player) {
        UUID stopper = stopper(player.level());
        return stopper != null && !stopper.equals(player.getUUID()) && !player.isSpectator();
    }

    /** null - оставить поведение игры, true - заморозить, false - пусть двигается. */
    public static Boolean override(Entity entity) {
        UUID stopper = stopper(entity.level());
        if (stopper == null || entity instanceof Player) {
            return null;
        }
        for (Entity passenger : entity.getPassengers()) {
            if (stopper.equals(passenger.getUUID())) {
                return false;
            }
        }
        if (entity instanceof Projectile projectile && projectile.tickCount < FLIGHT_TICKS) {
            return isAboutToHit(projectile);
        }
        return true;
    }

    /** Нож замирает перед самой целью, а не втыкается в неё. */
    private static boolean isAboutToHit(Projectile projectile) {
        Vec3 start = projectile.position();
        Vec3 end = start.add(projectile.getDeltaMovement().scale(1.5));
        AABB path = projectile.getBoundingBox().expandTowards(projectile.getDeltaMovement().scale(1.5)).inflate(0.5);
        Entity owner = projectile.getOwner();
        return !projectile.level().getEntities(projectile, path, other ->
                other instanceof LivingEntity
                        && other != owner
                        && other.isAlive()
                        && other.getBoundingBox().inflate(0.3).clip(start, end).isPresent()
        ).isEmpty();
    }
}
