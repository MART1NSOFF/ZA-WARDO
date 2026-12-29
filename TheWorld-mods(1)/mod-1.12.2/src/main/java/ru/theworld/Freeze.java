package ru.theworld;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IProjectile;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Замораживание сущностей через forge-поле updateBlocked (без coremod). */
public final class Freeze {
    private static final String TAG = "theworldFrozen";
    private static final int FLIGHT_TICKS = 4;

    public static volatile UUID serverStopper;
    public static volatile UUID clientStopper;

    private Freeze() {
    }

    public static UUID stopper(World world) {
        return world.isRemote ? clientStopper : serverStopper;
    }

    public static boolean isHeld(EntityPlayer player) {
        UUID stopper = stopper(player.world);
        return stopper != null && !stopper.equals(player.getUniqueID()) && !player.isSpectator();
    }

    public static void apply(World world) {
        UUID stopper = stopper(world);
        if (stopper == null) {
            return;
        }
        for (Entity entity : world.loadedEntityList) {
            update(entity, stopper);
        }
        for (Entity entity : world.weatherEffects) {
            update(entity, stopper);
        }
    }

    public static void update(Entity entity, UUID stopper) {
        if (entity instanceof EntityPlayer) {
            return;
        }
        boolean moves = false;
        for (Entity passenger : entity.getPassengers()) {
            if (stopper.equals(passenger.getUniqueID())) {
                moves = true;
            }
        }
        boolean projectile = entity instanceof IProjectile || entity instanceof EntityFireball;
        if (!moves && projectile && entity.ticksExisted < FLIGHT_TICKS) {
            moves = !isAboutToHit(entity, stopper);
        }
        if (moves) {
            thaw(entity);
        } else {
            block(entity);
        }
    }

    private static void block(Entity entity) {
        if (entity.updateBlocked) {
            return;
        }
        entity.updateBlocked = true;
        entity.getEntityData().setBoolean(TAG, true);
        // Убираем дрожание: прошлое положение = текущему.
        entity.prevPosX = entity.lastTickPosX = entity.posX;
        entity.prevPosY = entity.lastTickPosY = entity.posY;
        entity.prevPosZ = entity.lastTickPosZ = entity.posZ;
        entity.prevRotationYaw = entity.rotationYaw;
        entity.prevRotationPitch = entity.rotationPitch;
        if (entity instanceof EntityLivingBase) {
            EntityLivingBase living = (EntityLivingBase) entity;
            living.prevRenderYawOffset = living.renderYawOffset;
            living.prevRotationYawHead = living.rotationYawHead;
            living.prevLimbSwingAmount = living.limbSwingAmount;
            living.prevSwingProgress = living.swingProgress;
        }
    }

    public static void thaw(Entity entity) {
        if (entity.getEntityData().getBoolean(TAG)) {
            entity.updateBlocked = false;
            entity.getEntityData().removeTag(TAG);
        }
    }

    private static boolean isAboutToHit(Entity entity, UUID stopper) {
        double dx = entity.motionX * 1.5;
        double dy = entity.motionY * 1.5;
        double dz = entity.motionZ * 1.5;
        Vec3d start = new Vec3d(entity.posX, entity.posY, entity.posZ);
        Vec3d end = new Vec3d(entity.posX + dx, entity.posY + dy, entity.posZ + dz);
        AxisAlignedBB path = entity.getEntityBoundingBox().expand(dx, dy, dz).grow(0.5);
        Entity owner = owner(entity);
        for (EntityLivingBase target : entity.world.getEntitiesWithinAABB(EntityLivingBase.class, path)) {
            if (target != owner && !target.getUniqueID().equals(stopper) && target.isEntityAlive()
                    && target.getEntityBoundingBox().grow(0.3).calculateIntercept(start, end) != null) {
                return true;
            }
        }
        return false;
    }

    private static Entity owner(Entity entity) {
        if (entity instanceof EntityArrow) {
            return ((EntityArrow) entity).shootingEntity;
        }
        if (entity instanceof EntityThrowable) {
            return ((EntityThrowable) entity).getThrower();
        }
        if (entity instanceof EntityFireball) {
            return ((EntityFireball) entity).shootingEntity;
        }
        return null;
    }
}
