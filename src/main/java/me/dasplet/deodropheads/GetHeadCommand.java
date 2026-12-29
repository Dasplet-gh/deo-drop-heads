package me.dasplet.deodropheads;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

final class GetHeadCommand implements CommandExecutor {

    private final HeadManager heads;

    GetHeadCommand(HeadManager heads) {
        this.heads = heads;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(heads.text("message_not_player"));
        } else if (!player.isOp()) {
            player.sendMessage(heads.text("message_not_permission"));
        } else if (args.length == 0) {
            player.sendMessage(heads.text("message_gethead_usage"));
        } else if (!heads.hasHead(args[0])) {
            player.sendMessage(heads.text("message_gethead_missing_head"));
        } else {
            giveHead(player, heads.createHeadItem(args[0]));
        }
        return true;
    }

    private void giveHead(Player player, ItemStack head) {
        for (ItemStack leftover : player.getInventory().addItem(head).values()) {
            player.getWorld().dropItem(player.getLocation(), leftover);
        }
    }
}
