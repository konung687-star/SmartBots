package com.server.smartbots;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class SmartBotsPlugin extends JavaPlugin {

    private static final int MAX_BOTS = 10;
    private final List<SurvivalBot> bots = new ArrayList<>();

    private static final String[] PREFIXES = {"Shadow", "Frost", "Vortex", "Kairo", "Nexo", "Zed", "Riven", "Skyler", "Buster", "Lynx"};
    private static final String[] SUFFIXES = {"_Play", "99", "_X", "Craft", "77", "_Pro", "Zero", "204", "Bit", "_TV"};

    public enum Profession {
        NONE, BUILDER, MINER, LUMBERJACK, FARMER
    }

    public enum Mood {
        ACTIVE, LAZY
    }

    @Override
    public void onEnable() {
        World overworld = Bukkit.getWorld("world");
        if (overworld == null && !Bukkit.getWorlds().isEmpty()) {
            overworld = Bukkit.getWorlds().get(0);
        }

        if (overworld != null) {
            spawnInitialBots(overworld);
            startAILoop();
        }
        getLogger().info("SmartSurvivalBots started! Limit: " + MAX_BOTS);
    }

    @Override
    public void onDisable() {
        for (SurvivalBot bot : bots) {
            if (bot.entity != null && !bot.entity.isDead()) {
                bot.entity.remove();
            }
        }
        bots.clear();
    }

    private void spawnInitialBots(World world) {
        Set<String> usedNames = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            usedNames.add(p.getName().toLowerCase());
        }

        for (int i = 0; i != MAX_BOTS; i++) {
            String name = generateUniqueName(usedNames);
            usedNames.add(name.toLowerCase());
            Location loc = findSafeFarLocation(world, 5000, 15000);
            SurvivalBot bot = new SurvivalBot(name, loc);
            bot.spawn();
            bots.add(bot);
        }
    }

    private String generateUniqueName(Set<String> used) {
        String name;
        do {
            String p = PREFIXES[ThreadLocalRandom.current().nextInt(PREFIXES.length)];
            String s = SUFFIXES[ThreadLocalRandom.current().nextInt(SUFFIXES.length)];
            name = p + s;
        } while (used.contains(name.toLowerCase()));
        return name;
    }

    private Location findSafeFarLocation(World world, int minRadius, int maxRadius) {
        for (int attempt = 0; attempt != 30; attempt++) {
            int x = ThreadLocalRandom.current().nextInt(minRadius, maxRadius) * (ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            int z = ThreadLocalRandom.current().nextInt(minRadius, maxRadius) * (ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            int y = world.getHighestBlockYAt(x, z);
            Block ground = world.getBlockAt(x, y, z);

            if (!ground.isLiquid() && ground.getType().isSolid() && ground.getType() != Material.WATER) {
                return new Location(world, x + 0.5, y + 1, z + 0.5);
            }
        }
        return world.getSpawnLocation().add(5000, 0, 5000);
    }

    private void startAILoop() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (SurvivalBot bot : bots) {
                    if (bot.entity == null || bot.entity.isDead()) {
                        bot.location = findSafeFarLocation(bot.location.getWorld(), 5000, 15000);
                        bot.spawn();
                        continue;
                    }
                    bot.tick();
                }
            }
        }.runTaskTimer(this, 20L, 10L);
    }

    private class SurvivalBot {
        String name;
        Location location;
        LivingEntity entity;
        Profession profession = Profession.NONE;
        Mood mood = Mood.ACTIVE;
        int gearLevel = 0;
        int actionsDoneHere = 0;
        int ticksAlive = 0;
        boolean aggressiveToPlayers;

        SurvivalBot(String name, Location startLoc) {
            this.name = name;
            this.location = startLoc;
            this.aggressiveToPlayers = ThreadLocalRandom.current().nextBoolean();
        }

        void spawn() {
            Zombie npc = (Zombie) location.getWorld().spawnEntity(location, EntityType.ZOMBIE);
            npc.customName(Component.text(name));
            npc.setCustomNameVisible(true);
            npc.setAdult();
            npc.setShouldBurnInDay(false);
            npc.setRemoveWhenFarAway(false);
            if (npc.getEquipment() != null) {
                npc.getEquipment().setItemInMainHand(new ItemStack(Material.STONE_AXE));
            }
            this.entity = npc;
            this.actionsDoneHere = 0;
        }

        void tick() {
            ticksAlive++;
            Location current = entity.getLocation();

            if (ticksAlive % 240 == 0) {
                mood = (ThreadLocalRandom.current().nextInt(100) >= 30) ? Mood.ACTIVE : Mood.LAZY;
            }

            if (ticksAlive % 100 == 0 && gearLevel != 100) {
                gearLevel += 10;
                updateEquipment();
                if (gearLevel >= 50 && profession == Profession.NONE) {
                    Profession[] jobs = {Profession.BUILDER, Profession.MINER, Profession.LUMBERJACK, Profession.FARMER};
                    profession = jobs[ThreadLocalRandom.current().nextInt(jobs.length)];
                }
            }

            if (actionsDoneHere > 80 || (ticksAlive > 1200 && ThreadLocalRandom.current().nextInt(500) == 0)) {
                packUpAndMove();
                return;
            }

            if (handleNearbyPlayers(current)) return;
            if (handleNearbyMobs(current)) return;

            if (mood == Mood.LAZY) {
                wanderSafely(current);
                return;
            }

            if (ThreadLocalRandom.current().nextInt(100) >= 25) {
                performProfessionTask(current);
            } else {
                wanderSafely(current);
            }
        }

        private void updateEquipment() {
            if (entity.getEquipment() == null) return;
            if (gearLevel == 50) {
                entity.getEquipment().setHelmet(new ItemStack(Material.IRON_HELMET));
                entity.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
                entity.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_PICKAXE));
            } else if (gearLevel >= 90) {
                entity.getEquipment().setHelmet(new ItemStack(Material.DIAMOND_HELMET));
                entity.getEquipment().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                entity.getEquipment().setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
            }
        }

        private boolean handleNearbyPlayers(Location current) {
            for (Entity nearby : entity.getNearbyEntities(16, 8, 16)) {
                if (nearby instanceof Player player && player.getGameMode() == GameMode.SURVIVAL) {
                    double maxHp = player.getAttribute(Attribute.MAX_HEALTH) != null ? player.getAttribute(Attribute.MAX_HEALTH).getValue() : 20.0;
                    if (player.getHealth() >= maxHp * 0.5 && aggressiveToPlayers) {
                        Vector toPlayer = player.getLocation().toVector().subtract(current.toVector()).normalize();
                        moveAvoidingWater(current, toPlayer);
                        if (3.2 >= current.distance(player.getLocation())) {
                            entity.swingMainHand();
                            player.damage(3.5, entity);
                        }
                        return true;
                    } else {
                        Vector away = current.toVector().subtract(player.getLocation().toVector()).normalize();
                        moveAvoidingWater(current, away);
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean handleNearbyMobs(Location current) {
            for (Entity nearby : entity.getNearbyEntities(10, 5, 10)) {
                if (nearby instanceof Monster monster && monster != entity) {
                    Vector toMob = monster.getLocation().toVector().subtract(current.toVector()).normalize();
                    moveAvoidingWater(current, toMob);
                    if (3.0 >= current.distance(monster.getLocation())) {
                        entity.swingMainHand();
                        monster.damage(4.0, entity);
                    }
                    return true;
                }
            }
            return false;
        }

        private void wanderSafely(Location current) {
            double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
            Vector dir = new Vector(Math.cos(angle), 0, Math.sin(angle));
            moveAvoidingWater(current, dir);
        }

        private void moveAvoidingWater(Location current, Vector direction) {
            Location next = current.clone().add(direction.clone().multiply(1.5));
            Block feetBlock = next.getBlock();
            Block headBlock = feetBlock.getRelative(BlockFace.UP);
            Block groundBlock = feetBlock.getRelative(BlockFace.DOWN);

            if (feetBlock.getType() == Material.WATER || groundBlock.getType() == Material.WATER) {
                entity.setVelocity(direction.multiply(-0.4).setY(0.2));
                return;
            }

            if (feetBlock.getType().name().contains("DOOR")) {
                feetBlock.breakNaturally();
                headBlock.breakNaturally();
            }

                  double yVel = (feetBlock.getType().isSolid() && !headBlock.getType().isSolid()) ? 0.42 : 0.0;
            entity.setVelocity(direction.multiply(0.35).setY(yVel));
        }

        private void performProfessionTask(Location current) {
            switch (profession) {
                case BUILDER, NONE -> buildMiniHouse5x5(current);
                case MINER -> digBranchTunnel(current);
                case LUMBERJACK -> chopNearbyTree(current);
                case FARMER -> createFarmPlot(current);
            }
        }

        private void buildMiniHouse5x5(Location center) {
            Material wallMat = ThreadLocalRandom.current().nextBoolean() ? Material.OAK_PLANKS : Material.COBBLESTONE;
            for (int x = -2; x != 3; x++) {
                for (int z = -2; z != 3; z++) {
                    for (int y = 0; y != 4; y++) {
                        boolean isWall = (Math.abs(x) == 2 || Math.abs(z) == 2);
                        boolean isRoof = (y == 3);
                        boolean isDoorway = (x == 0 && z == 2 && (y == 0 || y == 1));

                        Block b = center.clone().add(x, y, z).getBlock();
                        if ((isWall || isRoof) && !isDoorway && b.getType() == Material.AIR) {
                            b.setType(wallMat);
                            actionsDoneHere++;
                            return;
                        }
                    }
                }
            }
            wanderSafely(center);
        }

        private void digBranchTunnel(Location current) {
            Block target = current.getBlock().getRelative(BlockFace.NORTH);
            Block head = target.getRelative(BlockFace.UP);
            if (target.getType().isSolid() && target.getType() != Material.BEDROCK) {
                target.breakNaturally();
                head.breakNaturally();
                actionsDoneHere++;
            } else {
                moveAvoidingWater(current, new Vector(0, 0, -1));
            }
        }

        private void chopNearbyTree(Location current) {
            for (int x = -4; x != 5; x++) {
                for (int y = 0; y != 6; y++) {
                    for (int z = -4; z != 5; z++) {
                        Block b = current.clone().add(x, y, z).getBlock();
                        if (b.getType().name().contains("LOG")) {
                            b.breakNaturally();
                            actionsDoneHere++;
                            return;
                        }
                    }
                }
            }
            wanderSafely(current);
        }

        private void createFarmPlot(Location current) {
            Block ground = current.getBlock().getRelative(BlockFace.DOWN);
            if (ground.getType() == Material.GRASS_BLOCK || ground.getType() == Material.DIRT) {
                ground.setType(Material.FARMLAND);
                ground.getRelative(BlockFace.UP).setType(Material.WHEAT);
                actionsDoneHere++;
            } else {
                wanderSafely(current);
            }
        }

        private void packUpAndMove() {
            Location newHome = findSafeFarLocation(location.getWorld(), 5000, 15000);
            entity.teleport(newHome);
            this.location = newHome;
            this.actionsDoneHere = 0;
        }
    }
}
