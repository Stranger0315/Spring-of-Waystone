package com.springofwaystone.waystone;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = WaystoneMod.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = WaystoneMod.MODID, value = Dist.CLIENT)
public class WaystoneModClient {
    public WaystoneModClient(ModContainer container) {
        // Register config screen for this mod
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        WaystoneMod.LOGGER.info("Spring of Waystone - Client setup complete");
    }
}
