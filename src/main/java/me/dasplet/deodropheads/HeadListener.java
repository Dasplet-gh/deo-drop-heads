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

    private final HeadManager heads;

    HeadListener(HeadManager heads) {
        this.heads = heads;
    }

    // У разных вариантов моба может быть общий шанс или общая текстура.
    private record Drop(String chanceTag, String textureTag) {
        Drop(String tag) {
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
            if (ThreadLocalRandom.current().nextDouble() <= heads.calculateDropChance("player", 0)) {
                event.getDrops().add(heads.createPlayerHead(player));
                triumphOfDropHead(killer, player.getName(), false);
            }
            return;
        }

        if (entity.getType() == EntityType.WITHER_SKELETON) {
            // За выпадение черепа отвечает сама игра.
            if (event.getDrops().stream().anyMatch(item -> item.getType() == Material.WITHER_SKELETON_SKULL)) {
                triumphOfDropHead(killer, heads.headName("wither_skeleton"), false);
            }
            return;
        }

        if (entity instanceof Cat && heads.isCatKillMessageEnabled()) {
            killer.sendMessage("§5* " + killer.getName() + " §5зверски убивает кошку и понижает свою репутацию");
        }

        Drop drop = selectDrop(entity);
        if (drop == null || !heads.hasHead(drop.textureTag())) { return; }

        int lootLevel = killer.getInventory().getItemInMainHand().getEnchantmentLevel(Enchantment.LOOTING);
        String tag = rollDrop(drop, lootLevel, ThreadLocalRandom.current().nextDouble());
        if (tag == null) { return; }

        event.getDrops().add(heads.createHeadItem(tag));
        triumphOfDropHead(killer, heads.headName(tag), tag.equals(RARE_WITHER));
    }

    private String rollDrop(Drop drop, int lootLevel, double roll) {
        // Редкая голова входит в общий шанс Визера. Обе границы проверяем одним броском.
        if (drop.chanceTag().equals("wither") && roll <= heads.calculateDropChance(RARE_WITHER, lootLevel)) {
            return RARE_WITHER;
        }
        return roll <= heads.calculateDropChance(drop.chanceTag(), lootLevel) ? drop.textureTag() : null;
    }

    private Drop selectDrop(LivingEntity entity) {
        EntityType type = entity.getType();
        if (entity instanceof Ageable ageable && !ageable.isAdult()) {
            return type == EntityType.HAPPY_GHAST ? new Drop("ghastling") : null;
        }

        return switch (type) {
            case PIG -> variant("pig", ((Pig) entity).getVariant(), "temperate");
            case COW -> variant("cow", ((Cow) entity).getVariant(), "temperate");
            case CHICKEN -> variant("chicken", ((Chicken) entity).getVariant(), "temperate");
            case SHEEP -> {
                Sheep sheep = (Sheep) entity;
                if (sheep.getName().equals("jeb_")) { yield new Drop("jeb_sheep"); }
                yield sheep.getColor() == null ? null : variant("sheep", sheep.getColor());
            }
            case CREEPER -> new Drop(((Creeper) entity).isPowered() ? "powered_creeper" : "creeper");
            case SLIME, MAGMA_CUBE -> ((AbstractCubeMob) entity).getSize() == 1 ? new Drop(id(type)) : null;
            case WOLF -> {
                String tag = ((Wolf) entity).getVariant().key().value() + "_wolf";
                yield new Drop(heads.hasHead(tag) ? tag : "pale_wolf");
            }
            case MOOSHROOM -> new Drop(id(((MushroomCow) entity).getVariant()) + "_mooshroom");
            case SNOW_GOLEM -> new Drop(((Snowman) entity).isDerp() ? "snowman" : "snow_golem");
            case CAT -> variant("cat", ((Cat) entity).getCatType(), null);
            case HORSE -> {
                Horse horse = (Horse) entity;
                yield new Drop("horse", id(horse.getColor()) + "_" + id(horse.getStyle()) + "_horse");
            }
            case RABBIT -> {
                Rabbit rabbit = (Rabbit) entity;
                if (rabbit.getName().equals("Toast")) { yield new Drop("toast_rabbit"); }
                Rabbit.Type rabbitType = rabbit.getRabbitType();
                yield rabbitType == Rabbit.Type.THE_KILLER_BUNNY
                    ? new Drop("killer_bunny") : variant("rabbit", rabbitType);
            }
            case LLAMA, TRADER_LLAMA -> variant(id(type), ((Llama) entity).getColor());
            case PARROT -> variant("parrot", ((Parrot) entity).getVariant());
            case FOX -> variant("fox", ((Fox) entity).getFoxType());
            case PANDA -> {
                Panda.Gene gene = ((Panda) entity).getCombinedGene();
                yield gene == Panda.Gene.BROWN ? new Drop("brown_panda") : variant("panda", gene);
            }
            case BEE -> new Drop(((Bee) entity).hasNectar() ? "pollinated_bee" : "bee");
            case PIGLIN_BRUTE -> new Drop("piglin_brute", "piglin");
            case AXOLOTL -> {
                Axolotl.Variant color = ((Axolotl) entity).getVariant();
                yield color == Axolotl.Variant.BLUE ? new Drop("blue_axolotl") : variant("axolotl", color);
            }
            case GOAT -> new Drop(goatTag((Goat) entity));
            case FROG -> variant("frog", ((Frog) entity).getVariant(), null);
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
                String tag = id(type);
                yield heads.hasDrop(tag) ? new Drop(tag) : null;
            }
        };
    }

    private static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private Drop variant(String mob, Enum<?> variant) {
        return new Drop(mob, id(variant) + "_" + mob);
    }

    private Drop variant(String mob, Keyed variant, String fallback) {
        String tag = variant.key().value() + "_" + mob;
        if (heads.hasHead(tag)) { return new Drop(mob, tag); }
        return fallback == null ? null : new Drop(mob, fallback + "_" + mob);
    }

    private Drop villagerDrop(String mob, Villager.Type type, Villager.Profession profession) {
        if (profession == null) { return null; }
        String tag = type.key().value() + "_" + profession.key().value() + "_" + mob;
        return heads.hasHead(tag) ? new Drop(mob, tag) : null;
    }

    private String goatTag(Goat goat) {
        String tag = goat.isScreaming() ? "screaming_goat" : "goat";
        if (goat.hasLeftHorn()) { return goat.hasRightHorn() ? tag : tag + "_left"; }
        return goat.hasRightHorn() ? tag + "_right" : tag + "_none";
    }

    private void triumphOfDropHead(Player player, String headName, boolean rare) {
        Sound sound = rare ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP;
        String prefix = rare ? "message_rare_drop_head_" : "message_drop_head_";
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();

        player.playSound(player.getLocation(), sound, 0.7f, 1.0f);
        player.showTitle(Title.title(
            legacy.deserialize(heads.text(prefix + "title_header")),
            legacy.deserialize(heads.text(prefix + "text_prefix") + " " + headName),
            Title.Times.times(Ticks.duration(10), Ticks.duration(50), Ticks.duration(20))
        ));
    }

    @EventHandler
    public void onBlockDrop(BlockDropItemEvent event) {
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
            .map(heads::nameByTexture)
            .orElse(null);
        if (name == null) { return; }

        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (stack.getType() == Material.PLAYER_HEAD) {
                SkullMeta meta = (SkullMeta) stack.getItemMeta();
                meta.itemName(heads.itemName(name));
                stack.setItemMeta(meta);
            }
        }
    }
}
