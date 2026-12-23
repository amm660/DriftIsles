package me.drift;

import java.time.LocalDate;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import static me.drift.DriftIsles.*;

public class Life implements Listener {
    private final DriftIsles main;
    private final Random random = new Random();
    private final Map<String, Integer> prices = new LinkedHashMap<String, Integer>();

    private static final String SHOP = "Tansy's Stall", AIR = "Island Airport",
            CRAFT = "Workbench", HALL = "Town Hall";
    private static final String[][] FISH = { // one row per season
        {"Petal Minnow", "Brook Trout", "Sunny Perch"},
        {"Coral Snapper", "Glass Eel", "Sunny Perch"},
        {"Maple Salmon", "Brook Trout", "Lantern Carp"},
        {"Frost Cod", "Lantern Carp", "Ice Pike"}};
    private static final String[][] BUGS = {
        {"Blossom Butterfly", "Clover Beetle", "Pond Skimmer"},
        {"Ember Cicada", "Jade Stag", "Pond Skimmer"},
        {"Copper Cricket", "Clover Beetle", "Dusk Moth"},
        {"Snow Moth", "Bark Weevil", "Dusk Moth"}};
    private static final String[] FOSSILS = {"Spiral Shellstone", "Giant Fern Print", "Horned Skull",
            "Wing Bone", "Ancient Egg", "Long Tail"};
    private static final String[] NEIGHBOURS = {"Juniper", "Pebble", "Marlow"};
    private static final String[] LINES = {
        "The tide brought in something shiny today.",
        "I tried counting the clouds. I lost at twelve.",
        "Your island is starting to feel like home.",
        "Have you shaken the trees yet today?"};
    private static final int[] LOANS = {0, 3000, 12000, 30000};

    Life(DriftIsles main) {
        this.main = main;
        String[][][] groups = {FISH, BUGS};
        for (String[][] g : groups)
            for (String[] season : g)
                for (String n : season) if (!prices.containsKey(n)) prices.put(n, 100 + n.length() * 20);
        for (String f : FOSSILS) prices.put(f, 600);
        prices.put("Island Apple", 100);
        prices.put("Softwood", 40);
    }

    // ---------- helpers ----------
    private int season() { return ((LocalDate.now().getMonthValue() + 9) % 12) / 3; }

    static ItemStack item(Material m, String name, int amount, String... lore) {
        ItemStack i = new ItemStack(m, amount);
        ItemMeta meta = i.getItemMeta();
        meta.setDisplayName(ChatColor.YELLOW + name);
        meta.setLore(Arrays.asList(lore));
        i.setItemMeta(meta);
        return i;
    }

    private static String name(ItemStack i) {
        if (i == null || !i.hasItemMeta() || !i.getItemMeta().hasDisplayName()) return "";
        return ChatColor.stripColor(i.getItemMeta().getDisplayName());
    }

    private Material icon(String n) {
        if (n.equals("Island Apple")) return Material.APPLE;
        if (n.equals("Softwood")) return Material.STICK;
        if (Arrays.asList(FOSSILS).contains(n)) return Material.BONE;
        for (String[] s : BUGS) if (Arrays.asList(s).contains(n)) return Material.SPIDER_EYE;
        return Material.COD;
    }

    private void give(Player p, ItemStack i) {
        for (ItemStack left : p.getInventory().addItem(i).values())
            p.getWorld().dropItem(p.getLocation(), left);
    }

    private int count(Player p, String n) {
        int total = 0;
        for (ItemStack i : p.getInventory().getContents()) if (name(i).equals(n)) total += i.getAmount();
        return total;
    }

    private void take(Player p, String n, int amount) {
        ItemStack[] all = p.getInventory().getContents();
        for (int s = 0; s < all.length && amount > 0; s++) {
            if (!name(all[s]).equals(n)) continue;
            int used = Math.min(amount, all[s].getAmount());
            amount -= used;
            if (used == all[s].getAmount()) all[s] = null;
            else all[s].setAmount(all[s].getAmount() - used);
        }
        p.getInventory().setContents(all);
    }

    // ---------- NPCs ----------
    private void npc(Location l, String name) {
        l.getChunk().load();
        Villager v = l.getWorld().spawn(l, Villager.class);
        v.setCustomName(ChatColor.GOLD + name);
        v.setCustomNameVisible(true);
        v.setRemoveWhenFarAway(false);
        v.setAI(false);
    }

    void spawnStaff(Location c) {
        npc(c.clone().add(0, 0, -16), "Pilot Wren");
        npc(c.clone().add(-4, 0, 0), "Mayor Bramble");
        npc(c.clone().add(-4, 0, 6), "Shopkeeper Tansy");
    }

    void giveStarter(Player p) {
        give(p, item(Material.FISHING_ROD, "Fishing Rod", 1));
        give(p, item(Material.STICK, "Bug Net", 1, "Right-click grass"));
        give(p, item(Material.IRON_SHOVEL, "Shovel", 1, "Dig up soul sand"));
        give(p, item(Material.IRON_AXE, "Axe", 1, "Right-click logs"));
    }

    // ---------- daily reset ----------
    @SuppressWarnings("deprecation")
    void daily(UUID id) {
        if (main.num(id, "day") == today()) return;
        main.set(id, "day", (int) today());
        main.set(id, "shakes", 0);
        main.set(id, "wood", 0);
        main.set(id, "catches", 0);
        main.set(id, "done", null);
        Location c = main.center(id);
        int placed = 0;
        for (int tries = 0; tries < 100 && placed < 4; tries++) {
            Block b = c.clone().add(random.nextInt(41) - 20, -1, random.nextInt(41) - 20).getBlock();
            if (b.getType() == Material.GRASS_BLOCK && b.getRelative(0, 1, 0).getType() == Material.AIR) {
                b.setType(Material.SOUL_SAND);
                placed++;
            }
        }
    }

    // ---------- gathering ----------
    @EventHandler
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item)) return;
        if (!e.getPlayer().getWorld().equals(main.world)) return;
        String n = FISH[season()][random.nextInt(3)];
        ((Item) e.getCaught()).setItemStack(item(Material.COD, n, 1));
        msg(e.getPlayer(), "You caught a " + n + "!");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND || b == null || e.getAction() != Action.RIGHT_CLICK_BLOCK || !b.getWorld().equals(main.world)) return;
        UUID id = main.ownerAt(b.getLocation());
        if (!p.getUniqueId().equals(id)) return;
        String held = name(p.getInventory().getItemInMainHand());

        if (held.equals("Bug Net") && b.getType() == Material.GRASS_BLOCK) {
            e.setCancelled(true);
            if (main.num(id, "catches") >= 15) { msg(p, "The bugs are hiding until tomorrow."); return; }
            if (random.nextInt(4) != 0) { msg(p, "Swish... nothing."); return; }
            String n = BUGS[season()][random.nextInt(3)];
            main.add(id, "catches", 1);
            give(p, item(Material.SPIDER_EYE, n, 1));
            msg(p, "You netted a " + n + "!");
        } else if (b.getType() == Material.OAK_LOG && held.equals("Axe")) {
            e.setCancelled(true);
            if (main.num(id, "wood") >= 20) { msg(p, "Let the trees rest until tomorrow."); return; }
            main.add(id, "wood", 2);
            give(p, item(Material.STICK, "Softwood", 2));
        } else if (b.getType() == Material.OAK_LOG && p.getInventory().getItemInMainHand().getType() == Material.AIR) {
            if (main.num(id, "shakes") >= 6) { msg(p, "No more apples today."); return; }
            main.add(id, "shakes", 1);
            give(p, item(Material.APPLE, "Island Apple", 1));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDig(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!b.getWorld().equals(main.world) || b.getType() != Material.SOUL_SAND) return;
        if (!name(e.getPlayer().getInventory().getItemInMainHand()).equals("Shovel")) return;
        e.setCancelled(true);
        b.setType(Material.GRASS_BLOCK);
        String n = FOSSILS[random.nextInt(FOSSILS.length)];
        give(e.getPlayer(), item(Material.BONE, n, 1));
        msg(e.getPlayer(), "You dug up a " + n + "!");
    }

    // our special items should not be eaten or placed
    @EventHandler
    public void onEat(PlayerItemConsumeEvent e) {
        if (prices.containsKey(name(e.getItem()))) e.setCancelled(true);
    }

    // ---------- museum, info ----------
    void donate(Player p) {
        String n = name(p.getInventory().getItemInMainHand());
        UUID id = p.getUniqueId();
        List<String> museum = main.getConfig().getStringList(main.path(id) + ".museum");
        if (!prices.containsKey(n) || n.equals("Softwood") || n.equals("Island Apple")) {
            msg(p, "Hold a fish, bug or fossil to donate."); return;
        }
        if (museum.contains(n)) { msg(p, "The museum already has that."); return; }
        take(p, n, 1);
        museum.add(n);
        main.set(id, "museum", museum);
        main.add(id, "stamps", 100);
        msg(p, n + " donated! +100 stamps. Collection: " + museum.size() + "/" + (prices.size() - 2));
        int friends = main.num(id, "neighbours");
        if (friends < NEIGHBOURS.length && museum.size() >= (friends + 1) * 3) {
            npc(main.center(id).add(-12 + friends * 5, 0, 12), NEIGHBOURS[friends]);
            main.set(id, "neighbours", friends + 1);
            msg(p, NEIGHBOURS[friends] + " has moved to your island!");
        }
    }

    void info(Player p) {
        UUID id = p.getUniqueId();
        msg(p, "Shells: " + main.num(id, "shells") + " | Stamps: " + main.num(id, "stamps")
                + " | Loan: " + main.num(id, "loan")
                + " | Museum: " + main.getConfig().getStringList(main.path(id) + ".museum").size()
                + " | Code: " + main.getConfig().getString(main.path(id) + ".code"));
    }

    // ---------- menus ----------
    private void openShop(Player p) {
        Inventory inv = Bukkit.createInventory(null, 9, SHOP);
        inv.setItem(0, item(Material.EMERALD, "Sell everything", 1, "Sells all your finds"));
        inv.setItem(3, item(Material.POPPY, "Rose", 4, "200 shells"));
        inv.setItem(4, item(Material.DANDELION, "Dandelion", 4, "160 shells"));
        inv.setItem(5, item(Material.OAK_SAPLING, "Tree Sapling", 1, "300 shells"));
        inv.setItem(6, item(Material.RED_CARPET, "Rug", 4, "400 shells"));
        inv.setItem(7, item(Material.PAINTING, "Painting", 1, "500 shells"));
        inv.setItem(8, item(Material.JUKEBOX, "Record Player", 1, "2000 shells"));
        p.openInventory(inv);
    }

    void openCraft(Player p) {
        Inventory inv = Bukkit.createInventory(null, 9, CRAFT);
        inv.setItem(0, item(Material.OAK_SLAB, "Garden Bench", 2, "6 Softwood"));
        inv.setItem(1, item(Material.OAK_FENCE, "Picket Fence", 6, "8 Softwood"));
        inv.setItem(2, item(Material.TORCH, "Path Lantern", 4, "4 Softwood"));
        inv.setItem(3, item(Material.FLOWER_POT, "Flower Pot", 2, "5 Softwood"));
        inv.setItem(4, item(Material.BOOKSHELF, "Reading Shelf", 1, "12 Softwood"));
        inv.setItem(5, item(Material.RED_BED, "Cozy Bed", 1, "20 Softwood"));
        p.openInventory(inv);
    }

    private void openAirport(Player p) {
        Inventory inv = Bukkit.createInventory(null, 27, AIR);
        inv.setItem(0, item(Material.IRON_BARS, "Open or close my gates", 1));
        inv.setItem(1, item(Material.OAK_DOOR, "Fly home", 1));
        int slot = 9;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (slot < 27 && !other.equals(p)
                    && main.getConfig().getBoolean(main.path(other.getUniqueId()) + ".gates"))
                inv.setItem(slot++, item(Material.PAPER, other.getName(), 1, "Click to visit"));
        }
        p.openInventory(inv);
    }

    private void openHall(Player p) {
        Inventory inv = Bukkit.createInventory(null, 9, HALL);
        inv.setItem(2, item(Material.BRICKS, "Upgrade house", 1, "Takes out a new loan"));
        inv.setItem(4, item(Material.GOLD_INGOT, "Pay loan", 1, "Pays as much as you can"));
        inv.setItem(6, item(Material.NAME_TAG, "Trade 500 stamps", 1, "For 1500 shells"));
        p.openInventory(inv);
    }

    @EventHandler
    public void onNpc(PlayerInteractEntityEvent e) {
        Entity v = e.getRightClicked();
        if (!(v instanceof Villager) || !v.getWorld().equals(main.world)) return;
        e.setCancelled(true); // no vanilla trading
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        String who = ChatColor.stripColor(((Villager) v).getCustomName());
        if (who == null) return;
        if (who.equals("Pilot Wren")) { openAirport(p); return; }
        UUID id = p.getUniqueId();
        if (!id.equals(main.ownerAt(v.getLocation()))) { msg(p, who + ": Enjoy your visit!"); return; }
        if (who.equals("Mayor Bramble")) openHall(p);
        else if (who.equals("Shopkeeper Tansy")) openShop(p);
        else neighbour(p, who);
    }

    private void neighbour(Player p, String who) {
        UUID id = p.getUniqueId();
        List<String> done = main.getConfig().getStringList(main.path(id) + ".done");
        if (done.contains(who)) { msg(p, who + ": " + LINES[random.nextInt(LINES.length)]); return; }
        // same request all day for each neighbour
        String[] wants = {"Island Apple", "Softwood", FISH[season()][0], BUGS[season()][0]};
        String want = wants[(int) Math.abs((who.hashCode() + today()) % wants.length)];
        if (count(p, want) == 0) { msg(p, who + ": Could you bring me a " + want + "?"); return; }
        take(p, want, 1);
        done.add(who);
        main.set(id, "done", done);
        main.add(id, "friend." + who, 1);
        int reward = 300 + 50 * main.num(id, "friend." + who);
        main.add(id, "shells", reward);
        main.add(id, "stamps", 50);
        msg(p, who + ": Thank you! Here's " + reward + " shells.");
    }

    @EventHandler
    public void onMenu(InventoryClickEvent e) {
        String title = e.getView().getTitle();
        if (!Arrays.asList(SHOP, AIR, CRAFT, HALL).contains(title)) return;
        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
        Player p = (Player) e.getWhoClicked();
        UUID id = p.getUniqueId();
        ItemStack clicked = e.getCurrentItem();
        String n = name(clicked);
        if (n.isEmpty() || !main.has(id)) return;
        String cost = clicked.getItemMeta().hasLore() ? clicked.getItemMeta().getLore().get(0) : "";

        if (title.equals(AIR)) {
            p.closeInventory();
            if (n.startsWith("Open")) main.toggleGates(p);
            else if (n.equals("Fly home")) main.fly(p, id);
            else {
                Player host = Bukkit.getPlayerExact(n);
                if (host != null && main.getConfig().getBoolean(main.path(host.getUniqueId()) + ".gates"))
                    main.fly(p, host.getUniqueId());
            }
        } else if (title.equals(CRAFT)) {
            int need = Integer.parseInt(cost.split(" ")[0]);
            if (count(p, "Softwood") < need) { msg(p, "You need " + need + " Softwood."); return; }
            take(p, "Softwood", need);
            give(p, new ItemStack(clicked.getType(), clicked.getAmount()));
        } else if (title.equals(SHOP)) {
            if (n.equals("Sell everything")) sell(p);
            else {
                int price = Integer.parseInt(cost.split(" ")[0]);
                if (main.num(id, "shells") < price) { msg(p, "Not enough shells."); return; }
                main.add(id, "shells", -price);
                give(p, new ItemStack(clicked.getType(), clicked.getAmount()));
            }
        } else if (n.equals("Upgrade house")) {
            int stage = Math.max(1, main.num(id, "stage"));
            if (main.num(id, "loan") > 0) { msg(p, "Pay off your current loan first."); return; }
            if (stage >= LOANS.length) { msg(p, "Your house is fully upgraded!"); return; }
            if (!id.equals(main.ownerAt(p.getLocation()))) return;
            main.set(id, "stage", stage + 1);
            main.set(id, "loan", LOANS[stage]);
            main.house(main.num(id, "index") * SPACING, stage + 1);
            msg(p, "House upgraded! You owe " + LOANS[stage] + " shells.");
        } else if (n.equals("Pay loan")) {
            int pay = Math.min(main.num(id, "loan"), main.num(id, "shells"));
            main.add(id, "loan", -pay);
            main.add(id, "shells", -pay);
            msg(p, "Paid " + pay + ". Still owed: " + main.num(id, "loan"));
        } else if (n.equals("Trade 500 stamps")) {
            if (main.num(id, "stamps") < 500) { msg(p, "You need 500 stamps."); return; }
            main.add(id, "stamps", -500);
            main.add(id, "shells", 1500);
        }
    }

    private void sell(Player p) {
        int total = 0;
        for (Map.Entry<String, Integer> entry : prices.entrySet()) {
            int c = count(p, entry.getKey());
            if (c == 0) continue;
            take(p, entry.getKey(), c);
            total += c * entry.getValue();
        }
        main.add(p.getUniqueId(), "shells", total);
        msg(p, "Sold for " + total + " shells.");
    }
}
