package ru.mirtime.cases;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.EndPortalFrame;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MirTimeCases extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {

    public static class CasesHolder implements InventoryHolder {
        public final boolean isPreview;
        private Inventory inv;

        public CasesHolder(boolean isPreview) {
            this.isPreview = isPreview;
        }

        @Override public Inventory getInventory() { return inv; }
        public void setInventory(Inventory inv) { this.inv = inv; }
    }

    private File keysFile;
    private YamlConfiguration keysDb;
    private final Set<UUID> spinning = new HashSet<>();
    private final Map<Integer, String> slotToCase = new HashMap<>();
    private boolean pedestalBusy = false;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        keysFile = new File(getDataFolder(), "keys.yml");
        if (!keysFile.exists()) {
            try { keysFile.createNewFile(); } catch (IOException ignored) {}
        }
        keysDb = YamlConfiguration.loadConfiguration(keysFile);

        if (getCommand("mtcase") != null) {
            getCommand("mtcase").setExecutor(this);
            getCommand("mtcase").setTabCompleter(this);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        cleanupLeftoverDisplays();
        spawnHolograms();
        startAmbientParticles();

        getLogger().info("MirTimeCases v2.3 (Горизонтальный 3D-барабан казино + 3 тира эффектов) запущен!");
    }

    @Override
    public void onDisable() {
        cleanupLeftoverDisplays();
    }

    private void cleanupLeftoverDisplays() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntities()) {
                if (ent.getScoreboardTags().contains("mt_case_anim")) {
                    ent.remove();
                }
            }
        }
    }

    private Location getPedestalLocation() {
        String wName = getConfig().getString("chest.world", "");
        World w = Bukkit.getWorld(wName);
        if (w == null) return null;
        int x = getConfig().getInt("chest.x");
        int y = getConfig().getInt("chest.y");
        int z = getConfig().getInt("chest.z");
        if (x == 0 && y == 80 && z == 0) return null;
        return new Location(w, x + 0.5, y, z + 0.5);
    }

    private void startAmbientParticles() {
        new BukkitRunnable() {
            double angle = 0;

            @Override
            public void run() {
                Location base = getPedestalLocation();
                if (base == null || base.getWorld() == null) return;
                Location center = base.clone().add(0, 0.9, 0);
                if (base.getWorld().getNearbyPlayers(center, 24).isEmpty()) return;

                for (int i = 0; i < 2; i++) {
                    double a = angle + (i * Math.PI);
                    double px = center.getX() + Math.cos(a) * 0.75;
                    double pz = center.getZ() + Math.sin(a) * 0.75;
                    base.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, px, center.getY(), pz, 1, 0, 0.02, 0, 0.01);
                }
                angle += 0.35;
            }
        }.runTaskTimer(this, 10L, 4L);
    }
    private void saveKeys() {
        try { keysDb.save(keysFile); } catch (IOException ignored) {}
    }

    private int getKeys(String player, String caseId) {
        return keysDb.getInt(player.toLowerCase() + "." + caseId.toLowerCase(), 0);
    }

    private void addKeys(String player, String caseId, int amount) {
        String path = player.toLowerCase() + "." + caseId.toLowerCase();
        keysDb.set(path, Math.max(0, keysDb.getInt(path, 0) + amount));
        saveKeys();
    }

    private double getPlaceholderValue(Player p, String placeholder) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
                Method setPlaceholders = papi.getMethod("setPlaceholders", Player.class, String.class);
                String res = (String) setPlaceholders.invoke(null, p, placeholder);
                return Double.parseDouble(res.replaceAll("[^0-9.]", ""));
            }
        } catch (Exception ignored) {}
        return 0.0;
    }

    private void removeOldHolograms(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        for (Entity ent : loc.getWorld().getNearbyEntities(loc, 2.5, 4.0, 2.5)) {
            if (ent instanceof ArmorStand as && as.getScoreboardTags().contains("mt_case_holo")) {
                as.remove();
            }
        }
    }

    private void spawnHolograms() {
        Location base = getPedestalLocation();
        if (base == null || base.getWorld() == null) return;

        Block b = base.getBlock();
        if (b.getType() == Material.ENDER_CHEST || b.getType() == Material.END_PORTAL_FRAME) {
            b.setType(Material.END_PORTAL_FRAME);
            if (b.getBlockData() instanceof EndPortalFrame frame) {
                frame.setEye(true);
                b.setBlockData(frame);
            }
        }

        removeOldHolograms(base);
        createHoloLine(base.clone().add(0, 1.45, 0), "&#0055ff&l◈ &#00E5FF&lТАЙНИК АНАРХИИ &#0055ff&l◈");
        createHoloLine(base.clone().add(0, 1.15, 0), "&#00FF66➥ Нажмите ПКМ&f, чтобы открыть");
    }

    private void createHoloLine(Location loc, String text) {
        ArmorStand as = (ArmorStand) loc.getWorld().spawnEntity(loc, EntityType.ARMOR_STAND);
        as.setVisible(false);
        as.setGravity(false);
        as.setMarker(true);
        as.setCustomName(color(text));
        as.setCustomNameVisible(true);
        as.addScoreboardTag("mt_case_holo");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String prefix = color(getConfig().getString("prefix", "&#0055ff&l⚡ &#00E5FF&lКЕЙСЫ &8» "));
        List<String> list = Arrays.asList(args);
        if (list.isEmpty()) {
            if (sender instanceof Player p) openCasesMenu(p);
            return true;
        }
        if (!sender.hasPermission("mirtime.cases.admin")) {
            sender.sendMessage(prefix + color("&cНедостаточно прав!"));
            return true;
        }
        String sub = list.get(0).toLowerCase();
        switch (sub) {
            case "spawn", "setblock" -> {
                if (!(sender instanceof Player p)) return true;
                Location oldLoc = getPedestalLocation();
                if (oldLoc != null) {
                    removeOldHolograms(oldLoc);
                    Material oldMat = oldLoc.getBlock().getType();
                    if (oldMat == Material.ENDER_CHEST || oldMat == Material.END_PORTAL_FRAME) {
                        oldLoc.getBlock().setType(Material.AIR);
                    }
                }

                Block b = p.getLocation().getBlock();
                b.setType(Material.END_PORTAL_FRAME);
                if (b.getBlockData() instanceof EndPortalFrame frame) {
                    frame.setEye(true);
                    b.setBlockData(frame);
                }
                p.teleport(p.getLocation().add(0, 1.0, 0));

                getConfig().set("chest.world", b.getWorld().getName());
                getConfig().set("chest.x", b.getX());
                getConfig().set("chest.y", b.getY());
                getConfig().set("chest.z", b.getZ());
                saveConfig();
                spawnHolograms();

                p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_FRAME_FILL, 1f, 1.1f);
                p.sendMessage(prefix + color("&#00FF66Рамка портала кейсов установлена на координатах (&f" + b.getX() + " " + b.getY() + " " + b.getZ() + "&#00FF66)!"));
            }
            case "give" -> {
                if (list.size() < 4) {
                    sender.sendMessage(prefix + color("&fИспользование: &#00FF66/mtcase give <ник> <кейс> <кол-во>"));
                    return true;
                }
                String targetName = list.get(1);
                String caseId = list.get(2).toLowerCase();
                if (!getConfig().contains("cases." + caseId)) {
                    sender.sendMessage(prefix + color("&cКейс с таким ID не найден в config.yml!"));
                    return true;
                }
                int amt = 1;
                try { amt = Math.max(1, Integer.parseInt(list.get(3))); } catch (Exception ignored) {}
                addKeys(targetName, caseId, amt);
                sender.sendMessage(prefix + color("&#00FF66Выдано &f" + amt + " кл. &#00FF66от кейса &#00E5FF" + caseId + " &#00FF66игроку &f" + targetName));
                Player online = Bukkit.getPlayerExact(targetName);
                if (online != null) {
                    online.sendMessage(prefix + color("&#00FF66Вы получили &f" + amt + " ключ(ей) &#00FF66от кейса &#00E5FF" + caseId + "&f! Открыть: &#00FF66/mtcase"));
                }
            }
            case "reload" -> {
                reloadConfig();
                spawnHolograms();
                sender.sendMessage(prefix + color("&#00FF66Конфиг MirTimeCases v2.3 перезагружен!"));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        if (!sender.hasPermission("mirtime.cases.admin")) return List.of();
        List<String> list = Arrays.asList(args);
        if (list.size() == 1) return List.of("spawn", "give", "reload");
        if (list.size() == 2 && list.get(0).equalsIgnoreCase("give")) return null;
        if (list.size() == 3 && list.get(0).equalsIgnoreCase("give")) {
            ConfigurationSection sec = getConfig().getConfigurationSection("cases");
            return (sec != null) ? new ArrayList<>(sec.getKeys(false)) : List.of();
        }
        if (list.size() == 4 && list.get(0).equalsIgnoreCase("give")) return List.of("1", "3", "5", "10");
        return List.of();
    }
    private boolean isCaseChest(Block b) {
        if (b == null) return false;
        String w = getConfig().getString("chest.world", "");
        return b.getWorld().getName().equalsIgnoreCase(w)
                && b.getX() == getConfig().getInt("chest.x")
                && b.getY() == getConfig().getInt("chest.y")
                && b.getZ() == getConfig().getInt("chest.z");
    }

    @EventHandler
    public void onChestClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        if (isCaseChest(e.getClickedBlock())) {
            e.setCancelled(true);
            openCasesMenu(e.getPlayer());
        }
    }

    @EventHandler
    public void onChestBreak(BlockBreakEvent e) {
        if (isCaseChest(e.getBlock()) && !e.getPlayer().hasPermission("mirtime.cases.admin")) {
            e.setCancelled(true);
        }
    }

    private void openCasesMenu(Player p) {
        CasesHolder holder = new CasesHolder(false);
        Inventory inv = Bukkit.createInventory(holder, 45, color("&#0055ff&l◈ &#00E5FF&lТАЙНИК АНАРХИИ &8| &#00FF66Кейсы"));
        holder.setInventory(inv);

        ItemStack blue = item(Material.BLUE_STAINED_GLASS_PANE, "&#0055ff▪", null, false);
        ItemStack cyan = item(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&#00E5FF▫", null, false);
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " ", null, false);

        for (int i = 0; i < 45; i++) inv.setItem(i, dark);
        for (int s : new int[]{0, 1, 7, 8, 9, 17, 18, 26, 27, 35, 36, 37, 43, 44}) inv.setItem(s, blue);
        for (int s : new int[]{2, 4, 6, 38, 40, 42}) inv.setItem(s, cyan);

        slotToCase.clear();
        ConfigurationSection sec = getConfig().getConfigurationSection("cases");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                int slot = sec.getInt(key + ".slot", 22);
                Material mat = Material.matchMaterial(sec.getString(key + ".material", "CHEST"));
                if (mat == null) mat = Material.CHEST;
                int count = getKeys(p.getName(), key);

                List<String> lore = new ArrayList<>();
                lore.add(color("&#0055ff&m                              "));
                for (String line : sec.getStringList(key + ".lore")) lore.add(color(line));
                lore.add(color(" &#0055ff● &fВаших ключей: " + (count > 0 ? "&#00FF66&l" + count + " шт." : "&c0 шт.")));
                lore.add(color("&#0055ff&m                              "));

                if (count > 0) {
                    lore.add(color("&#00FF66[ЛКМ] &fКрутить 3D-Рулетку Казино!"));
                }
                if (sec.getBoolean(key + ".token-buy.enabled", false)) {
                    int price = sec.getInt(key + ".token-buy.price", 10000);
                    lore.add(color("&#FFD700[Shift + ЛКМ] &fОткрыть за &#00FF66" + price + " токенов (⛁)"));
                }
                lore.add(color("&#00E5FF[ПКМ] &fПосмотреть содержимое кейса"));

                inv.setItem(slot, item(mat, sec.getString(key + ".name", key), lore, count > 0));
                slotToCase.put(slot, key);
            }
        }
        p.openInventory(inv);
    }

    private void openPreviewMenu(Player p, String caseId) {
        ConfigurationSection sec = getConfig().getConfigurationSection("cases." + caseId + ".rewards");
        if (sec == null) return;

        CasesHolder holder = new CasesHolder(true);
        String caseTitle = getConfig().getString("cases." + caseId + ".name", "Кейс");
        Inventory inv = Bukkit.createInventory(holder, 36, color("&#0055ff&l👁 Дроп: " + caseTitle));
        holder.setInventory(inv);

        ItemStack blue = item(Material.BLUE_STAINED_GLASS_PANE, "&#0055ff▪", null, false);
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " ", null, false);
        for (int i = 0; i < 36; i++) inv.setItem(i, dark);
        for (int s : new int[]{0, 1, 7, 8, 9, 17, 18, 26, 27, 28, 34, 35}) inv.setItem(s, blue);

        int[] grid = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int idx = 0;
        for (String rKey : sec.getKeys(false)) {
            if (idx >= grid.length) break;
            String rName = sec.getString(rKey + ".name", "Награда");
            Material mat = Material.matchMaterial(sec.getString(rKey + ".material", "DIAMOND"));
            if (mat == null) mat = Material.DIAMOND;
            int chance = sec.getInt(rKey + ".chance", 10);
            boolean rare = sec.getBoolean(rKey + ".broadcast", false);

            List<String> lore = List.of(
                    color(" &#0055ff● &fШанс выпадения: &#00FF66" + chance + "%"),
                    color(rare ? " &#FFD700★ Редкий выигрыш!" : " &7Обычная награда")
            );
            inv.setItem(grid[idx++], item(mat, rName, lore, rare));
        }

        inv.setItem(31, item(Material.ARROW, "&#00E5FF&l⬅ Вернуться к выбору кейсов", null, false));
        p.openInventory(inv);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof CasesHolder holder)) return;

        e.setCancelled(true);
        if (holder.isPreview) {
            if (e.getRawSlot() == 31) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
                openCasesMenu(p);
            }
            return;
        }

        String caseId = slotToCase.get(e.getRawSlot());
        if (caseId == null || spinning.contains(p.getUniqueId())) return;

        if (e.isRightClick() && !e.isShiftClick()) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.3f);
            openPreviewMenu(p, caseId);
            return;
        }

        String prefix = color(getConfig().getString("prefix", "&#0055ff&l⚡ &#00E5FF&lКЕЙСЫ &8» "));
        int keys = getKeys(p.getName(), caseId);

        if (e.isShiftClick()) {
            String path = "cases." + caseId + ".token-buy";
            if (getConfig().getBoolean(path + ".enabled", false)) {
                int price = getConfig().getInt(path + ".price", 10000);
                String ph = getConfig().getString(path + ".placeholder", "%playerpoints_points%");
                double bal = getPlaceholderValue(p, ph);
                if (bal < price) {
                    p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    p.sendMessage(prefix + color("&cНедостаточно токенов! Нужно: &#00E5FF" + price + " токенов&c."));
                    return;
                }
                String takeCmd = getConfig().getString(path + ".take-command", "points take %player% " + price);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), takeCmd.replace("%player%", p.getName()));
                p.closeInventory();
                startHorizontalCasinoRoulette(p, caseId);
                return;
            }
        }

        if (keys > 0) {
            addKeys(p.getName(), caseId, -1);
            p.closeInventory();
            startHorizontalCasinoRoulette(p, caseId);
            return;
        }

        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        p.sendMessage(prefix + color("&cУ вас нет ключей! Нажмите &#FFD700Shift + ЛКМ &cдля открытия за токены или купите на &#00E5FFdon.mir-time.ru"));
    }
    private record RewardEntry(String name, Material mat, int chance, boolean broadcast, List<String> commands) {}

    private BlockDisplay spawnPart(World w, Location loc, Material mat, Vector3f scale, float rotY, boolean glow) {
        BlockDisplay bd = (BlockDisplay) w.spawnEntity(loc, EntityType.BLOCK_DISPLAY);
        bd.setBlock(Bukkit.createBlockData(mat));
        bd.setBrightness(new Display.Brightness(15, 15));
        bd.setGlowing(glow);
        bd.addScoreboardTag("mt_case_anim");
        bd.setTransformation(new Transformation(
                new Vector3f(-scale.x / 2f, -scale.y / 2f, -scale.z / 2f),
                new AxisAngle4f(rotY, 0f, 1f, 0f),
                scale,
                new AxisAngle4f(0f, 0f, 1f, 0f)
        ));
        return bd;
    }

    private void startHorizontalCasinoRoulette(Player p, String caseId) {
        ConfigurationSection sec = getConfig().getConfigurationSection("cases." + caseId + ".rewards");
        if (sec == null) return;

        List<RewardEntry> pool = new ArrayList<>();
        int totalWeight = 0;
        for (String rKey : sec.getKeys(false)) {
            String rName = sec.getString(rKey + ".name", "Награда");
            Material mat = Material.matchMaterial(sec.getString(rKey + ".material", "DIAMOND"));
            if (mat == null) mat = Material.DIAMOND;
            int chance = Math.max(1, sec.getInt(rKey + ".chance", 10));
            boolean bc = sec.getBoolean(rKey + ".broadcast", false);
            List<String> cmds = sec.getStringList(rKey + ".commands");
            pool.add(new RewardEntry(rName, mat, chance, bc, cmds));
            totalWeight += chance;
        }
        if (pool.isEmpty()) return;

        int roll = new Random().nextInt(totalWeight);
        int cur = 0;
        RewardEntry winner = pool.get(0);
        for (RewardEntry r : pool) {
            cur += r.chance;
            if (roll < cur) {
                winner = r;
                break;
            }
        }

        // Индивидуальные настройки 3D-рулетки под каждый тир кейса (cheap / medium / expensive)
        final int tier; // 1 = Базовый, 2 = Продвинутый, 3 = Легендарный
        if (caseId.equalsIgnoreCase("expensive")) {
            tier = 3;
        } else if (caseId.equalsIgnoreCase("medium")) {
            tier = 2;
        } else {
            tier = 1;
        }

        final int sectors = (tier == 3) ? 16 : ((tier == 2) ? 12 : 8);
        final double rimRadius = (tier == 3) ? 2.35 : ((tier == 2) ? 1.95 : 1.55);
        final double itemRadius = rimRadius - 0.52;
        final int spinDuration = (tier == 3) ? 140 : ((tier == 2) ? 110 : 80);
        final int fullSpins = (tier == 3) ? 7 : ((tier == 2) ? 5 : 3);

        final Material matA = (tier == 3) ? Material.GOLD_BLOCK : ((tier == 2) ? Material.BLUE_CONCRETE : Material.LIME_CONCRETE);
        final Material matB = (tier == 3) ? Material.NETHERITE_BLOCK : ((tier == 2) ? Material.CYAN_CONCRETE : Material.GRAY_CONCRETE);
        final Material pinMat = (tier == 3) ? Material.SEA_LANTERN : ((tier == 2) ? Material.GLOWSTONE : Material.END_ROD);
        final Particle trailParticle = (tier == 3) ? Particle.FLAME : ((tier == 2) ? Particle.SOUL_FIRE_FLAME : Particle.END_ROD);

        Location pedestal = getPedestalLocation();
        final boolean usePedestal = (pedestal != null
                && pedestal.getWorld() != null
                && pedestal.getWorld().equals(p.getWorld())
                && pedestal.distanceSquared(p.getLocation()) <= 144.0
                && !pedestalBusy);

        if (usePedestal) pedestalBusy = true;

        // Горизонтальный стол рулетки лежит на высоте Y + 1.15 над рамкой портала
        Location center = usePedestal
                ? pedestal.clone().add(0, 1.15, 0)
                : p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(2.8)).add(0, 1.15, 0);

        World world = center.getWorld();
        if (world == null) return;

        // Угол со стороны игрока, где стоит указатель-стрелка над горизонтальным столом
        final double pointerAngle = Math.atan2(p.getLocation().getZ() - center.getZ(), p.getLocation().getX() - center.getX());

        List<RewardEntry> sectorItems = new ArrayList<>();
        Random rnd = new Random();
        for (int i = 0; i < sectors; i++) {
            sectorItems.add(i == 0 ? winner : pool.get(rnd.nextInt(pool.size())));
        }

        List<Entity> allEntities = new ArrayList<>();
        List<BlockDisplay> rimBlocks = new ArrayList<>();
        List<BlockDisplay> dividerPins = new ArrayList<>();
        List<BlockDisplay> spokes = new ArrayList<>();
        List<ItemDisplay> itemDisplays = new ArrayList<>();

        // 1. Центральная ступица стола (Маяк / Морской фонарь)
        BlockDisplay hub = spawnPart(world, center, tier == 3 ? Material.BEACON : Material.SEA_LANTERN,
                new Vector3f(0.55f, 0.35f, 0.55f), 0f, true);
        allEntities.add(hub);

        // 2. Указатель-стрелка над краем горизонтального стола со стороны игрока
        Location pointerLoc = center.clone().add(Math.cos(pointerAngle) * (rimRadius + 0.15), 0.52, Math.sin(pointerAngle) * (rimRadius + 0.15));
        BlockDisplay pointer = spawnPart(world, pointerLoc, tier == 3 ? Material.REDSTONE_BLOCK : Material.EMERALD_BLOCK,
                new Vector3f(0.24f, 0.45f, 0.24f), (float) -pointerAngle, true);
        allEntities.add(pointer);

        ArmorStand winTag = (ArmorStand) world.spawnEntity(pointerLoc.clone().add(0, 0.45, 0), EntityType.ARMOR_STAND);
        winTag.setVisible(false);
        winTag.setGravity(false);
        winTag.setMarker(true);
        winTag.setCustomName(color("&#00FF66&l▼ ВЫИГРЫШ ▼"));
        winTag.setCustomNameVisible(true);
        winTag.addScoreboardTag("mt_case_anim");
        allEntities.add(winTag);

        // 3. Собираем горизонтальный 3D-диск из микро-блоков (повёрнуто на 90° в горизонтальную плоскость XZ)
        float segWidth = (float) ((2 * Math.PI * rimRadius) / sectors) * 0.92f;
        for (int i = 0; i < sectors; i++) {
            Material rMat = (i == 0) ? Material.DIAMOND_BLOCK : ((i % 2 == 0) ? matA : matB);
            BlockDisplay rim = spawnPart(world, center, rMat, new Vector3f(0.42f, 0.22f, segWidth), 0f, i == 0 || tier == 3);
            rimBlocks.add(rim);
            allEntities.add(rim);

            BlockDisplay pin = spawnPart(world, center, pinMat, new Vector3f(0.48f, 0.32f, 0.12f), 0f, true);
            dividerPins.add(pin);
            allEntities.add(pin);

            BlockDisplay spoke = spawnPart(world, center, tier == 3 ? Material.ORANGE_STAINED_GLASS : Material.LIGHT_BLUE_STAINED_GLASS,
                    new Vector3f((float) (rimRadius - 0.3), 0.10f, 0.14f), 0f, false);
            spokes.add(spoke);
            allEntities.add(spoke);

            ItemDisplay id = (ItemDisplay) world.spawnEntity(center, EntityType.ITEM_DISPLAY);
            id.setItemStack(item(sectorItems.get(i).mat, sectorItems.get(i).name, null, true));
            id.setBrightness(new Display.Brightness(15, 15));
            id.addScoreboardTag("mt_case_anim");
            itemDisplays.add(id);
            allEntities.add(id);
        }

        String caseTitle = getConfig().getString("cases." + caseId + ".name", "Кейс");
        spinning.add(p.getUniqueId());
        world.playSound(center, tier == 3 ? Sound.ENTITY_WITHER_SPAWN : Sound.BLOCK_BEACON_ACTIVATE, 0.9f, tier == 3 ? 1.4f : 1.1f);
        p.sendTitle(color(tier == 3 ? "&#FFD700&l👑 ЛЕГЕНДАРНЫЙ БАРАБАН" : "&#0055ff&l⚡ &#00E5FF&lРУЛЕТКА MIR-TIME"), color(caseTitle), 5, 45, 10);

        // Финальный угол: сектор 0 (winner) останавливается точно под pointerAngle
        final double targetStopAngle = pointerAngle + (Math.PI * 2.0 * fullSpins);
        RewardEntry finalWinner = winner;
        new BukkitRunnable() {
            int tick = 0;
            int lastSectorPassed = -1;

            @Override
            public void run() {
                tick++;

                double progress = Math.min(1.0, (double) tick / spinDuration);
                double eased = 1.0 - Math.pow(1.0 - progress, 3.0);
                double currentAngle = targetStopAngle * eased;

                int currentSector = (int) Math.floor((currentAngle * sectors) / (2 * Math.PI));
                float kickY = 0f;
                if (currentSector != lastSectorPassed && tick <= spinDuration) {
                    lastSectorPassed = currentSector;
                    kickY = 0.22f;
                    world.playSound(pointerLoc, Sound.BLOCK_NOTE_BLOCK_HAT, 0.9f, tier == 3 ? 1.8f : 1.4f);
                }
                pointer.teleport(pointerLoc.clone().add(0, kickY, 0));

                // Вращаем все 3D-детали в горизонтальной плоскости XZ (на 90 градусов от вертикали)
                for (int i = 0; i < sectors; i++) {
                    double segAngle = currentAngle + (2 * Math.PI * i) / sectors;
                    double divAngle = segAngle + (Math.PI / sectors);

                    // 1. Сектор внешнего обода стола
                    Location rimLoc = center.clone().add(Math.cos(segAngle) * rimRadius, 0, Math.sin(segAngle) * rimRadius);
                    rimBlocks.get(i).teleport(rimLoc);
                    rimBlocks.get(i).setTransformation(new Transformation(
                            new Vector3f(-0.21f, -0.11f, -segWidth / 2f),
                            new AxisAngle4f((float) -segAngle, 0f, 1f, 0f),
                            new Vector3f(0.42f, 0.22f, segWidth),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));

                    // 2. Разделительный штырь между секторами
                    Location pinLoc = center.clone().add(Math.cos(divAngle) * (rimRadius + 0.04), 0.05, Math.sin(divAngle) * (rimRadius + 0.04));
                    dividerPins.get(i).teleport(pinLoc);
                    dividerPins.get(i).setTransformation(new Transformation(
                            new Vector3f(-0.24f, -0.16f, -0.06f),
                            new AxisAngle4f((float) -divAngle, 0f, 1f, 0f),
                            new Vector3f(0.48f, 0.32f, 0.12f),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));

                    // 3. Радиальная спица от центра к ободу
                    double spokeMid = (rimRadius - 0.25) / 2.0;
                    Location spokeLoc = center.clone().add(Math.cos(segAngle) * spokeMid, -0.02, Math.sin(segAngle) * spokeMid);
                    spokes.get(i).teleport(spokeLoc);
                    spokes.get(i).setTransformation(new Transformation(
                            new Vector3f((float) -spokeMid, -0.05f, -0.07f),
                            new AxisAngle4f((float) -segAngle, 0f, 1f, 0f),
                            new Vector3f((float) (rimRadius - 0.25), 0.10f, 0.14f),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));

                    // 4. 3D-предмет, лежащий/парящий на своей ячейке стола
                    Location itemLoc = center.clone().add(Math.cos(segAngle) * itemRadius, 0.34, Math.sin(segAngle) * itemRadius);
                    itemDisplays.get(i).teleport(itemLoc);
                    itemDisplays.get(i).setTransformation(new Transformation(
                            new Vector3f(0f, 0f, 0f),
                            new AxisAngle4f((float) (-segAngle + Math.PI / 2.0), 0f, 1f, 0f),
                            new Vector3f(0.55f, 0.55f, 0.55f),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));
                }

                // Эффекты по тирам во время вращения
                if (tick <= spinDuration) {
                    if (tier == 3 && tick % 2 == 0) {
                        double fireA = tick * 0.45;
                        world.spawnParticle(Particle.FLAME, center.clone().add(Math.cos(fireA) * rimRadius, 0.3, Math.sin(fireA) * rimRadius), 3, 0.05, 0.15, 0.05, 0.02);
                        world.spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(Math.cos(-fireA) * rimRadius, 0.3, Math.sin(-fireA) * rimRadius), 3, 0.05, 0.15, 0.05, 0.02);
                    } else if (tier == 2 && tick % 3 == 0) {
                        world.spawnParticle(trailParticle, center.clone().add(0, 0.25, 0), 4, 0.6, 0.1, 0.6, 0.01);
                    } else if (tier == 1 && tick % 5 == 0) {
                        world.spawnParticle(trailParticle, center.clone().add(0, 0.25, 0), 2, 0.4, 0.1, 0.4, 0.01);
                    }
                }

                // Момент остановки барабана
                if (tick == spinDuration) {
                    winTag.setCustomName(color("&#FFD700&l★ " + finalWinner.name + " &#FFD700&l★"));

                    if (tier == 3) {
                        world.strikeLightningEffect(center);
                        world.strikeLightningEffect(pointerLoc);
                        world.spawnParticle(Particle.TOTEM_OF_UNDYING, center.clone().add(0, 0.6, 0), 90, 1.2, 0.8, 1.2, 0.3);
                        world.spawnParticle(Particle.DRAGON_BREATH, center.clone().add(0, 0.4, 0), 50, 1.1, 0.3, 1.1, 0.05);
                        world.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.3f, 1.0f);
                        world.playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.3f);
                    } else if (tier == 2) {
                        world.strikeLightningEffect(pointerLoc);
                        world.spawnParticle(Particle.TOTEM_OF_UNDYING, pointerLoc, 45, 0.6, 0.6, 0.6, 0.2);
                        world.playSound(center, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.1f, 1.2f);
                    } else {
                        world.spawnParticle(Particle.HAPPY_VILLAGER, pointerLoc, 25, 0.5, 0.4, 0.5, 0.1);
                        world.playSound(center, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.3f);
                    }

                    p.sendTitle(color("&#00FF66&lВЫ ВЫИГРАЛИ!"), color(finalWinner.name), 5, 55, 15);
                    p.sendMessage(color(getConfig().getString("prefix") + "&#00FF66Поздравляем! Вы выиграли: " + finalWinner.name));

                    if (finalWinner.broadcast) {
                        Bukkit.broadcastMessage(color("&#0055ff&l[КЕЙСЫ] &#00E5FF" + p.getName() + " &fоткрыл " + caseTitle + " &fи выбил: " + finalWinner.name + "&f!"));
                    }
                    for (String cmd : finalWinner.commands) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
                    }
                }

                // Взлёт и вращение победного предмета над столом после остановки
                if (tick > spinDuration && tick < spinDuration + 45) {
                    ItemDisplay winItem = itemDisplays.get(0);
                    double lift = (tick - spinDuration) * 0.025;
                    winItem.teleport(pointerLoc.clone().add(0, 0.15 + lift, 0));
                    float pulse = 0.72f + (float) Math.sin(tick * 0.35) * 0.12f;
                    winItem.setTransformation(new Transformation(
                            new Vector3f(0f, 0f, 0f),
                            new AxisAngle4f(tick * 0.2f, 0f, 1f, 0f),
                            new Vector3f(pulse, pulse, pulse),
                            new AxisAngle4f(0f, 0f, 1f, 0f)
                    ));
                }

                // Финал: убираем 3D-стол со вспышкой
                if (tick >= spinDuration + 45) {
                    world.spawnParticle(Particle.END_ROD, center.clone().add(0, 0.3, 0), 30, 1.2, 0.4, 1.2, 0.04);
                    for (Entity ent : allEntities) {
                        if (ent.isValid()) ent.remove();
                    }
                    spinning.remove(p.getUniqueId());
                    if (usePedestal) pedestalBusy = false;
                    cancel();
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private ItemStack item(Material mat, String name, List<String> lore, boolean glow) {
        ItemStack is = new ItemStack(mat);
        ItemMeta meta = is.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            if (lore != null) {
                List<String> list = new ArrayList<>();
                for (String s : lore) list.add(color(s));
                meta.setLore(list);
            }
            if (glow) meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            is.setItemMeta(meta);
        }
        return is;
    }

    public static String color(String text) {
        if (text == null) return "";
        Pattern pattern = Pattern.compile("&#([A-Fa-f0-9]{6})");
        Matcher matcher = pattern.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String hex = matcher.group(1);
            StringBuilder rep = new StringBuilder("§x");
            for (char c : hex.toCharArray()) rep.append('§').append(c);
            matcher.appendReplacement(buffer, rep.toString());
        }
        matcher.appendTail(buffer);
        return ChatColor.translateAlternateColorCodes('&', buffer.toString());
    }
}
