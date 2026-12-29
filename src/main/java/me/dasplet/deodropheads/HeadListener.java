package me.dasplet.deodropheads;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Skull;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractCubeMob;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Frog;
import org.bukkit.entity.Goat;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Llama;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Panda;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import com.destroystokyo.paper.profile.ProfileProperty;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;

final class HeadListener implements Listener {

    private static final String RARE_WITHER = "rare_wither";

    private final HeadFactory headFactory;
    private final ConfigManager configManager;

    HeadListener(HeadFactory headFactory, ConfigManager configManager) {
        this.headFactory = headFactory;
        this.configManager = configManager;
    }

    // У разных вариантов моба может быть общий шанс или общая текстура.
    private record HeadDrop(String chanceTag, String headTag) {
        HeadDrop(String tag) {
            this(tag, tag);
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null) { return; }

        if (entity instanceof Player player) {
            // На головы игроков «Добыча» не влияет.
            if (ThreadLocalRandom.current().nextDouble() < configManager.calculateDropChance("player", 0)) {
                event.getDrops().add(headFactory.createPlayerHead(player));
                showDropNotification(killer, player.getName(), false);
            }
            return;
        }

        if (entity.getType() == EntityType.WITHER_SKELETON) {
            // За выпадение черепа отвечает сама игра.
            if (event.getDrops().stream().anyMatch(item -> item.getType() == Material.WITHER_SKELETON_SKULL)) {
                showDropNotification(killer, configManager.headName("wither_skeleton"), false);
            }
            return;
        }

        if (entity instanceof Cat && configManager.isCatKillMessageEnabled()) {
            String message = configManager.text("message_cat_kill").replace("{player}", killer.getName());
            killer.getServer().getOnlinePlayers().forEach(player -> player.sendMessage(message));
        }

        HeadDrop drop = selectDrop(entity);
        if (drop == null) { return; }

        int lootingLevel = killer.getInventory().getItemInMainHand().getEnchantmentLevel(Enchantment.LOOTING);
        String tag = rollDrop(drop, lootingLevel, ThreadLocalRandom.current().nextDouble());
        if (tag == null) { return; }

        event.getDrops().add(headFactory.createHeadItem(tag));
        showDropNotification(killer, configManager.headName(tag), tag.equals(RARE_WITHER));
    }

    private String rollDrop(HeadDrop drop, int lootingLevel, double roll) {
        boolean available = configManager.hasHeadOrWarn(drop.headTag());
        double chance = available ? configManager.calculateDropChance(drop.chanceTag(), lootingLevel) : 0;
        if (!drop.chanceTag().equals("wither")) {
            return roll < chance ? drop.headTag() : null;
        }

        // Один бросок, два отдельных диапазона. При сумме выше 100% сохраняем соотношение шансов.
        double rareChance = configManager.hasHeadOrWarn(RARE_WITHER)
            ? configManager.calculateDropChance(RARE_WITHER, lootingLevel) : 0;
        double total = chance + rareChance;
        double point = roll * Math.max(1, total);
        if (point < rareChance) { return RARE_WITHER; }
        return point < total ? drop.headTag() : null;
    }

    private HeadDrop selectDrop(LivingEntity entity) {
        EntityType type = entity.getType();
        if (entity instanceof Ageable ageable && !ageable.isAdult()) {
            return type == EntityType.HAPPY_GHAST ? new HeadDrop("ghastling") : null;
        }

        return switch (type) {
            case PIG -> variantDrop("pig", ((Pig) entity).getVariant());
            case COW -> variantDrop("cow", ((Cow) entity).getVariant());
            case CHICKEN -> variantDrop("chicken", ((Chicken) entity).getVariant());
            case SHEEP -> {
                Sheep sheep = (Sheep) entity;
                if (sheep.getName().equals("jeb_")) { yield new HeadDrop("jeb_sheep"); }
                yield sheep.getColor() == null ? null : variantDrop("sheep", sheep.getColor());
            }
            case CREEPER -> new HeadDrop(((Creeper) entity).isPowered() ? "powered_creeper" : "creeper");
            case SLIME, MAGMA_CUBE -> ((AbstractCubeMob) entity).getSize() == 1 ? new HeadDrop(enumId(type)) : null;
            case WOLF -> new HeadDrop(ConfigManager.variantId(((Wolf) entity).getVariant()) + "_wolf");
            case MOOSHROOM -> new HeadDrop(enumId(((MushroomCow) entity).getVariant()) + "_mooshroom");
            case SNOW_GOLEM -> new HeadDrop(((Snowman) entity).isDerp() ? "snowman" : "snow_golem");
            case CAT -> variantDrop("cat", ((Cat) entity).getCatType());
            case HORSE -> {
                Horse horse = (Horse) entity;
                yield new HeadDrop("horse", enumId(horse.getColor()) + "_" + enumId(horse.getStyle()) + "_horse");
            }
            case RABBIT -> {
                Rabbit rabbit = (Rabbit) entity;
                if (rabbit.getName().equals("Toast")) { yield new HeadDrop("toast_rabbit"); }
                Rabbit.Type rabbitType = rabbit.getRabbitType();
                yield rabbitType == Rabbit.Type.THE_KILLER_BUNNY
                    ? new HeadDrop("killer_bunny") : variantDrop("rabbit", rabbitType);
            }
            case LLAMA, TRADER_LLAMA -> variantDrop(enumId(type), ((Llama) entity).getColor());
            case PARROT -> variantDrop("parrot", ((Parrot) entity).getVariant());
            case FOX -> variantDrop("fox", ((Fox) entity).getFoxType());
            case PANDA -> {
                Panda.Gene gene = ((Panda) entity).getCombinedGene();
                yield gene == Panda.Gene.BROWN ? new HeadDrop("brown_panda") : variantDrop("panda", gene);
            }
            case BEE -> new HeadDrop(((Bee) entity).hasNectar() ? "pollinated_bee" : "bee");
            case PIGLIN_BRUTE -> new HeadDrop("piglin_brute", "piglin");
            case AXOLOTL -> {
                Axolotl.Variant color = ((Axolotl) entity).getVariant();
                yield color == Axolotl.Variant.BLUE ? new HeadDrop("blue_axolotl") : variantDrop("axolotl", color);
            }
            case GOAT -> new HeadDrop(goatTag((Goat) entity));
            case FROG -> variantDrop("frog", ((Frog) entity).getVariant());
            case VILLAGER -> {
                Villager villager = (Villager) entity;
                yield villagerDrop("villager", villager.getVillagerType(), villager.getProfession());
            }
            case ZOMBIE_VILLAGER -> {
                ZombieVillager zombie = (ZombieVillager) entity;
                yield villagerDrop("zombie_villager", zombie.getVillagerType(), zombie.getVillagerProfession());
            }
            // У обычных мобов тип сущности совпадает с тегами шанса и текстуры.
            default -> {
                String tag = enumId(type);
                yield configManager.hasDrop(tag) ? new HeadDrop(tag) : null;
            }
        };
    }

    // Если Minecraft или Paper переименует тип или значение enum, сохраните прежний тег головы.
    // Добавьте явное соответствие с комментарием о версии. Для ключей реестров см. ConfigManager.variantId.
    private static String enumId(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private HeadDrop variantDrop(String mob, Enum<?> variant) {
        return new HeadDrop(mob, enumId(variant) + "_" + mob);
    }

    private HeadDrop variantDrop(String mob, Keyed variant) {
        return new HeadDrop(mob, ConfigManager.variantId(variant) + "_" + mob);
    }

    private HeadDrop villagerDrop(String mob, Villager.Type type, Villager.Profession profession) {
        if (profession == null) { return null; }
        String tag = ConfigManager.variantId(type) + "_" + ConfigManager.variantId(profession) + "_" + mob;
        return new HeadDrop(mob, tag);
    }

    private String goatTag(Goat goat) {
        String tag = goat.isScreaming() ? "screaming_goat" : "goat";
        if (goat.hasLeftHorn()) { return goat.hasRightHorn() ? tag : tag + "_left"; }
        return goat.hasRightHorn() ? tag + "_right" : tag + "_none";
    }

    private void showDropNotification(Player player, String headName, boolean isRare) {
        Sound sound = isRare ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP;
        String prefix = isRare ? "message_rare_drop_head_" : "message_drop_head_";
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

        player.playSound(player.getLocation(), sound, 0.7f, 1.0f);
        player.showTitle(Title.title(
            legacy.deserialize(configManager.text(prefix + "title_header")),
            legacy.deserialize(configManager.text(prefix + "text_prefix") + " " + headName),
            Title.Times.times(Ticks.duration(10), Ticks.duration(50), Ticks.duration(20))
        ));
    }

    @EventHandler
    public void onBlockDropItem(BlockDropItemEvent event) {
        Material type = event.getBlockState().getType();
        if (type != Material.PLAYER_HEAD && type != Material.PLAYER_WALL_HEAD) { return; }

        Skull skull = (Skull) event.getBlockState();
        ResolvableProfile profile = skull.getProfile();
        if (profile == null) { return; }

        // Старые головы распознаём по исходной строке текстуры, без запроса скина по сети.
        String name = profile.properties().stream()
            .filter(property -> property.getName().equals("textures"))
            .map(ProfileProperty::getValue)
            .findFirst()
            .map(configManager::findNameByTexture)
            .orElse(null);
        if (name == null) { return; }

        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (stack.getType() == Material.PLAYER_HEAD) {
                SkullMeta meta = (SkullMeta) stack.getItemMeta();
                meta.itemName(headFactory.formatHeadName(name));
                stack.setItemMeta(meta);
            }
        }
    }
}
