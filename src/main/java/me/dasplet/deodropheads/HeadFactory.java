package me.dasplet.deodropheads;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemType;
import org.bukkit.inventory.meta.SkullMeta;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;

import net.kyori.adventure.text.Component;

final class HeadFactory {

    private static final String HEAD_UUID_HASH_PREFIX = "drop_heads_";

    private final ConfigManager configManager;

    HeadFactory(ConfigManager configManager) {
        this.configManager = configManager;
    }

    ItemStack createHeadItem(String tag) {
        ItemType item = configManager.itemType(tag);
        if (item != null) { return item.createItemStack(); }

        String texture = configManager.texture(tag);
        // Сохраняем исходный префикс и код текстуры для совместимости со старыми головами.
        UUID uuid = UUID.nameUUIDFromBytes((HEAD_UUID_HASH_PREFIX + texture).getBytes(StandardCharsets.UTF_8));
        PlayerProfile profile = Bukkit.createProfile(uuid, null);
        profile.setProperty(new ProfileProperty("textures", texture));

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setPlayerProfile(profile);
        meta.itemName(formatHeadName(configManager.headName(tag)));
        head.setItemMeta(meta);
        return head;
    }

    ItemStack createPlayerHead(Player player) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(player);
        head.setItemMeta(meta);
        return head;
    }

    Component formatHeadName(String name) {
        return Component.text(configManager.text("head_name_starts") + " " + name);
    }
}
