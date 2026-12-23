package me.drift;

import java.time.LocalDate;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

public class DriftIsles extends JavaPlugin implements Listener {
    static final String WORLD = "driftisles";
    static final int SPACING = 1000, Y = 64;
    World world;
    Life life;

    @Override
    public void onEnable() {
        world = new WorldCreator(WORLD).generator(new ChunkGenerator() {}).createWorld();
        life = new Life(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(life, this);
        // gates always start closed
        ConfigurationSection all = getConfig().getConfigurationSection("islands");
        if (all != null) for (String id : all.getKeys(false)) getConfig().set("islands." + id + ".gates", false);
    }

    @Override
    public void onDisable() { saveConfig(); }

    // ---------- data ----------
    String path(UUID id) { return "islands." + id; }
    boolean has(UUID id) { return getConfig().contains(path(id)); }
    int num(UUID id, String key) { return getConfig().getInt(path(id) + "." + key); }
    void set(UUID id, String key, Object v) { getConfig().set(path(id) + "." + key, v); saveConfig(); }
    void add(UUID id, String key, int n) { set(id, key, num(id, key) + n); }

    Location center(UUID id) {
        return new Location(world, num(id, "index") * SPACING + 0.5, Y + 1, 0.5);
    }

    /** The island a location belongs to, or null. */
    UUID ownerAt(Location l) {
        if (!l.getWorld().equals(world)) return null;
        ConfigurationSection all = getConfig().getConfigurationSection("islands");
        if (all == null) return null;
        int index = (int) Math.round(l.getX() / SPACING);
        for (String id : all.getKeys(false))
            if (all.getInt(id + ".index") == index) return UUID.fromString(id);
        return null;
    }

    // ---------- island creation ----------
    void create(Player p) {
        UUID id = p.getUniqueId();
        if (has(id)) { msg(p, "You already have an island. Use /isle home"); return; }
        int index = getConfig().getInt("next", 1);
        getConfig().set("next", index + 1);
        set(id, "index", index);
        set(id, "name", p.getName());
        set(id, "code", UUID.randomUUID().toString().substring(0, 6));
        set(id, "shells", 500);
        build(index * SPACING);
        life.spawnStaff(center(id));
        p.teleport(center(id));
        life.giveStarter(p);
        life.daily(id);
        msg(p, "Welcome to your island! Talk to Mayor Bramble to get started.");
    }

    @SuppressWarnings("deprecation")
    private void build(int cx) {
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 40) continue;
                block(cx + x, Y - 4, z, Material.STONE);
                if (d > 39) { // invisible wall holding the sea in
                    for (int y = Y - 3; y <= Y; y++) block(cx + x, y, z, Material.BARRIER);
                } else if (d > 30) {
                    block(cx + x, Y - 3, z, Material.SAND);
                    block(cx + x, Y - 2, z, Material.WATER);
                    block(cx + x, Y - 1, z, Material.WATER);
                } else {
                    boolean beach = d > 24;
                    block(cx + x, Y - 3, z, Material.STONE);
                    block(cx + x, Y - 2, z, beach ? Material.SAND : Material.DIRT);
                    block(cx + x, Y - 1, z, beach ? Material.SAND : Material.DIRT);
                    block(cx + x, Y, z, beach ? Material.SAND : Material.GRASS_BLOCK);
                }
            }
        }
        // surface is Y, so players stand at Y + 1
        for (int[] t : new int[][]{{-14, -10}, {-18, 4}, {12, -15}, {17, 8}, {-6, 17}, {9, 18}})
            world.generateTree(new Location(world, cx + t[0], Y + 1, t[1]), TreeType.TREE);
        for (int x = -3; x <= 3; x++)           // airstrip
            for (int z = -23; z <= -17; z++) block(cx + x, Y, z, Material.STONE_BRICKS);
        house(cx, 1);
    }

    /** Stage 1 is a tent; later stages are bigger wooden houses. */
    @SuppressWarnings("deprecation")
    void house(int cx, int stage) {
        int r = 1 + stage;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                boolean wall = Math.abs(x) == r || Math.abs(z) == r;
                block(cx + 8 + x, Y, z, Material.OAK_PLANKS);
                for (int y = 1; y <= 3; y++) {
                    boolean door = x == -r && z == 0 && y < 3;
                    if (wall && !door)
                        block(cx + 8 + x, Y + y, z, stage == 1 ? Material.WHITE_WOOL : Material.OAK_PLANKS);
                }
                block(cx + 8 + x, Y + 4, z, stage == 1 ? Material.WHITE_WOOL : Material.BRICKS);
            }
        }
    }

    void block(int x, int y, int z, Material m) { world.getBlockAt(x, y, z).setType(m); }

    // ---------- travel ----------
    void fly(Player p, UUID dest) {
        life.daily(dest);
        String name = getConfig().getString(path(dest) + ".name");
        p.sendTitle(ChatColor.AQUA + "Now flying...", ChatColor.WHITE + name + "'s island");
        Location l = center(dest).add(0, 0, -20);
        p.teleport(l);
        p.playSound(l, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1, 0.6f);
    }

    static void msg(CommandSender s, String text) {
        s.sendMessage(ChatColor.GREEN + "[Isles] " + ChatColor.WHITE + text);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player)) return true;
        Player p = (Player) s;
        UUID id = p.getUniqueId();
        String sub = a.length > 0 ? a[0].toLowerCase() : "help";
        if (sub.equals("create")) create(p);
        else if (sub.equals("help"))
            msg(p, "/isle create, home, info, craft, donate, gates, fly <code>");
        else if (!has(id)) msg(p, "Make an island first: /isle create");
        else if (sub.equals("home")) fly(p, id);
        else if (sub.equals("info")) life.info(p);
        else if (sub.equals("craft")) life.openCraft(p);
        else if (sub.equals("donate")) life.donate(p);
        else if (sub.equals("gates")) toggleGates(p);
        else if (sub.equals("fly") && a.length > 1) flyByCode(p, a[1]);
        else msg(p, "Unknown command. Try /isle help");
        return true;
    }

    void toggleGates(Player p) {
        boolean open = !getConfig().getBoolean(path(p.getUniqueId()) + ".gates");
        set(p.getUniqueId(), "gates", open);
        msg(p, open ? "Gates open! Your code is " + getConfig().getString(path(p.getUniqueId()) + ".code")
                    : "Gates closed. Visitors are flying home.");
        if (!open)
            for (Player v : world.getPlayers())
                if (!v.equals(p) && p.getUniqueId().equals(ownerAt(v.getLocation()))) sendAway(v);
    }

    void sendAway(Player v) {
        if (has(v.getUniqueId())) fly(v, v.getUniqueId());
        else v.teleport(getServer().getWorlds().get(0).getSpawnLocation());
    }

    private void flyByCode(Player p, String code) {
        ConfigurationSection all = getConfig().getConfigurationSection("islands");
        for (String key : all.getKeys(false)) {
            if (code.equalsIgnoreCase(all.getString(key + ".code")) && all.getBoolean(key + ".gates")) {
                fly(p, UUID.fromString(key));
                return;
            }
        }
        msg(p, "No open island has that code.");
    }

    // ---------- protection ----------
    boolean denied(Player p, Location l) {
        return l.getWorld().equals(world) && !p.getUniqueId().equals(ownerAt(l)) && !p.isOp();
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (denied(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (denied(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (denied(e.getPlayer(), e.getBlockClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (denied(e.getPlayer(), e.getBlockClicked().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !denied(e.getPlayer(), b.getLocation())) return;
        if (b.getState() instanceof org.bukkit.inventory.InventoryHolder
                || e.getAction() == Action.PHYSICAL) e.setCancelled(true);
    }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getLocation().getWorld().equals(world)
                && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (e.getEntity().getWorld().equals(world)) e.blockList().clear();
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!e.getEntity().getWorld().equals(world)) return;
        if (e.getEntity() instanceof Villager) { e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof Player)) return;
        e.setCancelled(true);
        Player p = (Player) e.getEntity();
        UUID at = ownerAt(p.getLocation());
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID && at != null) {
            p.setFallDistance(0);
            p.teleport(center(at));
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity().getWorld().equals(world)) e.setFoodLevel(20);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (has(p.getUniqueId()) && getConfig().getBoolean(path(p.getUniqueId()) + ".gates")) toggleGates(p);
    }

    static long today() { return LocalDate.now().toEpochDay(); }
}
