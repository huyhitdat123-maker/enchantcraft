package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class EnchantCraftPlugin extends JavaPlugin implements TabExecutor {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Chỉ tạo enchants.yml nếu chưa tồn tại, tuyệt đối không ghi đè cấu hình đã chỉnh sửa
        if (getResource("enchants.yml") != null) {
            saveResource("enchants.yml", false);
        }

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
                sender.sendMessage("§7• §a/ec reload §7- Tải lại config.yml và enchants.yml");
                sender.sendMessage("§7• §a/ec resetforbidden §7- Đặt lại chủ sở hữu 4 sách Cấm Kỵ");
                return true;
            }

            String first = args[0].toLowerCase();

            if (first.equals("reload")) {
                reloadConfig();
                if (getResource("enchants.yml") != null) {
                    saveResource("enchants.yml", false);
                }
                enchantManager.loadEnchants();
                sender.sendMessage("§a[EnchantCraft] Đã tải lại toàn bộ config.yml và enchants.yml!");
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
