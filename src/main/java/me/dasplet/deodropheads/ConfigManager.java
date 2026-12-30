package me.dasplet.deodropheads;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.bukkit.Keyed;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemType;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;

final class ConfigManager {

    private static final String HEAD_UUID_HASH_PREFIX = "drop_heads_";
    private static final String TAG_SUFFIX_HEAD_DROP_CHANCE = "_head_drop_chance";
    private static final String TAG_SUFFIX_HEAD_NAME = "_head_name";
    private static final String TAG_SUFFIX_HEAD_TEXTURE = "_head_texture";
    // В стандартном конфиге этим мобам заданы только индивидуальные шансы.
    private static final Set<String> OPTIONAL_GROUPS = Set.of("wolf", "mooshroom");
    private static final Gson GSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Pattern SKIN_URL =
        Pattern.compile("https?://textures\\.minecraft\\.net/texture/[a-fA-F0-9]{1,64}");

    // Технические сообщения не зависят от корректности config.yml.
    private static final String ON_ENABLE = "Плагин успешно загрузил все данные!";
    private static final String ON_ENABLE_WARNINGS = "Плагин загружен. Предупреждений: %d.";
    private static final String EMPTY_CONFIG =
        "В config.yml не удалось прочитать ни одного параметра. Используются настройки из JAR.";
    private static final String DUPLICATE_KEY =
        "Повтор %s в config.yml на строке %d. Paper учитывает последнее значение.";
    private static final String EMPTY_CHANCE =
        "У %s на строке %d нет значения. Paper считает параметр отсутствующим. Для отключения выпадения укажите 0.";
    private static final String KEY_CHECK_FAILED = "Не удалось проверить ключи в config.yml.";
    private static final String MISSING_KEY = "В config.yml отсутствует параметр %s.";
    private static final String UNKNOWN_KEY = "Неизвестный параметр %s в config.yml.";
    private static final String INVALID_TAG = "Недопустимый тег в %s. Используйте строчные латинские буквы, цифры и _.";
    private static final String ORPHAN_CHANCE = "Для %s нет соответствующей текстуры.";
    private static final String UNUSED_CHANCE = "Для %s нет соответствующего моба или разновидности.";
    private static final String NO_CHANCE = "Нет шанса для %s и общего шанса для %s. Выпадение пропущено.";
    private static final String DISABLED_DROP = "Выпадение отключено.";
    private static final String INVALID_NUMBER =
        "Недопустимое значение %s. Шанс — число от 0 до 1, множитель — число от 0 и выше.";
    private static final String INVALID_BOOLEAN = "В %s ожидается true или false.";
    private static final String MISSING_VALUE = "В %s ожидается непустая строка.";
    private static final String INVALID_PLACEHOLDER = "В %s пропущена обязательная подстановка.";
    private static final String INVALID_ITEM_ID = "Неверный формат идентификатора в %s. Ожидается namespace:item.";
    private static final String UNKNOWN_MATERIAL = "В %s указан воздух или предмет, которого нет в реестре сервера.";
    private static final String INVALID_BASE64 = "Ошибка Base64 в %s.";
    private static final String INVALID_TEXTURE =
        "В %s ожидается JSON с адресом скина textures.SKIN.url на textures.minecraft.net.";
    private static final String USING_DEFAULT = "Используется значение из JAR.";
    private static final String IGNORED = "Параметр пропущен.";
    private static final String DISABLED_HEAD = "Голова отключена.";
    private static final String MISSING_VARIANT = "Не найдена голова для варианта %s. Выпадение пропущено.";

    private final MemoryConfiguration config = new MemoryConfiguration();
    private final Map<String, ItemType> itemTypes = new HashMap<>();
    private final Map<UUID, String> headNamesByProfileId = new HashMap<>();
    private final Consumer<String> logWarning;
    private final Set<String> disabledTags = new LinkedHashSet<>();
    private final Set<String> missingChances = new LinkedHashSet<>();
    private int warningCount;

    ConfigManager(FileConfiguration source, Consumer<String> logWarning) {
        this.logWarning = logWarning;
        loadSettings(source);
        checkVariants();
    }

    private void loadSettings(FileConfiguration source) {
        // Проверенные значения храним отдельно. Не исправляем файл администратора при запуске.
        var defaults = source.getDefaults();
        Set<String> keys = new LinkedHashSet<>(source.getKeys(false));
        boolean isEmpty = keys.isEmpty() && defaults != null;
        if (isEmpty) {
            warningCount++;
            logWarning.accept(EMPTY_CONFIG);
        }
        if (defaults != null) { keys.addAll(defaults.getKeys(false)); }

        for (String key : keys) {
            Object fallback = defaults == null ? null : defaults.get(key);
            loadSetting(key, isEmpty ? fallback : source.get(key, null), fallback, keys);
        }

        for (String key : keys) {
            if (!key.endsWith(TAG_SUFFIX_HEAD_TEXTURE)) { continue; }
            String tag = key.substring(0, key.length() - TAG_SUFFIX_HEAD_TEXTURE.length());
            if (!hasHead(tag)) { continue; }
            if (!itemTypes.containsKey(tag)) { headNamesByProfileId.put(headProfileId(tag), headName(tag)); }
            for (String mob : OPTIONAL_GROUPS) {
                if (tag.endsWith("_" + mob)) { chanceTag(mob, tag); }
            }
        }
    }

    private void loadSetting(String key, Object value, Object fallback, Set<String> keys) {
        String suffix = findHeadSuffix(key);
        String tag = suffix == null ? null : key.substring(0, key.length() - suffix.length());
        boolean isChance = TAG_SUFFIX_HEAD_DROP_CHANCE.equals(suffix);
        boolean isHeadSetting = tag != null && !isChance;
        // Удалённый шанс разновидности наследует общий. У редкой головы визера свой обязательный шанс.
        if (isChance && value == null && !tag.equals("rare_wither") && !isEntityTag(tag)) { return; }
        if (fallback == null) {
            if (tag == null) {
                warn(UNKNOWN_KEY, key, IGNORED);
                return;
            }
            if (!tag.matches("[a-z0-9_]+")) {
                warn(INVALID_TAG, key, IGNORED);
                return;
            }
            if (isHeadSetting) {
                String pairedSuffix = TAG_SUFFIX_HEAD_NAME.equals(suffix)
                    ? TAG_SUFFIX_HEAD_TEXTURE : TAG_SUFFIX_HEAD_NAME;
                String pairedKey = tag + pairedSuffix;
                if (!keys.contains(pairedKey)) {
                    disabledTags.add(tag);
                    warn(MISSING_KEY, pairedKey, DISABLED_HEAD);
                    return;
                }
            } else if (!OPTIONAL_GROUPS.contains(tag) && !keys.contains(tag + TAG_SUFFIX_HEAD_TEXTURE)) {
                warn(ORPHAN_CHANCE, key, IGNORED);
                return;
            } else if (!isEntityTag(tag) && !isVariantTag(tag, keys)) {
                warn(UNUSED_CHANCE, key, IGNORED);
                return;
            }
        }

        String error = validateSetting(key, value);
        if (error == null) {
            config.set(key, value);
        } else if (fallback != null && validateSetting(key, fallback) == null) {
            warn(error, key, USING_DEFAULT);
            config.set(key, fallback);
        } else if (isChance) {
            // Ошибка в явно заданном шансе не должна незаметно включить общий.
            warn(error, key, DISABLED_DROP);
            config.set(key, 0);
        } else {
            if (isHeadSetting) { disabledTags.add(tag); }
            warn(error, key, isHeadSetting ? DISABLED_HEAD : IGNORED);
        }
    }

    // Теги голов постоянны. Если Paper переименует вариант, сопоставьте новый ключ со старым
    // тегом здесь. Укажите версию и причину исключения. Проверка и выпадение используют один метод.
    // Не принимаем сторонний вариант с тем же путём за ванильный.
    static String variantId(Keyed variant) {
        Key key = variant.key();
        return key.namespace().equals(Key.MINECRAFT_NAMESPACE) ? key.value() : key.asString();
    }

    private boolean isVariantTag(String tag, Set<String> keys) {
        // Проверяем новые параметры, в том числе составные теги вроде farmer_plains_zombie_villager.
        for (int i = tag.indexOf('_'); i >= 0; i = tag.indexOf('_', i + 1)) {
            String mob = tag.substring(i + 1);
            if (OPTIONAL_GROUPS.contains(mob) || keys.contains(mob + TAG_SUFFIX_HEAD_DROP_CHANCE)) { return true; }
        }
        return false;
    }

    private boolean isEntityTag(String tag) {
        try {
            EntityType.valueOf(tag.toUpperCase(Locale.ROOT));
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private String findHeadSuffix(String key) {
        if (key.endsWith(TAG_SUFFIX_HEAD_NAME)) { return TAG_SUFFIX_HEAD_NAME; }
        if (key.endsWith(TAG_SUFFIX_HEAD_TEXTURE)) { return TAG_SUFFIX_HEAD_TEXTURE; }
        if (key.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE)) { return TAG_SUFFIX_HEAD_DROP_CHANCE; }
        return null;
    }

    private String validateSetting(String key, Object value) {
        if (value == null) { return MISSING_KEY; }
        if (key.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE) || key.equals("looting_multiplier")) {
            double number = value instanceof Number n ? n.doubleValue() : Double.NaN;
            if (!Double.isFinite(number) || number < 0) { return INVALID_NUMBER; }
            return number > 1 && key.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE) ? INVALID_NUMBER : null;
        }
        if (key.equals("cat_kill_message_enabled")) {
            return value instanceof Boolean ? null : INVALID_BOOLEAN;
        }
        if (!(value instanceof String string) || string.isBlank()) { return MISSING_VALUE; }
        if (key.endsWith(TAG_SUFFIX_HEAD_TEXTURE)) { return validateTexture(key, string); }
        if (key.equals("message_cat_kill") && !string.contains("{player}")) { return INVALID_PLACEHOLDER; }
        return null;
    }

    private String validateTexture(String key, String texture) {
        // Двоеточие разделяет namespace и путь предмета. В алфавите Base64 его нет.
        if (texture.contains(":")) {
            if (texture.startsWith(":") || texture.endsWith(":") || !Key.parseable(texture)) {
                return INVALID_ITEM_ID;
            }
            ItemType item = RegistryAccess.registryAccess().getRegistry(RegistryKey.ITEM).get(Key.key(texture));
            if (item == null || texture.equals("minecraft:air")) { return UNKNOWN_MATERIAL; }
            itemTypes.put(key.substring(0, key.length() - TAG_SUFFIX_HEAD_TEXTURE.length()), item);
            return null;
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(texture);
        } catch (IllegalArgumentException exception) {
            return INVALID_BASE64;
        }

        try {
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(decoded)).toString();
            JsonElement part = GSON.fromJson(json, JsonElement.class);
            for (String field : new String[] { "textures", "SKIN", "url" }) {
                if (part == null || !part.isJsonObject()) { return INVALID_TEXTURE; }
                part = part.getAsJsonObject().get(field);
            }
            if (part != null && part.isJsonPrimitive() && part.getAsJsonPrimitive().isString()
                    && SKIN_URL.matcher(part.getAsString()).matches()) { return null; }
        } catch (CharacterCodingException | JsonParseException exception) {
            return INVALID_TEXTURE;
        }
        return INVALID_TEXTURE;
    }

    private void warn(String reason, String key, String action) {
        warningCount++;
        logWarning.accept(reason.formatted(key) + " " + action);
    }

    // В исходном YAML видны повторы и пустые шансы, которые Paper не отличает от удалённых.
    void checkYamlKeys(Path file) {
        try (var reader = Files.newBufferedReader(file)) {
            if (!(new Yaml().compose(reader) instanceof MappingNode root)) { return; }
            Set<String> seen = new LinkedHashSet<>();
            for (var entry : root.getValue()) {
                if (!(entry.getKeyNode() instanceof ScalarNode key)) { continue; }
                String name = key.getValue();
                int line = key.getStartMark().getLine() + 1;
                if (!seen.add(name)) {
                    warningCount++;
                    logWarning.accept(DUPLICATE_KEY.formatted(name, line));
                }
                if (name.endsWith(TAG_SUFFIX_HEAD_DROP_CHANCE) && Tag.NULL.equals(entry.getValueNode().getTag())) {
                    warningCount++;
                    logWarning.accept(EMPTY_CHANCE.formatted(name, line));
                }
            }
        } catch (IOException | YAMLException exception) {
            warningCount++;
            logWarning.accept(KEY_CHECK_FAILED + " " + exception.getMessage());
        }
    }

    String startupMessage() {
        return warningCount == 0 ? ON_ENABLE : ON_ENABLE_WARNINGS.formatted(warningCount);
    }

    // Сверяем варианты с реестрами самого сервера, в том числе после обновления Minecraft.
    private void checkVariants() {
        RegistryAccess registries = RegistryAccess.registryAccess();
        checkVariants(registries.getRegistry(RegistryKey.PIG_VARIANT), "pig");
        checkVariants(registries.getRegistry(RegistryKey.COW_VARIANT), "cow");
        checkVariants(registries.getRegistry(RegistryKey.CHICKEN_VARIANT), "chicken");
        checkVariants(registries.getRegistry(RegistryKey.FROG_VARIANT), "frog");
        checkVariants(registries.getRegistry(RegistryKey.CAT_VARIANT), "cat");
        checkVariants(registries.getRegistry(RegistryKey.WOLF_VARIANT), "wolf");

        for (var type : registries.getRegistry(RegistryKey.VILLAGER_TYPE)) {
            for (var profession : registries.getRegistry(RegistryKey.VILLAGER_PROFESSION)) {
                String prefix = variantId(profession) + "_" + variantId(type) + "_";
                hasHeadOrWarn(prefix + "villager");
                hasHeadOrWarn(prefix + "zombie_villager");
            }
        }
    }

    private void checkVariants(Iterable<? extends Keyed> variants, String mob) {
        for (Keyed variant : variants) {
            hasHeadOrWarn(variantId(variant) + "_" + mob);
        }
    }

    boolean hasHeadOrWarn(String tag) {
        if (hasHead(tag)) { return true; }
        if (disabledTags.add(tag)) {
            warningCount++;
            logWarning.accept(MISSING_VARIANT.formatted(tag));
        }
        return false;
    }

    String text(String key) {
        return config.getString(key);
    }

    String headName(String tag) {
        return text(tag + TAG_SUFFIX_HEAD_NAME);
    }

    boolean isCatKillMessageEnabled() {
        return config.getBoolean("cat_kill_message_enabled", true);
    }

    boolean hasHead(String tag) {
        return config.isString(tag + TAG_SUFFIX_HEAD_NAME) && config.isString(tag + TAG_SUFFIX_HEAD_TEXTURE);
    }

    boolean hasDrop(String tag) {
        return hasHead(tag) && config.contains(tag + TAG_SUFFIX_HEAD_DROP_CHANCE);
    }

    String chanceTag(String mob, String variant) {
        if (config.contains(variant + TAG_SUFFIX_HEAD_DROP_CHANCE)) { return variant; }
        if (!config.contains(mob + TAG_SUFFIX_HEAD_DROP_CHANCE) && missingChances.add(variant)) {
            warningCount++;
            logWarning.accept(NO_CHANCE.formatted(variant, mob));
        }
        return mob;
    }

    double calculateDropChance(String tag, int lootingLevel) {
        double chance = config.getDouble(tag + TAG_SUFFIX_HEAD_DROP_CHANCE);
        return chance + config.getDouble("looting_multiplier") * lootingLevel * chance;
    }

    ItemType itemType(String tag) {
        return itemTypes.get(tag);
    }

    String texture(String tag) {
        return text(tag + TAG_SUFFIX_HEAD_TEXTURE);
    }

    // Префикс и тег определяют UUID уже выданных голов. Имя и текстура могут меняться.
    static UUID headProfileId(String tag) {
        return UUID.nameUUIDFromBytes((HEAD_UUID_HASH_PREFIX + tag).getBytes(StandardCharsets.UTF_8));
    }

    String findNameByProfileId(UUID profileId) {
        return headNamesByProfileId.get(profileId);
    }
}
