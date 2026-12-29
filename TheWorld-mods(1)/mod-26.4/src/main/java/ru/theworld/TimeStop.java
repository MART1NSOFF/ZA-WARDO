package ru.theworld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Серверная часть: сама остановка, отложенный урон и эффекты. */
public final class TimeStop {
    private static final int COOLDOWN_TICKS = 200;

    /** Сколько раз игрок останавливал время: от этого растёт длительность. */
    private static final AttachmentType<Integer> USES = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(TheWorld.ID, "uses"),
            builder -> builder.persistent(Codec.INT).copyOnDeath());

    private static UUID stopper;
    private static int elapsed;
    private static int duration;
    private static boolean wasAlreadyFrozen;
    private static int flashTicks;

    private static final Map<UUID, Integer> readyAt = new HashMap<>();
    private static final Map<UUID, Held> held = new HashMap<>();
    private static final Map<LivingEntity, Pending> pending = new LinkedHashMap<>();
    private static final List<Pending> deliveries = new ArrayList<>();
    private static final Set<UUID> joined = new HashSet<>();

    private record Held(double x, double y, double z, boolean noGravity) {
    }

    private static final class Pending {
        LivingEntity victim;
        DamageSource source;
        float damage;
        int hits;
        double dirX;
        double dirZ;
        int tries;
    }

    private TimeStop() {
    }

    public static void setLevel(ServerPlayer player, int level) {
        player.setAttached(USES, level == 1 ? 0 : level == 2 ? 5 : 12);
    }

    public static int seconds(ServerPlayer player) {
        int uses = player.getAttachedOrElse(USES, 0);
        return uses >= 12 ? 9 : uses >= 5 ? 5 : 2;
    }

    public static void toggle(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (stopper != null) {
            if (stopper.equals(player.getUUID())) {
                resume(server);
            }
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        int wait = readyAt.getOrDefault(player.getUUID(), 0) - server.getTickCount();
        if (wait > 0) {
            run(server, "title " + name(player) + " actionbar \"The World восстанавливается: "
                    + (wait + 19) / 20 + " с\"");
            return;
        }
        stop(server, player);
    }

    private static void stop(MinecraftServer server, ServerPlayer player) {
        duration = seconds(player) * 20;
        elapsed = 0;
        flashTicks = 0;
        player.setAttached(USES, player.getAttachedOrElse(USES, 0) + 1);
        player.stopRiding();

        wasAlreadyFrozen = server.tickRateManager().isFrozen();
        if (!wasAlreadyFrozen) {
            run(server, "tick freeze");
        }
        stopper = player.getUUID();
        FreezeRules.serverStopper = stopper;

        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            hold(other);
        }
        broadcast(server);

        run(server, "posteffect remove @a minecraft:invert");
        run(server, "posteffect add @a minecraft:invert");
        run(server, "stopsound @a");
        run(server, "execute as @a at @s run playsound theworld:time_stop master @s");
        run(server, "title @a times 0 30 10");
        run(server, "title @a subtitle {\"text\":\"Время, остановись!\",\"color\":\"gray\"}");
        run(server, "title @a title {\"text\":\"ZA WARUDO!\",\"color\":\"gold\",\"bold\":true}");
    }

    private static void resume(MinecraftServer server) {
        stopper = null;
        FreezeRules.serverStopper = null;
        if (!wasAlreadyFrozen) {
            run(server, "tick unfreeze");
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            release(player);
        }
        held.clear();
        broadcast(server);

        run(server, "posteffect remove @a theworld:time_stop");
        run(server, "posteffect add @a minecraft:invert");
        flashTicks = 6;
        run(server, "execute as @a at @s run playsound theworld:time_resume master @s");
        run(server, "title @a actionbar \"Время снова пошло\"");

        deliveries.addAll(pending.values());
        pending.clear();
    }

    public static void tick(MinecraftServer server) {
        for (UUID id : joined) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                refresh(server, player);
            }
        }
        joined.clear();

        if (stopper != null) {
            tickStopped(server);
        } else if (flashTicks > 0 && --flashTicks == 0) {
            run(server, "posteffect remove @a minecraft:invert");
        }
        if (stopper == null) {
            deliver();
        }
    }

    private static void tickStopped(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayer(stopper);
        if (player == null || !player.isAlive() || player.isSpectator()) {
            end(server);
            return;
        }
        elapsed++;
        if (elapsed == 8) {
            run(server, "posteffect remove @a minecraft:invert");
            run(server, "posteffect add @a theworld:time_stop");
        }
        if (elapsed % 20 == 0 && elapsed < duration) {
            run(server, "execute as @a at @s run playsound theworld:tick master @s");
            run(server, "title @a actionbar \"Прошло секунд: " + elapsed / 20 + " из " + duration / 20 + "\"");
        }
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            Held spot = held.get(other.getUUID());
            if (spot == null) {
                hold(other);
            } else if (!other.isPassenger() && other.isAlive()
                    && other.distanceToSqr(spot.x(), spot.y(), spot.z()) > 0.04) {
                other.teleportTo(spot.x(), spot.y(), spot.z());
            }
        }
        if (elapsed >= duration) {
            end(server);
        }
    }

    private static void end(MinecraftServer server) {
        readyAt.put(stopper, server.getTickCount() + COOLDOWN_TICKS);
        resume(server);
    }

    private static void hold(ServerPlayer player) {
        if (player.getUUID().equals(stopper) || player.isSpectator()) {
            return;
        }
        held.put(player.getUUID(), new Held(player.getX(), player.getY(), player.getZ(), player.isNoGravity()));
        // Без гравитации игрок висит в прыжке, и сервер не выгоняет его за "полёт".
        player.setNoGravity(true);
        player.setDeltaMovement(0, 0, 0);
    }

    private static void release(ServerPlayer player) {
        Held spot = held.remove(player.getUUID());
        if (spot != null) {
            player.setNoGravity(spot.noGravity());
        }
    }

    /** Урон в остановленном времени копится и прилетает, когда время пойдёт. */
    public static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
        if (stopper == null || victim.getUUID().equals(stopper)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return true;
        }
        Entity attacker = source.getEntity();
        if (attacker != null && stopper.equals(attacker.getUUID())) {
            Pending entry = pending.computeIfAbsent(victim, key -> new Pending());
            entry.victim = victim;
            entry.source = source;
            entry.damage += amount;
            entry.hits++;
            double x = victim.getX() - attacker.getX();
            double z = victim.getZ() - attacker.getZ();
            double length = Math.max(Math.sqrt(x * x + z * z), 0.01);
            entry.dirX = x / length;
            entry.dirZ = z / length;
        }
        return false;
    }

    private static void deliver() {
        deliveries.removeIf(entry -> {
            LivingEntity victim = entry.victim;
            if (victim.isRemoved() || !victim.isAlive()) {
                return true;
            }
            if (victim.hurtServer((ServerLevel) victim.level(), entry.source, entry.damage)) {
                double force = Math.min(entry.hits - 1, 8) * 0.35;
                victim.push(entry.dirX * force, force * 0.35, entry.dirZ * force);
                return true;
            }
            // Жертва ещё неуязвима после прошлого удара: повторим чуть позже.
            return ++entry.tries > 20;
        });
    }

    public static void onJoin(ServerPlayer player) {
        joined.add(player.getUUID());
    }

    private static void refresh(MinecraftServer server, ServerPlayer player) {
        String name = name(player);
        run(server, "posteffect remove " + name + " minecraft:invert");
        run(server, "posteffect remove " + name + " theworld:time_stop");
        if (stopper == null) {
            player.setNoGravity(false);
        } else {
            run(server, "posteffect add " + name + " theworld:time_stop");
            hold(player);
        }
        send(player);
    }

    public static void onLeave(ServerPlayer player) {
        release(player);
        if (player.getUUID().equals(stopper)) {
            end(player.level().getServer());
        }
    }

    public static void shutdown(MinecraftServer server) {
        if (stopper != null) {
            end(server);
        }
        deliveries.clear();
    }

    public static void reset() {
        stopper = null;
        FreezeRules.serverStopper = null;
        flashTicks = 0;
        readyAt.clear();
        held.clear();
        pending.clear();
        deliveries.clear();
        joined.clear();
    }

    private static void broadcast(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            send(player);
        }
    }

    private static void send(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, Payloads.State.TYPE)) {
            UUID id = stopper != null ? stopper : new UUID(0, 0);
            ServerPlayNetworking.send(player, new Payloads.State(stopper != null, id));
        }
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().name();
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
