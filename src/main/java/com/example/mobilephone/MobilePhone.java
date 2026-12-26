package com.example.mobilephone;

import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(MobilePhone.ID)
public class MobilePhone {
    public static final String ID = "mobilephone";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    public static final RegistryObject<Item> PHONE = ITEMS.register("phone", PhoneItem::new);

    public static final RegistryObject<Item> PRINTER = ITEMS.register("printer",
            () -> new Item(new Item.Properties().stacksTo(1)));

    public MobilePhone(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModEventBus());
        Net.register();
        MinecraftForge.EVENT_BUS.register(MobilePhone.class);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        PhoneData data = PhoneData.get(p.server);
        data.player(p.getUUID()).putString("name", p.getGameProfile().getName());
        data.setDirty();
        if (data.player(p.getUUID()).getInt("gen") == 0) PhoneItem.issue(p);
        Server.sync(p, "", false);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Server.disconnect(p);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !PhoneItem.has(p)) PhoneItem.issue(p);
    }

    @SubscribeEvent
    public static void drops(LivingDropsEvent e) {
        if (e.getEntity() instanceof ServerPlayer)
            e.getDrops().removeIf(i -> i.getItem().is(PHONE.get()));
    }

    @SubscribeEvent
    public static void toss(ItemTossEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && e.getEntity().getItem().is(PHONE.get())) {
            e.setCanceled(true);
            p.getInventory().add(e.getEntity().getItem().copy());
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent.Post e) {
        Server.tick(e.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        Server.reset();
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("phone").executes(c -> {
            PhoneItem.issue(c.getSource().getPlayerOrException());
            return 1;
        }));
    }
}
