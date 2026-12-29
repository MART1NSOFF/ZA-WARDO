package ru.theworld;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Mod.EventBusSubscriber(modid = TheWorld.ID)
public final class Sounds {
    public static final SoundEvent STOP = create("time_stop");
    public static final SoundEvent RESUME = create("time_resume");
    public static final SoundEvent TICK = create("tick");

    private Sounds() {
    }

    private static SoundEvent create(String name) {
        ResourceLocation id = new ResourceLocation(TheWorld.ID, name);
        return new SoundEvent(id).setRegistryName(id);
    }

    @SubscribeEvent
    public static void register(RegistryEvent.Register<SoundEvent> event) {
        event.getRegistry().registerAll(STOP, RESUME, TICK);
    }
}
