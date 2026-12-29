package ru.theworld.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Keyboard;
import ru.theworld.CommonProxy;
import ru.theworld.Freeze;
import ru.theworld.Sounds;
import ru.theworld.TheWorld;
import ru.theworld.network.PacketState;
import ru.theworld.network.PacketToggle;

/** Клавиша, эффекты и заморозка на стороне клиента. */
public class ClientProxy extends CommonProxy {
    private static final ResourceLocation GRAY = new ResourceLocation("shaders/post/desaturate.json");
    private static final ResourceLocation INVERT = new ResourceLocation("shaders/post/invert.json");

    private final KeyBinding key = new KeyBinding("key.theworld.stop", Keyboard.KEY_Z, "key.categories.theworld");

    private ResourceLocation shader;
    private int flash;
    private int title;
    private int resumed;
    private int elapsed;
    private int duration;
    private boolean locked;
    private float lockYaw;
    private float lockPitch;

    @Override
    public void preInit() {
        ClientRegistry.registerKeyBinding(key);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @Override
    public void handleState(PacketState message) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            boolean wasActive = Freeze.clientStopper != null;
            Freeze.clientStopper = message.active ? message.stopper : null;
            if (message.active) {
                duration = message.duration;
                elapsed = 0;
                resumed = 0;
                if (message.announce) {
                    mc.getSoundHandler().stopSounds();
                    play(Sounds.STOP);
                    flash = 8;
                    title = 40;
                }
            } else if (wasActive) {
                play(Sounds.RESUME);
                flash = 6;
                resumed = 30;
                title = 0;
                if (mc.world != null) {
                    for (Entity entity : mc.world.loadedEntityList) {
                        Freeze.thaw(entity);
                    }
                    for (Entity entity : mc.world.weatherEffects) {
                        Freeze.thaw(entity);
                    }
                }
            }
        });
    }

    private static void play(SoundEvent sound) {
        Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(sound, 1.0F));
    }

    private static boolean held() {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        return player != null && Freeze.isHeld(player);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.phase == TickEvent.Phase.START) {
            if (mc.world != null && !mc.isGamePaused()) {
                Freeze.apply(mc.world);
                if (held()) {
                    KeyBinding.unPressAllKeys();
                }
            }
            return;
        }
        while (key.isPressed()) {
            if (mc.player != null) {
                TheWorld.network.sendToServer(new PacketToggle());
            }
        }
        if (mc.isGamePaused()) {
            return;
        }
        if (Freeze.clientStopper != null && ++elapsed % 20 == 0 && elapsed < duration) {
            play(Sounds.TICK);
        }
        if (title > 0) {
            title--;
        }
        if (resumed > 0) {
            resumed--;
        }
        updateShader(mc);
        if (flash > 0) {
            flash--;
        }
    }

    private void updateShader(Minecraft mc) {
        ResourceLocation wanted = flash > 0 ? INVERT : Freeze.clientStopper != null ? GRAY : null;
        if (wanted == null || mc.world == null) {
            if (shader != null) {
                mc.entityRenderer.stopUseShader();
                shader = null;
            }
        } else if (OpenGlHelper.shadersSupported
                && (!wanted.equals(shader) || !mc.entityRenderer.isShaderActive())) {
            mc.entityRenderer.loadShader(wanted);
            shader = wanted;
        }
    }

    @SubscribeEvent
    public void onCamera(EntityViewRenderEvent.CameraSetup event) {
        EntityPlayerSP player = Minecraft.getMinecraft().player;
        if (!held()) {
            locked = false;
            return;
        }
        if (!locked) {
            locked = true;
            lockYaw = player.rotationYaw;
            lockPitch = player.rotationPitch;
        }
        player.rotationYaw = player.prevRotationYaw = player.rotationYawHead = lockYaw;
        player.rotationPitch = player.prevRotationPitch = lockPitch;
        event.setYaw(lockYaw + 180.0F);
        event.setPitch(lockPitch);
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        ScaledResolution screen = event.getResolution();
        int x = screen.getScaledWidth() / 2;
        int y = screen.getScaledHeight() / 2;
        if (title > 0) {
            draw("ZA WARUDO!", x, y - 50, 3.0F, 0xFFAA00);
            draw("Время, остановись!", x, y - 20, 1.5F, 0xAAAAAA);
        }
        if (Freeze.clientStopper != null && elapsed >= 20) {
            draw("Прошло секунд: " + elapsed / 20 + " из " + duration / 20,
                    x, screen.getScaledHeight() - 70, 1.0F, 0xFFFFFF);
        } else if (resumed > 0) {
            draw("Время снова пошло", x, screen.getScaledHeight() - 70, 1.0F, 0xFFFFFF);
        }
    }

    private static void draw(String text, int centerX, int y, float scale, int color) {
        Minecraft mc = Minecraft.getMinecraft();
        GlStateManager.pushMatrix();
        GlStateManager.translate(centerX, y, 0);
        GlStateManager.scale(scale, scale, 1.0F);
        mc.fontRenderer.drawStringWithShadow(text, -mc.fontRenderer.getStringWidth(text) / 2.0F, 0, color);
        GlStateManager.popMatrix();
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Freeze.clientStopper = null;
        flash = 0;
        title = 0;
        resumed = 0;
    }
}
