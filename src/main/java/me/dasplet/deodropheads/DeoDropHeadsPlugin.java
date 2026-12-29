package me.dasplet.deodropheads;

import java.util.Objects;

import org.bukkit.plugin.java.JavaPlugin;

public final class DeoDropHeadsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        saveDefaultConfig();

        HeadManager heads = new HeadManager(getConfig(), getLogger());
        getServer().getPluginManager().registerEvents(new HeadListener(heads), this);
        Objects.requireNonNull(getCommand("gethead")).setExecutor(new GetHeadCommand(heads));

        getLogger().info(heads.text("message_on_enable"));
    }
}
