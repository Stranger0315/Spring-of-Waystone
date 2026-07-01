package com.springofwaystone.waystone;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import org.slf4j.Logger;

@Mod(WaystoneMod.MODID)
public class WaystoneMod {
    public static final String MODID = "waystone";

    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final net.neoforged.neoforge.registries.DeferredHolder<CreativeModeTab, CreativeModeTab> SOW_TAB =
            CREATIVE_TABS.register("sow_tab", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.waystone"))
                    .icon(() -> ModItems.WAYSTONE_SCEPTER.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.RELAY_NODE.get());
                        output.accept(ModItems.WAYSTONE_SCEPTER.get());
                    }).build());

    public WaystoneMod(IEventBus modEventBus, ModContainer modContainer) {
        // Register blocks and items
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        CREATIVE_TABS.register(modEventBus);

        // Register common setup
        modEventBus.addListener(this::commonSetup);

        // Register the Waystone Aura Handler
        NeoForge.EVENT_BUS.register(WaystoneAuraHandler.class);

        // Register ourselves for server events
        NeoForge.EVENT_BUS.register(this);

        // Register mod config
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Spring of Waystone - Waystone Aura addon loaded!");
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("Spring of Waystone - Aura effects ready on server");
    }
}
