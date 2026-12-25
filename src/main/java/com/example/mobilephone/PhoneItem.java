package com.example.mobilephone;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/** Телефон привязан к владельцу; действует только последняя выданная копия. */
public class PhoneItem extends Item {
    public PhoneItem() {
        super(new Item.Properties().stacksTo(1).fireResistant());
    }

    public static void issue(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++)
            if (inv.getItem(i).is(MobilePhone.PHONE.get())) inv.setItem(i, ItemStack.EMPTY);
        PhoneData data = PhoneData.get(p.server);
        CompoundTag me = data.player(p.getUUID());
        int gen = me.getInt("gen") + 1;
        ItemStack stack = new ItemStack(MobilePhone.PHONE.get());
        CompoundTag tag = new CompoundTag();
        tag.putUUID("owner", p.getUUID());
        tag.putInt("gen", gen);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (inv.add(stack)) {
            me.putInt("gen", gen);
            data.setDirty();
        } else {
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                    "Освободите место в инвентаре и введите /phone"));
        }
    }

    public static boolean has(ServerPlayer p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++)
            if (inv.getItem(i).is(MobilePhone.PHONE.get())) return true;
        return false;
    }

    private static boolean valid(ItemStack stack, ServerPlayer p) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        CompoundTag tag = data.copyTag();
        return tag.hasUUID("owner") && tag.getUUID("owner").equals(p.getUUID())
                && tag.getInt("gen") == PhoneData.get(p.server).player(p.getUUID()).getInt("gen");
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        // только что выданный телефон получает актуальный gen в том же тике
        if (entity instanceof ServerPlayer p && p.tickCount % 20 == 0 && !valid(stack, p)) stack.setCount(0);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            if (valid(stack, p)) Server.sync(p, "", true);
            else stack.setCount(0);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
