package com.example.mobilephone;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.UUID;

/** Всё хранится в <мир>/data/mobilephone.dat и привязано к UUID. */
public class PhoneData extends SavedData {
    private final CompoundTag players;

    CompoundTag chats = new CompoundTag();
    CompoundTag tok = new CompoundTag();

    private PhoneData(CompoundTag players) { this.players = players; }

    CompoundTag players() { return players; }

    public static PhoneData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(
                () -> new PhoneData(new CompoundTag()),
                (tag, registries) -> {
                    PhoneData data = new PhoneData(tag.getCompound("players"));
                    data.chats = tag.getCompound("chats");
                    data.tok = tag.getCompound("tok");
                    return data;
                },
                DataFixTypes.SAVED_DATA_FORCED_CHUNKS), "mobilephone");
    }

    public CompoundTag player(UUID id) {
        String key = id.toString();
        if (!players.contains(key)) {
            players.put(key, new CompoundTag());
            setDirty();
        }
        return players.getCompound(key);
    }

    /** Владелец номера или null. Номера уникальны, так как проверяются только на сервере. */
    public UUID owner(String number) {
        if (number.isEmpty()) return null;
        for (String key : players.getAllKeys())
            if (players.getCompound(key).getString("number").equals(number)) return UUID.fromString(key);
        return null;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("players", players.copy());
        tag.put("chats", chats.copy());
        tag.put("tok", tok.copy());
        return tag;
    }
}
