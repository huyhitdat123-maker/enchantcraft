package com.enchantcraft.managers;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class ForbiddenManager {

    private final JavaPlugin plugin;
    private final File file;
    private FileConfiguration config;

    // Danh sách toàn bộ tuyệt học Cấm Kỵ độc bản
    public static final Set<String> FORBIDDEN_IDS = Set.of(
            "vu_dieu_nguyen_tu",
            "van_kiem_trieu_lai",
            "thich_nghi",
            "mat_kiem_soat",
            "sat_thu",
            "hien_te"
    );

    // Map<EnchantID, OwnerUUID>
    private final Map<String, UUID> owners = new HashMap<>();

    public ForbiddenManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "forbidden_owners.yml");
        load();
    }

    public void load() {
        if (!file.exists()) {
            try {
                if (file.getParentFile() != null) {
                    file.getParentFile().mkdirs();
                }
                file.createNewFile();
            } catch (IOException ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
        owners.clear();
        for (String id : FORBIDDEN_IDS) {
            String raw = config.getString("owners." + id);
            if (raw != null && !raw.isEmpty()) {
                try {
                    owners.put(id, UUID.fromString(raw));
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    public void save() {
        for (String id : FORBIDDEN_IDS) {
            UUID uuid = owners.get(id);
            config.set("owners." + id, uuid != null ? uuid.toString() : null);
        }
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Không thể lưu forbidden_owners.yml: " + e.getMessage());
        }
    }

    public boolean isForbidden(String enchantId) {
        return FORBIDDEN_IDS.contains(enchantId);
    }

    public boolean hasOwner(String enchantId) {
        return owners.containsKey(enchantId);
    }

    public UUID getOwner(String enchantId) {
        return owners.get(enchantId);
    }

    public boolean canUse(Player player, String enchantId) {
        if (!isForbidden(enchantId)) return true;
        UUID owner = owners.get(enchantId);
        if (owner == null) {
            claimOwner(enchantId, player.getUniqueId());
            return true;
        }
        return owner.equals(player.getUniqueId());
    }

    public void claimOwner(String enchantId, UUID playerUuid) {
        if (!isForbidden(enchantId)) return;
        owners.put(enchantId, playerUuid);
        save();
    }

    public void releaseOwner(String enchantId) {
        owners.remove(enchantId);
        save();
    }

    /**
     * Chuyển nhượng toàn bộ Cấm Kỵ của nạn nhân cho kẻ hạ gục trong PvP
     */
    public List<String> transferOnPvpKill(UUID victimId, UUID killerId) {
        List<String> transferred = new ArrayList<>();
        for (String id : FORBIDDEN_IDS) {
            if (victimId.equals(owners.get(id))) {
                owners.put(id, killerId);
                transferred.add(id);
            }
        }
        if (!transferred.isEmpty()) {
            save();
        }
        return transferred;
    }

    public List<String> getUnclaimedForbidden() {
        List<String> list = new ArrayList<>();
        for (String id : FORBIDDEN_IDS) {
            if (!owners.containsKey(id)) {
                list.add(id);
            }
        }
        return list;
    }
}
// End of ForbiddenManager
