package ru.theworld;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class TheWorld implements ModInitializer {
    public static final String ID = "theworld";

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Toggle.TYPE, Payloads.Toggle.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.State.TYPE, Payloads.State.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(Payloads.Toggle.TYPE,
                (payload, context) -> TimeStop.toggle(context.player()));

        ServerTickEvents.END_SERVER_TICK.register(TimeStop::tick);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> TimeStop.reset());
        ServerLifecycleEvents.SERVER_STOPPING.register(TimeStop::shutdown);
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> TimeStop.onJoin(listener.player));
        ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> TimeStop.onLeave(listener.player));
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(TimeStop::allowDamage);

        // Замороженные игроки не могут ничего делать.
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                FreezeRules.isHeld(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                FreezeRules.isHeld(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                FreezeRules.isHeld(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hit) ->
                FreezeRules.isHeld(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, level, hand) ->
                FreezeRules.isHeld(player) ? InteractionResult.FAIL : InteractionResult.PASS);
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !FreezeRules.isHeld(player));

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                Commands.literal("theworld")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 3)).executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            int level = IntegerArgumentType.getInteger(context, "level");
                            TimeStop.setLevel(player, level);
                            context.getSource().sendSuccess(() -> Component.literal(
                                    "The World: " + TimeStop.seconds(player) + " с остановки"), false);
                            return 1;
                        }))));
    }
}
