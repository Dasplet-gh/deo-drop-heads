package me.dasplet.deodropheads;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;

final class HeadManager {

    private static final String TAG_SUFFIX_HEAD_DROP_CHANCE = "_head_drop_chance";
    private static final String TAG_SUFFIX_HEAD_NAME = "_head_name";
    private static final String TAG_SUFFIX_HEAD_TEXTURE = "_head_texture";
    private static final String HEAD_UUID_HASH_PREFIX = "drop_heads_";
    private static final String ITEM_CODE_PREFIX = "minecraft:";

    private final FileConfiguration config;
    private final Map<String, String> textureToName = new HashMap<>();

    HeadManager(FileConfiguration config, Logger logger) {
        this.config = config;
        loadHeads(logger);
        checkVariants(logger);
    }

    private void loadHeads(Logger logger) {
        Set<String> keys = new LinkedHashSet<>(config.getKeys(false));

        // Paper подставляет значения из JAR для пропущенных ключей старого конфига.
        var defaults = config.getDefaults();
        if (defaults != null) {
            for (String key : defaults.getKeys(false)) {
                if (!config.isSet(key)) {
                    logger.warning(() -> diagnostic("message_missing_key", key));
                }
                keys.add(key);
            }
        }

        for (String key : keys) {
            if (key.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE) || key.equals("looting_multiplier")) {
                Object raw = config.get(key);
                double value = raw instanceof Number number ? number.doubleValue() : Double.NaN;
                if (!Double.isFinite(value) || value < 0 || (value > 1 && key.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE))) {
                    throw new IllegalArgumentException(diagnostic("message_invalid_number", key));
                }
            } else if (key.endsWith(TAG_SUFFIX_HEAD_TEXTURE)) {
                String tag = key.substring(0, key.length() - TAG_SUFFIX_HEAD_TEXTURE.length());
                String texture = text(key);
                validateTexture(key, texture);
                textureToName.put(texture, headName(tag));
            }
        }
    }

    private void validateTexture(String key, String texture) {
        if (texture.startsWith(ITEM_CODE_PREFIX)) {
            if (vanillaMaterial(texture) == null) {
                throw new IllegalArgumentException(diagnostic("message_unknown_material", key));
            }
            return;
        }

        try {
            Base64.getDecoder().decode(texture);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(diagnostic("message_invalid_base64", key), exception);
        }
    }

    // Сверяем варианты с реестрами самого сервера, в том числе после обновления Minecraft.
    private void checkVariants(Logger logger) {
        RegistryAccess registries = RegistryAccess.registryAccess();
        checkVariants(logger, registries.getRegistry(RegistryKey.PIG_VARIANT), "pig");
        checkVariants(logger, registries.getRegistry(RegistryKey.COW_VARIANT), "cow");
        checkVariants(logger, registries.getRegistry(RegistryKey.CHICKEN_VARIANT), "chicken");
        checkVariants(logger, registries.getRegistry(RegistryKey.FROG_VARIANT), "frog");
        checkVariants(logger, registries.getRegistry(RegistryKey.CAT_VARIANT), "cat");
        checkVariants(logger, registries.getRegistry(RegistryKey.WOLF_VARIANT), "wolf");

        for (var type : registries.getRegistry(RegistryKey.VILLAGER_TYPE)) {
            for (var profession : registries.getRegistry(RegistryKey.VILLAGER_PROFESSION)) {
                String prefix = type.key().value() + "_" + profession.key().value() + "_";
                checkHead(logger, prefix + "villager");
                checkHead(logger, prefix + "zombie_villager");
            }
        }
    }

    private void checkVariants(Logger logger, Iterable<? extends Keyed> variants, String mob) {
        for (Keyed variant : variants) {
            checkHead(logger, variant.key().value() + "_" + mob);
        }
    }

    private void checkHead(Logger logger, String tag) {
        if (!hasHead(tag)) {
            logger.warning(() -> text("message_missing_variant").replace("{tag}", tag));
        }
    }

    private String diagnostic(String message, String key) {
        // Читаем напрямую, чтобы ошибка в самом сообщении не вызвала повторный вызов text().
        String template = config.getString(message);
        if (template == null || template.isBlank()) { return message + ": " + key; }
        return template.replace("{key}", key);
    }

    String text(String key) {
        String value = config.getString(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(diagnostic("message_missing_value", key));
        }
        return value;
    }

    String headName(String tag) {
        return text(tag + TAG_SUFFIX_HEAD_NAME);
    }

    boolean isCatKillMessageEnabled() {
        return config.getBoolean("cat_kill_message_enabled", true);
    }

    boolean hasHead(String tag) {
        return config.isString(tag + TAG_SUFFIX_HEAD_TEXTURE);
    }

    boolean hasDrop(String tag) {
        return hasHead(tag) && config.contains(tag + TAG_SUFFIX_HEAD_DROP_CHANCE);
    }

    double calculateDropChance(String tag, int lootLevel) {
        double chance = config.getDouble(tag + TAG_SUFFIX_HEAD_DROP_CHANCE);
        return chance + config.getDouble("looting_multiplier") * lootLevel * chance;
    }

    private Material vanillaMaterial(String texture) {
        return Material.getMaterial(texture.substring(ITEM_CODE_PREFIX.length()).toUpperCase(Locale.ROOT));
    }

    ItemStack createHeadItem(String tag) {
        String texture = text(tag + TAG_SUFFIX_HEAD_TEXTURE);
        if (texture.startsWith(ITEM_CODE_PREFIX)) {
            return new ItemStack(vanillaMaterial(texture));
        }

        // Сохраняем исходный префикс и код текстуры для совместимости со старыми головами.
        UUID uuid = UUID.nameUUIDFromBytes((HEAD_UUID_HASH_PREFIX + texture).getBytes(StandardCharsets.UTF_8));
        PlayerProfile profile = Bukkit.createProfile(uuid, null);
        profile.setProperty(new ProfileProperty("textures", texture));

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setPlayerProfile(profile);
        meta.itemName(itemName(headName(tag)));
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

    Component itemName(String name) {
        return Component.text(text("head_name_starts") + " " + name);
    }

    String nameByTexture(String texture) {
        return textureToName.get(texture);
    }
}
