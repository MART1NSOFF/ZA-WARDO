package ru.theworld;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.DamageSource;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import ru.theworld.network.PacketState;

/** Серверная часть The World. */
public final class TimeStop {
    private static final int COOLDOWN_TICKS = 200;
    private static final String USES = "theworldUses";
    private static final String[][] FROZEN_RULES = {
            {"doDaylightCycle", "false"}, {"doWeatherCycle", "false"},
            {"randomTickSpeed", "0"}, {"doMobSpawning", "false"}};

    private static UUID stopper;
    private static int elapsed;
    private static int duration;
    private static long frozenTime;

    private static final Map<String, String> savedRules = new HashMap<>();
    private static final Map<UUID, Integer> readyAt = new HashMap<>();
    private static final Map<UUID, Held> held = new HashMap<>();
    private static final Map<World, List<TileEntity>> parkedTiles = new HashMap<>();
    private static final Map<EntityLivingBase, Pending> pending = new LinkedHashMap<>();
    private static final List<Pending> deliveries = new ArrayList<>();
    private static final Set<UUID> joined = new HashSet<>();

    private static final class Held {
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        boolean allowFlying;
    }

    private static final class Pending {
        EntityLivingBase victim;
        DamageSource source;
        float damage;
        int hits;
        double dirX;
        double dirZ;
    }

    private TimeStop() {
    }

    public static void setLevel(EntityPlayer player, int level) {
        data(player).setInteger(USES, level == 1 ? 0 : level == 2 ? 5 : 12);
    }

    public static int seconds(EntityPlayer player) {
        int uses = data(player).getInteger(USES);
        return uses >= 12 ? 9 : uses >= 5 ? 5 : 2;
    }

    private static NBTTagCompound data(EntityPlayer player) {
        NBTTagCompound root = player.getEntityData();
        NBTTagCompound persisted = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        root.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
        return persisted;
    }

    private static MinecraftServer server() {
        return FMLCommonHandler.instance().getMinecraftServerInstance();
    }

    public static void toggle(EntityPlayerMP player) {
        if (stopper != null) {
            if (stopper.equals(player.getUniqueID())) {
                end();
            }
            return;
        }
        if (!player.isEntityAlive() || player.isSpectator()) {
            return;
        }
        if (readyAt.containsKey(player.getUniqueID())
                && readyAt.get(player.getUniqueID()) > server().getTickCounter()) {
            player.sendStatusMessage(new TextComponentString("The World восстанавливается"), true);
            return;
        }
        stop(player);
    }

    private static void stop(EntityPlayerMP player) {
        duration = seconds(player) * 20;
        elapsed = 0;
        data(player).setInteger(USES, data(player).getInteger(USES) + 1);
        player.dismountRidingEntity();

        World overworld = server().getWorld(0);
        frozenTime = overworld.getTotalWorldTime();
        GameRules rules = overworld.getGameRules();
        savedRules.clear();
        for (String[] rule : FROZEN_RULES) {
            savedRules.put(rule[0], rules.getString(rule[0]));
            rules.setOrCreateGameRule(rule[0], rule[1]);
        }

        stopper = player.getUniqueID();
        Freeze.serverStopper = stopper;
        for (EntityPlayerMP other : server().getPlayerList().getPlayers()) {
            hold(other);
            send(other, true);
        }
        for (WorldServer world : server().worlds) {
            Freeze.apply(world);
        }
    }

    private static void end() {
        readyAt.put(stopper, server().getTickCounter() + COOLDOWN_TICKS);
        stopper = null;
        Freeze.serverStopper = null;

        GameRules rules = server().getWorld(0).getGameRules();
        for (Map.Entry<String, String> rule : savedRules.entrySet()) {
            rules.setOrCreateGameRule(rule.getKey(), rule.getValue());
        }
        savedRules.clear();

        for (WorldServer world : server().worlds) {
            for (Entity entity : world.loadedEntityList) {
                Freeze.thaw(entity);
            }
            for (Entity entity : world.weatherEffects) {
                Freeze.thaw(entity);
            }
            restoreTiles(world);
        }
        parkedTiles.clear();

        for (EntityPlayerMP player : server().getPlayerList().getPlayers()) {
            release(player);
            send(player, true);
        }
        held.clear();
        deliveries.addAll(pending.values());
        pending.clear();
    }

    private static void send(EntityPlayerMP player, boolean announce) {
        TheWorld.network.sendTo(new PacketState(stopper != null, stopper, announce, duration), player);
    }

    private static void hold(EntityPlayerMP player) {
        if (player.getUniqueID().equals(stopper) || player.isSpectator()) {
            return;
        }
        Held spot = new Held();
        spot.x = player.posX;
        spot.y = player.posY;
        spot.z = player.posZ;
        spot.yaw = player.rotationYaw;
        spot.pitch = player.rotationPitch;
        spot.allowFlying = player.capabilities.allowFlying;
        // Чтобы сервер не кикнул зависшего в прыжке игрока за "полёт".
        player.capabilities.allowFlying = true;
        held.put(player.getUniqueID(), spot);
    }

    private static void release(EntityPlayerMP player) {
        Held spot = held.remove(player.getUniqueID());
        if (spot != null) {
            player.capabilities.allowFlying = spot.allowFlying;
        }
    }

    private static void parkTiles(World world) {
        List<TileEntity> parked = parkedTiles.computeIfAbsent(world, key -> new ArrayList<>());
        parked.addAll(world.tickableTileEntities);
        world.tickableTileEntities.clear();
    }

    private static void restoreTiles(World world) {
        List<TileEntity> parked = parkedTiles.get(world);
        if (parked == null) {
            return;
        }
        Set<TileEntity> present = Collections.newSetFromMap(new IdentityHashMap<TileEntity, Boolean>());
        present.addAll(world.tickableTileEntities);
        for (TileEntity tile : parked) {
            if (!tile.isInvalid() && world.isBlockLoaded(tile.getPos())
                    && world.getTileEntity(tile.getPos()) == tile && present.add(tile)) {
                world.tickableTileEntities.add(tile);
            }
        }
    }

    @SubscribeEvent
    public static void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.world.isRemote || event.phase != TickEvent.Phase.START || stopper == null) {
            return;
        }
        if (event.world.provider.getDimension() == 0) {
            // Мировое время стоит: вода, редстоун и прочие отложенные тики не срабатывают.
            event.world.setTotalWorldTime(frozenTime - 1);
        }
        Freeze.apply(event.world);
        parkTiles(event.world);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (UUID id : joined) {
            EntityPlayerMP player = server().getPlayerList().getPlayerByUUID(id);
            if (player != null && stopper != null) {
                hold(player);
                send(player, false);
            }
        }
        joined.clear();

        if (stopper == null) {
            deliver();
            return;
        }
        EntityPlayerMP player = server().getPlayerList().getPlayerByUUID(stopper);
        if (player == null || !player.isEntityAlive() || player.isSpectator() || ++elapsed >= duration) {
            end();
            return;
        }
        for (EntityPlayerMP other : server().getPlayerList().getPlayers()) {
            Held spot = held.get(other.getUniqueID());
            if (spot != null && other.isEntityAlive() && !other.isRiding()
                    && other.getDistanceSq(spot.x, spot.y, spot.z) > 0.04) {
                other.connection.setPlayerLocation(spot.x, spot.y, spot.z, spot.yaw, spot.pitch);
            }
        }
    }

    private static void deliver() {
        for (Iterator<Pending> iterator = deliveries.iterator(); iterator.hasNext(); ) {
            Pending entry = iterator.next();
            iterator.remove();
            EntityLivingBase victim = entry.victim;
            if (!victim.isEntityAlive()) {
                continue;
            }
            victim.hurtResistantTime = 0;
            if (victim.attackEntityFrom(entry.source, entry.damage)) {
                double force = Math.min(entry.hits - 1, 8) * 0.35;
                victim.addVelocity(entry.dirX * force, force * 0.35, entry.dirZ * force);
                victim.velocityChanged = true;
            }
        }
    }

    /** Урон в остановленном времени копится и прилетает, когда время пойдёт. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        EntityLivingBase victim = event.getEntityLiving();
        if (victim.world.isRemote || stopper == null || victim.getUniqueID().equals(stopper)
                || event.getSource().canHarmInCreative()) {
            return;
        }
        Entity attacker = event.getSource().getTrueSource();
        if (attacker != null && stopper.equals(attacker.getUniqueID())) {
            Pending entry = pending.computeIfAbsent(victim, key -> new Pending());
            entry.victim = victim;
            entry.source = event.getSource();
            entry.damage += event.getAmount();
            entry.hits++;
            double x = victim.posX - attacker.posX;
            double z = victim.posZ - attacker.posZ;
            double length = Math.max(Math.sqrt(x * x + z * z), 0.01);
            entry.dirX = x / length;
            entry.dirZ = z / length;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLivingUpdate(LivingEvent.LivingUpdateEvent event) {
        if (event.getEntityLiving() instanceof EntityPlayer
                && Freeze.isHeld((EntityPlayer) event.getEntityLiving())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinWorldEvent event) {
        UUID active = Freeze.stopper(event.getWorld());
        if (active != null) {
            Freeze.update(event.getEntity(), active);
        } else if (!event.getWorld().isRemote) {
            // Сущность могла сохраниться замороженной вместе с чанком.
            Freeze.thaw(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent event) {
        if (event.isCancelable() && Freeze.isHeld(event.getEntityPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerHit(AttackEntityEvent event) {
        if (Freeze.isHeld(event.getEntityPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (Freeze.isHeld(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        joined.add(event.player.getUniqueID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.player instanceof EntityPlayerMP) {
            release((EntityPlayerMP) event.player);
            if (event.player.getUniqueID().equals(stopper)) {
                end();
            }
        }
    }

    @SubscribeEvent
    public static void onUnload(WorldEvent.Unload event) {
        parkedTiles.remove(event.getWorld());
    }

    public static void shutdown() {
        if (stopper != null) {
            end();
        }
        deliveries.clear();
    }

    public static void reset() {
        stopper = null;
        Freeze.serverStopper = null;
        readyAt.clear();
        held.clear();
        parkedTiles.clear();
        pending.clear();
        deliveries.clear();
        joined.clear();
        savedRules.clear();
    }
}
