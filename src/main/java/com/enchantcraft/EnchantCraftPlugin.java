package com.enchantcraft;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class EnchantCraftPlugin extends JavaPlugin {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("enchants.yml", false);

        this.enchantManager = new EnchantManager(this);
        this.enchantManager.loadEnchants();

        this.forbiddenManager = new ForbiddenManager(this);
        this.centralGuiManager = new CentralGuiManager(this);

        if (getCommand("enchantcraft") != null) {
            getCommand("enchantcraft").setExecutor(centralGuiManager);
        }

        getServer().getPluginManager().registerEvents(enchantManager, this);
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(centralGuiManager, this);

        // Chạy vòng lặp bị động mỗi 2 giây (40 ticks) giống bản 1.0.0
        Bukkit.getScheduler().runTaskTimer(this, () -> enchantManager.tickPassives(), 40L, 40L);

        for (Player online : Bukkit.getOnlinePlayers()) {
            forbiddenManager.updateTabTitle(online);
        }

        getLogger().info("EnchantCraft v1.2.0 da kich hoat thanh cong (91 phu phep + 4 Cam Ky, lenh /ce)!");
    }

    @Override
    public void onDisable() {
        saveConfig();
    }

    public boolean handleAdminCommand(Player player, String[] args) {
        String sub = args[0].toLowerCase();

        switch (sub) {
            case "reload" -> {
                reloadConfig();
                enchantManager.loadEnchants();
                player.sendMessage("§a[EnchantCraft] Đã tải lại toàn bộ config.yml và enchants.yml (91 phù phép)!");
                return true;
            }
            case "give" -> {
                if (args.length < 2) {
                    player.sendMessage("§eCách dùng: /ce give <mã_sách> [cấp_độ] [tên_người_chơi]");
                    return true;
                }
                String key = args[1].toLowerCase();
                int level = (args.length >= 3) ? parseIntSafe(args[2], 1) : 1;
                Player target = (args.length >= 4) ? Bukkit.getPlayer(args[3]) : player;

                if (target == null) {
                    player.sendMessage("§cKhông tìm thấy người chơi trực tuyến!");
                    return true;
                }
                ItemStack book = enchantManager.createEnchantBook(key, level);
                if (book == null) {
                    player.sendMessage("§cMã sách không tồn tại trong enchants.yml!");
                    return true;
                }
                target.getInventory().addItem(book);
                player.sendMessage("§aĐã trao sách §e" + key + " (Cấp " + level + ") §acho §f" + target.getName() + "§a!");
                return true;
            }
            case "resetforbidden" -> {
                for (String fKey : new String[]{"vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"}) {
                    getConfig().set("forbidden." + fKey + ".claimed", false);
                    getConfig().set("forbidden." + fKey + ".owner-uuid", "");
                }
                saveConfig();
                player.sendMessage("§4§l[EnchantCraft] §cĐã đặt lại trạng thái vô chủ cho toàn bộ 4 tuyệt học Cấm Kỵ!");
                return true;
            }
            default -> {
                centralGuiManager.openMainHub(player);
                return true;
            }
        }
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
