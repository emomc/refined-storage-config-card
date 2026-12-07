package com.refinedmods.refinedstorage.item;

import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.network.node.INetworkNode;
import com.refinedmods.refinedstorage.api.network.security.Permission;
import com.refinedmods.refinedstorage.apiimpl.network.node.NetworkNode;
import com.refinedmods.refinedstorage.render.Styles;
import com.refinedmods.refinedstorage.util.LevelUtils;
import com.refinedmods.refinedstorage.util.NetworkUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

public class ConfigurationCardItem extends Item {
    private static final String NBT_NODE_ID = "NodeId";
    private static final String NBT_CONFIGURATION = "Configuration";
    private static final String NBT_OWNER = "Owner";
    private static final String NBT_VERSION = "Version";

    public ConfigurationCardItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || !player.isCrouching()) {
            return InteractionResult.PASS;
        }

        if (ctx.getLevel().isClientSide) {
            return InteractionResult.SUCCESS;
        }

        INetworkNode node = NetworkUtils.getNodeFromBlockEntity(ctx.getLevel().getBlockEntity(ctx.getClickedPos()));
        if (!(node instanceof NetworkNode networkNode)) {
            sendMessage(player, "misc.refinedstorage.configuration_card.unsupported", ChatFormatting.RED);
            return InteractionResult.SUCCESS;
        }

        INetwork network = NetworkUtils.getNetworkFromNode(node);
        if (network != null && !network.getSecurityManager().hasPermission(Permission.MODIFY, player)) {
            LevelUtils.sendNoPermissionMessage(player);
            return InteractionResult.SUCCESS;
        }

        if (hasConfiguration(stack)) {
            applyConfiguration(stack, networkNode, player, ctx.getLevel());
        } else {
            copyConfiguration(stack, networkNode, player);
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player.isCrouching() && hasConfiguration(stack)) {
            if (!level.isClientSide) {
                stack.removeTagKey(NBT_NODE_ID);
                stack.removeTagKey(NBT_CONFIGURATION);
                sendMessage(player, "misc.refinedstorage.configuration_card.cleared", ChatFormatting.GRAY);
            }
            return new InteractionResultHolder<>(InteractionResult.SUCCESS, stack);
        }

        return new InteractionResultHolder<>(InteractionResult.PASS, stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);

        if (hasConfiguration(stack)) {
            tooltip.add(Component.translatable("misc.refinedstorage.configuration_card.tooltip", getNodeId(stack)).setStyle(Styles.GRAY));
        } else {
            tooltip.add(Component.translatable("misc.refinedstorage.configuration_card.empty").setStyle(Styles.GRAY));
        }
    }

    private static void copyConfiguration(ItemStack stack, NetworkNode node, Player player) {
        CompoundTag configuration = node.write(new CompoundTag()).copy();
        configuration.remove(NBT_OWNER);
        configuration.remove(NBT_VERSION);

        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(NBT_NODE_ID, node.getId().toString());
        tag.put(NBT_CONFIGURATION, configuration);

        sendMessage(player, "misc.refinedstorage.configuration_card.copied", ChatFormatting.GREEN);
    }

    private static void applyConfiguration(ItemStack stack, NetworkNode node, Player player, Level level) {
        ResourceLocation storedNodeId = getNodeId(stack);
        if (storedNodeId == null || !storedNodeId.equals(node.getId())) {
            sendMessage(player, "misc.refinedstorage.configuration_card.wrong_device", ChatFormatting.RED);
            return;
        }

        node.read(stack.getTag().getCompound(NBT_CONFIGURATION).copy());
        node.markDirty();
        LevelUtils.updateBlock(level, node.getPos());

        INetwork network = node.getNetwork();
        if (network != null && node.shouldRebuildGraphOnChange()) {
            network.getNodeGraph().invalidate(com.refinedmods.refinedstorage.api.util.Action.PERFORM, network.getLevel(), network.getPosition());
        }

        sendMessage(player, "misc.refinedstorage.configuration_card.applied", ChatFormatting.GREEN);
    }

    public static boolean hasConfiguration(ItemStack stack) {
        return stack.hasTag()
            && stack.getTag().contains(NBT_NODE_ID)
            && stack.getTag().contains(NBT_CONFIGURATION);
    }

    @Nullable
    private static ResourceLocation getNodeId(ItemStack stack) {
        if (!stack.hasTag() || !stack.getTag().contains(NBT_NODE_ID)) {
            return null;
        }

        return ResourceLocation.tryParse(stack.getTag().getString(NBT_NODE_ID));
    }

    private static void sendMessage(Player player, String translationKey, ChatFormatting formatting) {
        player.sendSystemMessage(Component.translatable(translationKey).withStyle(formatting));
    }
}
