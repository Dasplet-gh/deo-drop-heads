package me.dasplet.deodropheads;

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

    private final ConfigManager configManager;

    HeadFactory(ConfigManager configManager) {
        this.configManager = configManager;
    }

    ItemStack createHeadItem(String tag) {
        ItemType item = configManager.itemType(tag);
        if (item != null) { return item.createItemStack(); }

        PlayerProfile profile = Bukkit.createProfile(ConfigManager.headProfileId(tag), null);
        profile.setProperty(new ProfileProperty("textures", configManager.texture(tag)));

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
