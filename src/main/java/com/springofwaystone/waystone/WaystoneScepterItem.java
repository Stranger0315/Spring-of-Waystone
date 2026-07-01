package com.springofwaystone.waystone;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import org.slf4j.Logger;

import java.util.List;

/**
 * The Waystone Scepter - used to connect waystones and relay nodes.
 * No durability. Shift+right-click binds a position, right-click tries to connect.
 */
public class WaystoneScepterItem extends Item {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG_BOUND_POS = "BoundPos";
    private static final String TAG_IS_WAYSTONE_SOURCE = "IsWaystoneSource";

    public WaystoneScepterItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.SUCCESS;

        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.SUCCESS;

        BlockPos clickedPos = ctx.getClickedPos();
        BlockState clickedState = level.getBlockState(clickedPos);
        ItemStack stack = ctx.getItemInHand();
        WaystoneNetwork network = WaystoneNetwork.get(level);

        LOGGER.info("[SoW] useOn: pos={}, block={}, shift={}, player={}",
                clickedPos, clickedState.getBlock().getDescriptionId(),
                player.isShiftKeyDown(), player.getName().getString());

        if (player.isShiftKeyDown()) {
            handleBind(player, stack, clickedPos, clickedState, network);
        } else {
            handleConnect(player, stack, clickedPos, clickedState, network, serverLevel);
        }
        return InteractionResult.SUCCESS;
    }

    private void handleBind(Player player, ItemStack stack, BlockPos pos,
                             BlockState state, WaystoneNetwork network) {
        boolean isWaystone = isWaystoneBlock(state) || network.isWaystone(pos);
        boolean isConnectedRelay = network.isNetworkNode(pos) && !network.isWaystone(pos);

        if (isWaystone) {
            storeBoundPos(stack, pos, true);
            sendMsg(player, Component.translatable("message.waystone.scepter.bound_waystone"));
        } else if (isConnectedRelay) {
            storeBoundPos(stack, pos, false);
            sendMsg(player, Component.translatable("message.waystone.scepter.bound_relay"));
        } else {
            sendMsg(player, Component.translatable("message.waystone.scepter.bind_failed"));
        }
    }

    private void handleConnect(Player player, ItemStack stack, BlockPos pos,
                                BlockState state, WaystoneNetwork network, ServerLevel level) {
        LOGGER.info("[SoW] handleConnect: pos={}, blockClass={}, hasBound={}",
                pos, state.getBlock().getClass().getSimpleName(), getCustomData(stack).contains(TAG_BOUND_POS));

        CompoundTag data = getCustomData(stack);
        if (!data.contains(TAG_BOUND_POS)) {
            // No bound position — preview the boundary
            if (isWaystoneBlock(state) || network.isNetworkNode(pos)) {
                BlockPos ws;
                if (network.isWaystone(pos)) {
                    ws = pos;
                } else if (isWaystoneBlock(state)) {
                    ws = pos;
                } else {
                    ws = network.findWaystoneForNode(pos);
                }
                if (ws != null) {
                    double r = network.getMonsterRadius(ws);
                    double h = network.getHealRadius(ws);
                    WaystoneAuraHandler.spawnBoundaryParticles(level, ws, r, h);
                    sendMsg(player, Component.translatable("message.waystone.scepter.preview", r, h));
                    LOGGER.info("[SoW] Preview: R={}, H={}", r, h);
                }
            } else {
                sendMsg(player, Component.translatable("message.waystone.scepter.no_bound"));
            }
            return;
        }

        LOGGER.info("[SoW] handleConnect: block is {} (RelayNodeBlock={})",
                state.getBlock().getClass().getSimpleName(),
                state.getBlock() instanceof RelayNodeBlock);

        if (!(state.getBlock() instanceof RelayNodeBlock)) {
            sendMsg(player, Component.translatable("message.waystone.scepter.not_relay"));
            return;
        }

        BlockPos boundPos = BlockPos.of(data.getLong(TAG_BOUND_POS));
        boolean sourceWasWaystone = data.getBoolean(TAG_IS_WAYSTONE_SOURCE);

        LOGGER.info("[SoW] Attempting connect: boundPos={}, isWaystoneSource={}, targetPos={}",
                boundPos, sourceWasWaystone, pos);

        String result;
        if (sourceWasWaystone) {
            result = network.addWaystoneToRelay(boundPos, pos, level);
        } else {
            result = network.addRelayToRelay(boundPos, pos, level);
        }

        LOGGER.info("[SoW] Connect result: {}", result == null ? "SUCCESS" : result);

        if (result == null) {
            sendMsg(player, Component.translatable("message.waystone.scepter.connected"));
            clearBoundPos(stack);
            BlockPos waystone = sourceWasWaystone ? boundPos : network.findWaystoneForNode(boundPos);
            if (waystone != null) {
                double r = network.getMonsterRadius(waystone);
                double h = network.getHealRadius(waystone);
                WaystoneAuraHandler.spawnBoundaryParticles(level, waystone, r, h);
            }
        } else {
            sendMsg(player, Component.translatable(getErrorKey(result)));
        }
    }

    private static void sendMsg(Player player, Component msg) {
        player.displayClientMessage(msg, false);
    }

    private static String getErrorKey(String error) {
        if (error == null) return "message.waystone.scepter.error.unknown";
        if (error.contains("16")) return "message.waystone.scepter.error.too_far_waystone";
        if (error.contains("8")) return "message.waystone.scepter.error.too_far_relay";
        if (error.contains("depth") || error.contains("beyond 3")) return "message.waystone.scepter.error.max_depth";
        if (error.contains("already")) return "message.waystone.scepter.error.already_connected";
        if (error.contains("Direction") || error.contains("same direction")) return "message.waystone.scepter.error.direction_mismatch";
        return "message.waystone.scepter.error.unknown";
    }

    private CompoundTag getCustomData(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null ? cd.copyTag() : new CompoundTag();
    }

    private void setCustomData(ItemStack stack, CompoundTag tag) {
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private void storeBoundPos(ItemStack stack, BlockPos pos, boolean isWaystone) {
        CompoundTag tag = getCustomData(stack);
        tag.putLong(TAG_BOUND_POS, pos.asLong());
        tag.putBoolean(TAG_IS_WAYSTONE_SOURCE, isWaystone);
        setCustomData(stack, tag);
        LOGGER.info("[SoW] Stored bound pos: {} (isWaystone={})", pos, isWaystone);
    }

    private void clearBoundPos(ItemStack stack) {
        CompoundTag tag = getCustomData(stack);
        tag.remove(TAG_BOUND_POS);
        tag.remove(TAG_IS_WAYSTONE_SOURCE);
        setCustomData(stack, tag);
    }

    public static boolean isWaystoneBlock(BlockState state) {
        return "waystones".equals(state.getBlockHolder().getKey().location().getNamespace());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag data = getCustomData(stack);
        if (data.contains(TAG_BOUND_POS)) {
            BlockPos pos = BlockPos.of(data.getLong(TAG_BOUND_POS));
            boolean isWS = data.getBoolean(TAG_IS_WAYSTONE_SOURCE);
            String type = isWS ? "Waystone" : "Relay";
            tooltip.add(Component.translatable("tooltip.waystone.scepter.bound", type, pos.getX(), pos.getY(), pos.getZ()));
        } else {
            tooltip.add(Component.translatable("tooltip.waystone.scepter.empty"));
        }
    }
}
