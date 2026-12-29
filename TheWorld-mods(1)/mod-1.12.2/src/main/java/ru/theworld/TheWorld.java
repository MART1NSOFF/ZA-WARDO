package ru.theworld;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import ru.theworld.network.PacketState;
import ru.theworld.network.PacketToggle;

@Mod(modid = TheWorld.ID, name = "The World: Time Stop", version = "1.0.0", acceptedMinecraftVersions = "[1.12.2]")
public class TheWorld {
    public static final String ID = "theworld";

    @SidedProxy(clientSide = "ru.theworld.client.ClientProxy", serverSide = "ru.theworld.CommonProxy")
    public static CommonProxy proxy;

    public static SimpleNetworkWrapper network;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        network = NetworkRegistry.INSTANCE.newSimpleChannel(ID);
        network.registerMessage(PacketToggle.Handler.class, PacketToggle.class, 0, Side.SERVER);
        network.registerMessage(PacketState.Handler.class, PacketState.class, 1, Side.CLIENT);
        MinecraftForge.EVENT_BUS.register(TimeStop.class);
        proxy.preInit();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        TimeStop.reset();
        event.registerServerCommand(new CommandTheWorld());
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        TimeStop.shutdown();
    }
}
