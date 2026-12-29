package ru.theworld.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import ru.theworld.FreezeRules;
import ru.theworld.Payloads;
import ru.theworld.TheWorld;

public class TheWorldClient implements ClientModInitializer {
    private static KeyMapping stopKey;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(TheWorld.ID, "main"));
        stopKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.theworld.stop", InputConstants.Type.KEYBOARD, InputConstants.KEY_Z, category));

        ClientPlayNetworking.registerGlobalReceiver(Payloads.State.TYPE, (payload, context) ->
                FreezeRules.clientStopper = payload.active() ? payload.stopper() : null);
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> FreezeRules.clientStopper = null);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (isLocalPlayerFrozen()) {
                releaseControls(client.options);
                client.player.setDeltaMovement(0, 0, 0);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (stopKey.consumeClick()) {
                if (client.player != null && ClientPlayNetworking.canSend(Payloads.Toggle.TYPE)) {
                    ClientPlayNetworking.send(Payloads.Toggle.INSTANCE);
                }
            }
        });
    }

    public static boolean isLocalPlayerFrozen() {
        Minecraft client = Minecraft.getInstance();
        return client.player != null && FreezeRules.isHeld(client.player);
    }

    private static void releaseControls(Options options) {
        KeyMapping[] keys = {
                options.keyUp, options.keyDown, options.keyLeft, options.keyRight,
                options.keyJump, options.keyShift, options.keySprint,
                options.keyAttack, options.keyUse, options.keyDrop, options.keySwapOffhand
        };
        for (KeyMapping key : keys) {
            key.setDown(false);
            while (key.consumeClick()) {
                // накопившиеся нажатия выбрасываются
            }
        }
    }
}
