package com.springofwaystone.waystone;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WaystoneMod.MODID);

    public static final DeferredItem<BlockItem> RELAY_NODE = ITEMS.register("relay_node",
            () -> new BlockItem(ModBlocks.RELAY_NODE.get(), new Item.Properties()));

    public static final DeferredItem<WaystoneScepterItem> WAYSTONE_SCEPTER = ITEMS.register("waystone_scepter",
            WaystoneScepterItem::new);
}
