package com.enchantcraft.managers;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ForbiddenManager {

    public static final Set<String> FORBIDDEN_IDS = Set.of(
            "vu_dieu_nguyen_tu",
            "van_kiem_trieu_lai",
            "thich_nghi",
            "mat_kiem_soat",
            "sat_thu",
            "hien_te",
            "kiem_chi_cuc_tieu_thien"
    );

    private final JavaPlugin plugin;
    private final File dataFile;
    private final Map<String, UUID> ownerMap = new ConcurrentHashMap<>();
    private final Map<String, String> ownerNameMap = new ConcurrentHashMap<>();

    public ForbiddenManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "forbidden_data.yml");
        reload();
    }

    public void reload() {
        ownerMap.clear();
        ownerNameMap.clear();
        if (!dataFile.exists()) {
            return;
        }
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection sec = cfg.getConfigurationSection("owners");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            String id = key.toLowerCase(Locale.ROOT);
            String uuidStr = sec.getString(key + ".uuid");
            String name = sec.getString(key + ".name", "Unknown");
            if (uuidStr != null && !uuidStr.isEmpty()) {
                try {
                    ownerMap.put(id, UUID.fromString(uuidStr));
                    ownerNameMap.put(id, name);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    public void save() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        FileConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<String, UUID> entry : ownerMap.entrySet()) {
            String id = entry.getKey();
            cfg.set("owners." + id + ".uuid", entry.getValue().toString());
            cfg.set("owners." + id + ".name", ownerNameMap.getOrDefault(id, "Unknown"));
        }
        try {
            cfg.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Không thể lưu forbidden_data.yml: " + e.getMessage());
        }
    }

    public boolean isForbidden(String enchantId) {
        if (enchantId == null) return false;
        return FORBIDDEN_IDS.contains(enchantId.toLowerCase(Locale.ROOT).trim());
    }

    public Set<String> getForbiddenIds() {
        return FORBIDDEN_IDS;
    }

    public UUID getOwner(String enchantId) {
        if (enchantId == null) return null;
        return ownerMap.get(enchantId.toLowerCase(Locale.ROOT).trim());
    }

    public String getOwnerName(String enchantId) {
        if (enchantId == null) return null;
        String id = enchantId.toLowerCase(Locale.ROOT).trim();
        if (ownerNameMap.containsKey(id)) {
            return ownerNameMap.get(id);
        }
        UUID uuid = ownerMap.get(id);
        if (uuid != null) {
            OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
            if (off.getName() != null) {
                return off.getName();
            }
        }
        return null;
    }

    public boolean hasOwner(String enchantId) {
        return getOwner(enchantId) != null;
    }

    public boolean isOwner(Player player, String enchantId) {
        if (player == null || enchantId == null) return false;
        UUID owner = getOwner(enchantId);
        return owner != null && owner.equals(player.getUniqueId());
    }

    public boolean canHoldForbidden(Player player, String enchantId) {
        if (player == null || enchantId == null) return false;
        String id = enchantId.toLowerCase(Locale.ROOT).trim();
        if (!isForbidden(id)) return true;
        if (player.isOp()) return true;

        UUID owner = ownerMap.get(id);
        return owner == null || owner.equals(player.getUniqueId());
    }

    public boolean claimForbidden(Player player, String enchantId) {
        if (player == null || enchantId == null) return false;
        String id = enchantId.toLowerCase(Locale.ROOT).trim();
        if (!isForbidden(id)) return true;

        UUID currentOwner = ownerMap.get(id);
        if (currentOwner != null && !currentOwner.equals(player.getUniqueId()) && !player.isOp()) {
            return false;
        }
        ownerMap.put(id, player.getUniqueId());
        ownerNameMap.put(id, player.getName());
        save();
        return true;
    }

    public void releaseForbidden(String enchantId) {
        if (enchantId == null) return;
        String id = enchantId.toLowerCase(Locale.ROOT).trim();
        if (ownerMap.remove(id) != null) {
            ownerNameMap.remove(id);
            save();
        }
    }

    public void releaseAllOwnedBy(UUID playerUuid) {
        if (playerUuid == null) return;
        boolean changed = false;
        Iterator> it = ownerMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, UUID> entry = it.next();
            if (entry.getValue().equals(playerUuid)) {
                ownerNameMap.remove(entry.getKey());
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }
}
