// MaceTweaks - Copyright (C) 2026 SonSerpent
// SPDX-License-Identifier: GPL-3.0-only

package serpent.macetweaks;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import io.papermc.paper.event.entity.EntityAttemptSmashAttackEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class MaceTweaks extends JavaPlugin implements Listener {

    private static final int MAX_SECONDS = 1_000_000;

    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        saveData();
        getServer().getPluginManager().registerEvents(this, this);
        // Covers players already online if the plugin is enabled late.
        getServer().getOnlinePlayers().forEach(this::showCooldown);
    }

    @Override
    public void onDisable() {
        if (data != null) {
            saveData();
        }
    }

    @EventHandler
    public void onSmashAttempt(EntityAttemptSmashAttackEvent event) {
        if (event.getEntity() instanceof Player player
                && remainingMillis(player.getUniqueId()) > 0) {
            event.setResult(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCooldownSmash(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
            && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
            && holdsMace(player)
            && player.getFallDistance() >= 1.5f
            && !player.isGliding()
            && remainingMillis(player.getUniqueId()) > 0) {
            double normal = player.getAttribute(Attribute.ATTACK_DAMAGE).getValue();
            event.setDamage(Math.min(event.getDamage(), normal));
        }
    }

    // Start the cooldown
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMaceHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)
                || event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !holdsMace(player)
                || player.getFallDistance() <= 1.5f
                || player.isGliding()
                || remainingMillis(player.getUniqueId()) > 0) {
            return;
        }
        int seconds = cooldownSeconds();
        if (seconds == 0) {
            return;
        }
        getServer().getScheduler().runTask(this, () -> {
            data.set(player.getUniqueId().toString(), System.currentTimeMillis() + seconds * 1000L);
            saveData();
            showCooldown(player);
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // One tick later, so the client is ready to receive it.
        getServer().getScheduler().runTask(this, () -> showCooldown(player));
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) {
        showCooldown(event.getPlayer());
    }

    private boolean holdsMace(Player player) {
        return player.getInventory().getItemInMainHand().getType() == Material.MACE;
    }

    private int cooldownSeconds() {
        return Math.clamp(getConfig().getInt("cooldown-seconds", 30), 0, MAX_SECONDS);
    }

    private long remainingMillis(UUID uuid) {
        return Math.max(0L, data.getLong(uuid.toString()) - System.currentTimeMillis());
    }

    private void showCooldown(Player player) {
        long millis = remainingMillis(player.getUniqueId());
        if (player.isOnline() && millis > 0) {
            // Round up to whole ticks
            player.setCooldown(Material.MACE, (int) ((millis + 49) / 50));
        }
    }

    private void saveData() {
        long now = System.currentTimeMillis();
        for (String key : new ArrayList<>(data.getKeys(false))) {
            if (data.getLong(key) <= now) {
                data.set(key, null);
            }
        }
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not save data.yml", e);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage("Config reloaded. Mace cooldown: " + cooldownSeconds() + "s");
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("cooldown")) {
            int seconds;
            try {
                seconds = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                seconds = -1;
            }
            if (seconds < 0 || seconds > MAX_SECONDS) {
                sender.sendMessage("Enter a whole number of seconds from 0 to " + MAX_SECONDS + ".");
                return true;
            }
            getConfig().set("cooldown-seconds", seconds);
            saveConfig();
            sender.sendMessage("Mace cooldown set to " + seconds + "s");
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("reload", "cooldown").stream()
                    .filter(option -> option.startsWith(args[0].toLowerCase()))
                    .toList();
        }
        return List.of();
    }
}
