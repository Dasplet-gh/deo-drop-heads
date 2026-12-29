package me.dasplet.deodropheads;

import java.util.Objects;

import org.bukkit.plugin.java.JavaPlugin;

public final class DeoDropHeadsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        saveDefaultConfig();

        ConfigManager configManager = new ConfigManager(getConfig(), getLogger()::warning);
        configManager.checkDuplicateKeys(getDataFolder().toPath().resolve("config.yml"));
        HeadFactory headFactory = new HeadFactory(configManager);
        HeadListener headListener = new HeadListener(headFactory, configManager);
        GetHeadCommand getHeadCommand = new GetHeadCommand(headFactory, configManager);

        getServer().getPluginManager().registerEvents(headListener, this);
        Objects.requireNonNull(getCommand("gethead")).setExecutor(getHeadCommand);

        getLogger().info(configManager.startupMessage());
    }
}
