package me.dasplet.deodropheads;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

final class GetHeadCommand implements CommandExecutor {

    private final HeadFactory headFactory;
    private final ConfigManager configManager;

    GetHeadCommand(HeadFactory headFactory, ConfigManager configManager) {
        this.headFactory = headFactory;
        this.configManager = configManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(configManager.text("message_not_player"));
        } else if (!player.isOp()) {
            player.sendMessage(configManager.text("message_not_permission"));
        } else if (args.length == 0) {
            player.sendMessage(configManager.text("message_gethead_missing_tag"));
        } else if (!configManager.hasHead(args[0])) {
            player.sendMessage(configManager.text("message_gethead_missing_head"));
        } else {
            giveHead(player, headFactory.createHeadItem(args[0]));
        }
        return true;
    }

    private void giveHead(Player player, ItemStack head) {
        if (!player.getInventory().addItem(head).isEmpty()) {
            player.sendMessage(configManager.text("message_gethead_inventory_full"));
        }
    }
}
