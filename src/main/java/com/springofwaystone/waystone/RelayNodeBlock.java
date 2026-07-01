package com.springofwaystone.waystone;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * A relay node block that extends the waystone's protective aura.
 * Has no GUI. Can be connected by the Waystone Scepter.
 */
public class RelayNodeBlock extends Block {
    public RelayNodeBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(3.0f, 6.0f)
                .requiresCorrectToolForDrops()
                .lightLevel(state -> 4));
    }
}
