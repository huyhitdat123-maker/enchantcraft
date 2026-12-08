package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class EnchantCraftPlugin extends JavaPlugin implements TabExecutor {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();

        // Tạo enchants.yml nếu chưa có và tự động bổ sung các sách mới còn thiếu từ bản cập nhật
        syncMissingEnchants();

        ensureManagersReady();

        if (getCommand("ce") != null) {
            getCommand("ce").setExecutor(centralGuiManager);
        }
        if (getCommand("ec") != null) {
            getCommand("ec").setExecutor(this);
            getCommand("ec").setTabCompleter(this);
        }

        getServer().getPluginManager().registerEvents(enchantManager, this);
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(centralGuiManager, this);

        // Chạy mỗi 20 tick (1 giây) để khớp chính xác với cooldown của phù phép PASSIVE
        Bukkit.getScheduler().runTaskTimer(this, () -> enchantManager.tickPassives(), 20L, 20L);

        for (Player online : Bukkit.getOnlinePlayers()) {
            forbiddenManager.updateTabTitle(online);
        }

        getLogger().info("EnchantCraft v1.3.0 da kich hoat thanh cong (Lenh /ce & /ec)!");
    }

    private void ensureManagersReady() {
        if (this.enchantManager == null) {
            this.enchantManager = new EnchantManager(this);
            this.enchantManager.loadEnchants();
        }
        if (this.forbiddenManager == null) {
            this.forbiddenManager = new ForbiddenManager(this);
        }
        if (this.centralGuiManager == null) {
            this.centralGuiManager = new CentralGuiManager(this);
        }
    }

    /**
     * Tự động kiểm tra file enchants.yml trên server so với enchants.yml mặc định trong file .jar.
     * Bất kỳ sách mới hoặc mục quay thưởng nào còn thiếu sẽ được bổ sung mà không ghi đè chỉnh sửa cũ.
     *
     * @return Danh sách mã sách mới vừa được bổ sung vào enchants.yml
     */
    public List<String> syncMissingEnchants() {
        List<String> addedEnchants = new ArrayList<>();
        File enchantsFile = new File(getDataFolder(), "enchants.yml");

        if (!enchantsFile.exists()) {
            if (getResource("enchants.yml") != null) {
                saveResource("enchants.yml", false);
            }
            return addedEnchants;
        }

        try (InputStream defaultStream = getResource("enchants.yml")) {
            if (defaultStream == null) {
                return addedEnchants;
            }

            YamlConfiguration defaultCfg = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
            );
            YamlConfiguration diskCfg = YamlConfiguration.loadConfiguration(enchantsFile);
            boolean modified = false;

            // 1. Bổ sung các phù phép mới còn thiếu trong mục "enchants"
            ConfigurationSection defaultEnchants = defaultCfg.getConfigurationSection("enchants");
            if (defaultEnchants != null) {
                ConfigurationSection diskEnchants = diskCfg.getConfigurationSection("enchants");
                if (diskEnchants == null) {
                    diskEnchants = diskCfg.createSection("enchants");
                }

                for (String enchantKey : defaultEnchants.getKeys(false)) {
                    if (!diskEnchants.isConfigurationSection(enchantKey)) {
                        ConfigurationSection srcSec = defaultEnchants.getConfigurationSection(enchantKey);
                        if (srcSec != null) {
                            ConfigurationSection dstSec = diskEnchants.createSection(enchantKey);
                            copySection(srcSec, dstSec);
                            addedEnchants.add(enchantKey);
                            modified = true;
                        }
                    }
                }
            }

            // 2. Bổ sung sách mới vào danh sách pool của các gói quay thưởng trong "random_tiers"
            Set<String> addedLowerSet = new HashSet<>();
            for (String key : addedEnchants) {
                addedLowerSet.add(key.toLowerCase());
            }

            ConfigurationSection defaultTiers = defaultCfg.getConfigurationSection("random_tiers");
            if (defaultTiers != null) {
                ConfigurationSection diskTiers = diskCfg.getConfigurationSection("random_tiers");
                if (diskTiers == null) {
                    diskTiers = diskCfg.createSection("random_tiers");
                }

                for (String tierKey : defaultTiers.getKeys(false)) {
                    if (!diskTiers.isConfigurationSection(tierKey)) {
                        ConfigurationSection srcTier = defaultTiers.getConfigurationSection(tierKey);
                        if (srcTier != null) {
                            ConfigurationSection dstTier = diskTiers.createSection(tierKey);
                            copySection(srcTier, dstTier);
                            modified = true;
                        }
                    } else if (!addedLowerSet.isEmpty()) {
                        List<String> defaultPool = defaultTiers.getStringList(tierKey + ".pool");
                        List<String> diskPool = new ArrayList<>(diskTiers.getStringList(tierKey + ".pool"));
                        boolean poolChanged = false;

                        for (String entry : defaultPool) {
                            if (!entry.startsWith("TIER:")
                                    && addedLowerSet.contains(entry.toLowerCase())
                                    && !diskPool.contains(entry)) {
                                diskPool.add(entry);
                                poolChanged = true;
                            }
                        }

                        if (poolChanged) {
                            diskTiers.set(tierKey + ".pool", diskPool);
                            modified = true;
                        }
                    }
                }
            }

            if (modified) {
                diskCfg.save(enchantsFile);
                if (!addedEnchants.isEmpty()) {
                    getLogger().info("Da tu dong bo sung " + addedEnchants.size()
                            + " sach moi vao enchants.yml: " + String.join(", ", addedEnchants));
                }
            }
        } catch (IOException e) {
            getLogger().warning("Khong the dong bo sach moi vao enchants.yml: " + e.getMessage());
        }

        return addedEnchants;
    }

    private void copySection(ConfigurationSection source, ConfigurationSection target) {
        for (String key : source.getKeys(false)) {
            Object value = source.get(key);
            if (value instanceof ConfigurationSection subSource) {
                ConfigurationSection subTarget = target.createSection(key);
                copySection(subSource, subTarget);
            } else {
                target.set(key, value);
            }
        }
    }

    @Override
    public void onDisable() {
        if (this.enchantManager != null) {
            this.enchantManager.cleanupOnDisable();
        }
        saveConfig();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        try {
            ensureManagersReady();

            if (!sender.isOp() && !sender.hasPermission("enchantcraft.admin")) {
                sender.sendMessage("§cBạn không có quyền sử dụng lệnh /ec!");
                return true;
            }

            if (args.length == 0) {
                sender.sendMessage("§eCách dùng lệnh /ec:");
                sender.sendMessage("§7• §a/ec <mã_sách> [cấp_độ] [người_chơi] §7- Lấy sách theo cấp độ");
                sender.sendMessage("§7• §a/ec reload §7- Tải lại config.yml và tự đồng bộ sách mới vào enchants.yml");
                sender.sendMessage("§7• §a/ec resetforbidden §7- Đặt lại chủ sở hữu 4 sách Cấm Kỵ");
                return true;
            }

            String first = args[0].toLowerCase();

            if (first.equals("reload")) {
                reloadConfig();
                getConfig().options().copyDefaults(true);
                saveConfig();

                List<String> added = syncMissingEnchants();
                enchantManager.loadEnchants();

                if (!added.isEmpty()) {
                    sender.sendMessage("§a[EnchantCraft] Đã tải lại cấu hình và tự động bổ sung §e"
                            + added.size() + " sách mới §avào enchants.yml:");
                    sender.sendMessage("§7➤ §d" + String.join("§7, §d", added));
                } else {
                    sender.sendMessage("§a[EnchantCraft] Đã tải lại toàn bộ config.yml và enchants.yml!");
                }
                return true;
            }

            if (first.equals("resetforbidden")) {
                for (String fKey : new String[]{"vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"}) {
                    getConfig().set("forbidden." + fKey + ".claimed", false);
                    getConfig().set("forbidden." + fKey + ".owner-uuid", "");
                }
                saveConfig();
                for (Player online : Bukkit.getOnlinePlayers()) {
                    forbiddenManager.updateTabTitle(online);
                }
                sender.sendMessage("§4§l[EnchantCraft] §cĐã đặt lại trạng thái vô chủ cho 4 tuyệt học Cấm Kỵ!");
                return true;
            }

            int offset = first.equals("give") ? 1 : 0;
            if (args.length <= offset) {
                sender.sendMessage("§cHãy nhập mã sách phù phép! Ví dụ: §e/ec tu_sua 3");
                return true;
            }

            String key = args[offset].toLowerCase();
            CustomEnchant ce = enchantManager.getEnchant(key);
            if (ce == null) {
                sender.sendMessage("§cKhông tìm thấy mã sách §e" + key + " §ctrong enchants.yml!");
                return true;
            }

            int rawLevel = (args.length > offset + 1) ? parseIntSafe(args[offset + 1], 1) : 1;
            int safeLevel = Math.min(ce.getMaxLevel(), Math.max(1, rawLevel));

            Player target = (args.length > offset + 2)
                    ? Bukkit.getPlayer(args[offset + 2])
                    : (sender instanceof Player p ? p : null);

            if (target == null) {
                sender.sendMessage("§cKhông tìm thấy người chơi mục tiêu trực tuyến!");
                return true;
            }

            ItemStack book = enchantManager.createEnchantBook(key, safeLevel);
            HashMap<Integer, ItemStack> overflow = target.getInventory().addItem(book);
            for (ItemStack left : overflow.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), left);
            }

            sender.sendMessage("§aĐã trao sách §d" + ce.getDisplayName() + " (Cấp " + safeLevel + "/" + ce.getMaxLevel() + ") §acho §f" + target.getName() + "§a!");
            return true;
        } catch (Throwable t) {
            sender.sendMessage("§c[EnchantCraft Lỗi] " + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace();
            return true;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> suggestions = new ArrayList<>();
        try {
            ensureManagersReady();
            if (!sender.isOp() && !sender.hasPermission("enchantcraft.admin")) return suggestions;

            boolean hasGivePrefix = args.length > 0 && args[0].equalsIgnoreCase("give");
            int offset = hasGivePrefix ? 1 : 0;

            if (args.length == 1) {
                String prefix = args[0].toLowerCase();
                for (String sub : List.of("reload", "resetforbidden", "give")) {
                    if (sub.startsWith(prefix)) suggestions.add(sub);
                }
                for (CustomEnchant ce : enchantManager.getAllEnchants()) {
                    if (ce.getId().startsWith(prefix)) suggestions.add(ce.getId());
                }
            } else if (args.length == 1 + offset && hasGivePrefix) {
                String prefix = args[offset].toLowerCase();
                for (CustomEnchant ce : enchantManager.getAllEnchants()) {
                    if (ce.getId().startsWith(prefix)) suggestions.add(ce.getId());
                }
            } else if (args.length == 2 + offset
                    && !args[0].equalsIgnoreCase("reload")
                    && !args[0].equalsIgnoreCase("resetforbidden")) {
                CustomEnchant ce = enchantManager.getEnchant(args[offset]);
                int maxLvl = (ce != null) ? ce.getMaxLevel() : 5;
                for (int i = 1; i <= maxLvl; i++) {
                    String lvlStr = String.valueOf(i);
                    if (lvlStr.startsWith(args[1 + offset])) suggestions.add(lvlStr);
                }
            } else if (args.length == 3 + offset) {
                String prefix = args[2 + offset].toLowerCase();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase().startsWith(prefix)) suggestions.add(p.getName());
                }
            }
        } catch (Throwable ignored) {
        }
        return suggestions;
    }

    private int parseIntSafe(String input, int fallback) {
        try {
            return Integer.parseInt(input);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public EnchantManager getEnchantManager() {
        return enchantManager;
    }

    public ForbiddenManager getForbiddenManager() {
        return forbiddenManager;
    }

    public CentralGuiManager getCentralGuiManager() {
        return centralGuiManager;
    }
}
