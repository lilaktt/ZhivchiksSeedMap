package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.LootProfile;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class IntegrityChecker {
    public enum State {
        UNKNOWN, INTACT, LOOTED, MINE;

        public boolean looted() {
            return this == LOOTED || this == MINE;
        }
    }

    private enum Kind { OPENED_FULL, FOUND_EMPTY, LOOTED_BY_ME, BROKEN_BY_ME }

    private record Verdict(State state, String reason) {}

    private static final class Track {
        long nearSince;
        boolean sawIntact;
        long emptySince;
        int blocksPct = -1;
        int exactPct = -1;
        int chestsTotal;
        int chestsOk;
    }

    static final int CHECK_RADIUS = 96;
    private static final double FRAME_RADIUS = 28;
    private static final double MINE_RADIUS = 16;
    private static final long DWELL_MS = 600;
    private static final long PICKUP_WINDOW_MS = 12_000;
    private static final long PICKUP_GRACE_MS = 2_500;
    private static final long OPEN_WINDOW_MS = 3_000;
    private static final long HIT_WINDOW_MS = 10_000;

    private static final Map<StructureHit, State> RESULTS = new IdentityHashMap<>();
    private static final Map<StructureHit, Track> TRACKS = new IdentityHashMap<>();
    private static final Map<BlockPos, Kind> CONTAINERS = new HashMap<>();
    private static String worldKey = "";
    private static int lastElytra = -1;
    private static long elytraGainAt;
    private static BlockPos openedPos;
    private static long openedAt;
    private static BlockPos frameHitPos;
    private static long frameHitAt;
    private static AbstractContainerMenu watchedMenu;
    private static BlockPos watchedPos;
    private static int watchTicks, initialItems, minItems;
    public static volatile String lastReport = "";

    private IntegrityChecker() {}

    public static State state(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        if (w == null) return State.UNKNOWN;
        String key = Navigator.visitedKey(w.key, dim, h.x, h.z);
        if (ZhivchikSeedMap.config.lootedMine.contains(key)) return State.MINE;
        if (ZhivchikSeedMap.config.looted.contains(key) || SharedVisited.isLooted(w, dim, h.x, h.z)) return State.LOOTED;
        synchronized (RESULTS) {
            return w.key.equals(worldKey) ? RESULTS.getOrDefault(h, State.UNKNOWN) : State.UNKNOWN;
        }
    }

    public static boolean pending(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        if (!ZhivchikSeedMap.config.integrityCheck || h == null) return false;
        LootProfile lp = h.loot;
        if (lp == null) return h.lootQueued;
        return !lp.isEmpty() && state(w, dim, h) == State.UNKNOWN;
    }

    public static String details(StructureHit h) {
        Track t;
        synchronized (RESULTS) {
            t = TRACKS.get(h);
        }
        if (t == null) return "";
        StringBuilder b = new StringBuilder();
        if (t.blocksPct >= 0) b.append(L.t("zsm.integritychecker.1")).append(t.blocksPct).append("%");
        if (t.chestsTotal > 0) {
            if (!b.isEmpty()) b.append(" · ");
            b.append(L.t("zsm.integritychecker.2")).append(t.chestsOk).append("/").append(t.chestsTotal);
        }
        return b.toString();
    }

    public static void forget(StructureHit h) {
        synchronized (RESULTS) {
            RESULTS.remove(h);
            TRACKS.remove(h);
        }
    }

    public static void onBlockBroken(BlockPos pos, BlockState state) {
        if (LootProfile.isContainer(state)) CONTAINERS.put(pos.immutable(), Kind.BROKEN_BY_ME);
    }

    public static void onUseBlock(Level level, BlockPos pos) {
        if (LootProfile.isContainer(level.getBlockState(pos))) {
            openedPos = pos.immutable();
            openedAt = System.currentTimeMillis();
        }
    }

    public static void onAttackEntity(Entity e) {
        if (e instanceof ItemFrame) {
            frameHitPos = e.blockPosition();
            frameHitAt = System.currentTimeMillis();
        }
    }

    private static void record(BlockPos pos, Kind kind) {
        Kind old = CONTAINERS.get(pos);
        if (old == null || old.ordinal() < kind.ordinal()) CONTAINERS.put(pos, kind);
    }

    private static Kind kindNear(BlockPos p) {
        Kind best = CONTAINERS.get(p);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Kind k = CONTAINERS.get(p.relative(d));
            if (k != null && (best == null || k.ordinal() > best.ordinal())) best = k;
        }
        return best;
    }

    private static int countItems(ChestMenu m) {
        int n = 0, slots = m.getRowCount() * 9;
        for (int i = 0; i < slots; i++) n += m.getSlot(i).getItem().getCount();
        return n;
    }

    private static void watchContainer(Minecraft mc, long now) {
        AbstractContainerMenu m = mc.player.containerMenu;
        if (m instanceof ChestMenu cm && m != mc.player.inventoryMenu) {
            if (watchedMenu != m) {
                watchedMenu = null;
                if (openedPos != null && now - openedAt <= OPEN_WINDOW_MS) {
                    watchedMenu = m;
                    watchedPos = openedPos;
                    watchTicks = 0;
                    initialItems = 0;
                    minItems = Integer.MAX_VALUE;
                    openedPos = null;
                }
            }
            if (watchedMenu == m) {
                int n = countItems(cm);
                if (++watchTicks <= 3) initialItems = Math.max(initialItems, n);
                minItems = Math.min(minItems, n);
            }
            return;
        }
        if (watchedMenu != null) {
            if (watchTicks >= 2) {
                Kind k = initialItems == 0 ? Kind.FOUND_EMPTY : minItems < initialItems ? Kind.LOOTED_BY_ME : Kind.OPENED_FULL;
                record(watchedPos, k);
            }
            watchedMenu = null;
            watchedPos = null;
        }
    }

    private static int countElytra(Player p) {
        int n = 0;
//#if MC >= 1.21.5
        for (ItemStack s : p.getInventory().getNonEquipmentItems()) {
//#else
        for (ItemStack s : p.getInventory().items) {
//#endif
            if (s.is(Items.ELYTRA)) n += s.getCount();
        }
        if (p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) n++;
        if (p.getItemBySlot(EquipmentSlot.OFFHAND).is(Items.ELYTRA)) n++;
        return n;
    }

    static void tick(Minecraft mc, SeedWorld w) {
        if (!ZhivchikSeedMap.config.integrityCheck || mc.level == null || mc.player == null) return;
        synchronized (RESULTS) {
            if (!w.key.equals(worldKey)) {
                RESULTS.clear();
                TRACKS.clear();
                CONTAINERS.clear();
                worldKey = w.key;
                lastElytra = -1;
            }
        }
        long now = System.currentTimeMillis();
        int elytra = countElytra(mc.player);
        if (lastElytra >= 0 && elytra > lastElytra) elytraGainAt = now;
        lastElytra = elytra;
        watchContainer(mc, now);

        ResourceKey<Level> dim = mc.level.dimension();
        if (!w.hasDim(dim) || !w.dim(dim).level.equals(dim)) return;
        DimensionGen d = w.dim(dim);
        double px = mc.player.getX(), pz = mc.player.getZ();
        List<StructureHit> near = Navigator.nearbyHits(d, px, pz, CHECK_RADIUS);
        Navigator.Target t = Navigator.target();
        if (t != null && t.hit() != null && t.dim().equals(dim) && t.hit().distSqr(px, pz) <= (double) CHECK_RADIUS * CHECK_RADIUS
                && !near.contains(t.hit())) {
            near.add(t.hit());
        }
        synchronized (RESULTS) {
            for (StructureHit h : TRACKS.keySet()) {
                if (!near.contains(h)) TRACKS.get(h).nearSince = 0;
            }
        }
        for (StructureHit h : near) {
            boolean isTarget = t != null && t.hit() == h;
            if (!h.category.defaultVisible && !isTarget) continue;
            d.requestLoot(h);
            LootProfile lp = h.loot;
            if (lp == null || lp.isEmpty()) continue;
            Track tr;
            synchronized (RESULTS) {
                tr = TRACKS.computeIfAbsent(h, k -> new Track());
            }
            if (tr.nearSince == 0) tr.nearSince = now;
            boolean dwelled = now - tr.nearSince >= DWELL_MS;
            Verdict v = evaluate(mc, lp, tr, dwelled, now);
            if (isTarget) lastReport = h.title() + ": " + details(h) + " -> " + (v == null ? L.t("zsm.integritychecker.3") : v.state() + " " + v.reason());
            if (state(w, dim, h).looted() || v == null) continue;
            if (v.state() == State.INTACT) {
                boolean first;
                synchronized (RESULTS) {
                    first = RESULTS.put(h, State.INTACT) != State.INTACT;
                }
                if (first && isTarget && !lp.elytraFrames().isEmpty()) {
                    Mc.overlay(Component.literal(L.t("zsm.integritychecker.4", h.title())));
                }
            } else {
                onLooted(mc, w, dim, h, v.reason(), isTarget, v.state() == State.MINE);
            }
        }
    }

    private static Verdict evaluate(Minecraft mc, LootProfile lp, Track tr, boolean dwelled, long now) {
        ClientLevel level = mc.level;
        int loaded = 0, present = 0, typed = 0, exact = 0;
        List<BlockPos> solids = lp.solids();
        for (int i = 0; i < solids.size(); i++) {
            BlockPos p = solids.get(i);
            if (!level.isLoaded(p)) continue;
            loaded++;
            BlockState bs = level.getBlockState(p);
            if (!bs.isAir()) present++;
            Block exp = i < lp.solidBlocks().size() ? lp.solidBlocks().get(i) : null;
            if (exp != null) {
                typed++;
                if (bs.is(exp)) exact++;
            }
        }
        tr.blocksPct = loaded > 0 ? present * 100 / loaded : -1;
        tr.exactPct = typed > 0 ? exact * 100 / typed : -1;
        boolean trusted = loaded > 0 && loaded >= Math.min(8, solids.size()) && present * 4 >= loaded;
        boolean griefed = trusted && loaded >= 24 && present * 100 < loaded * 55;

        if (!lp.elytraFrames().isEmpty()) return evaluateShip(mc, lp, tr, dwelled, now);

        int total = lp.containers().size() + lp.markerChests().size(), seen = 0, ok = 0;
        int brokenOthers = 0, brokenMine = 0, lootedMine = 0, foundEmpty = 0;
        double nearestBroken = Double.MAX_VALUE;
        for (int i = 0; i < total; i++) {
            boolean marker = i >= lp.containers().size();
            BlockPos p = marker ? lp.markerChests().get(i - lp.containers().size()) : lp.containers().get(i);
            if (!level.isLoaded(p)) continue;
            seen++;
            boolean exists = LootProfile.isContainer(level.getBlockState(p));
            BlockPos at = p;
            if (!exists && marker && LootProfile.isContainer(level.getBlockState(p.below()))) {
                exists = true;
                at = p.below();
            }
            Kind k = kindNear(at);
            if (!exists) {
                if (k == Kind.BROKEN_BY_ME) brokenMine++;
                else {
                    brokenOthers++;
                    nearestBroken = Math.min(nearestBroken, mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5));
                }
                continue;
            }
            if (k == Kind.LOOTED_BY_ME) lootedMine++;
            else if (k == Kind.FOUND_EMPTY) foundEmpty++;
            else ok++;
        }
        tr.chestsTotal = total;
        tr.chestsOk = ok;
        if (lootedMine + brokenMine > 0) {
            return new Verdict(State.MINE, L.t("zsm.integritychecker.5", (lootedMine + brokenMine), total));
        }
        if (foundEmpty > 0) return new Verdict(State.LOOTED, L.t("zsm.integritychecker.6"));
        if (!trusted || !dwelled) return null;
        if (brokenOthers > 0) {
            if (tr.sawIntact && Math.sqrt(nearestBroken) <= MINE_RADIUS) {
                return new Verdict(State.MINE, L.t("zsm.integritychecker.5", brokenOthers, total));
            }
            return new Verdict(State.LOOTED, L.t("zsm.integritychecker.7", brokenOthers, total));
        }
        if (griefed) return new Verdict(State.LOOTED, L.t("zsm.integritychecker.8", tr.blocksPct));
        if (seen == 0) return null;
        tr.sawIntact = true;
        return new Verdict(State.INTACT, "");
    }

    private static Verdict evaluateShip(Minecraft mc, LootProfile lp, Track tr, boolean dwelled, long now) {
        ClientLevel level = mc.level;
        boolean checked = false;
        for (BlockPos f : lp.elytraFrames()) {
            double dist = Math.sqrt(mc.player.distanceToSqr(f.getX() + 0.5, f.getY() + 0.5, f.getZ() + 0.5));
            if (!level.isLoaded(f) || dist > FRAME_RADIUS) continue;
            if (!dwelled) return null;
            checked = true;
            List<ItemFrame> frames = level.getEntitiesOfClass(ItemFrame.class, new AABB(f).inflate(1.5));
            if (frames.stream().anyMatch(fr -> fr.getItem().is(Items.ELYTRA))) continue;
            boolean hit = frameHitPos != null && now - frameHitAt <= HIT_WINDOW_MS && frameHitPos.distSqr(f) <= 9;
            boolean picked = now - elytraGainAt <= PICKUP_WINDOW_MS && dist <= MINE_RADIUS;
            if (hit || picked) {
                tr.emptySince = 0;
                return new Verdict(State.MINE, L.t("zsm.integritychecker.9"));
            }
            if (dist <= MINE_RADIUS && tr.sawIntact) {
                if (tr.emptySince == 0) tr.emptySince = now;
                if (now - tr.emptySince < PICKUP_GRACE_MS) return null;
                return new Verdict(State.MINE, L.t("zsm.integritychecker.9"));
            }
            return new Verdict(State.LOOTED, frames.isEmpty() ? L.t("zsm.integritychecker.10") : L.t("zsm.integritychecker.11"));
        }
        if (!checked) return null;
        tr.sawIntact = true;
        tr.emptySince = 0;
        return new Verdict(State.INTACT, "");
    }

    private static void onLooted(Minecraft mc, SeedWorld w, ResourceKey<Level> dim, StructureHit h, String reason, boolean isTarget, boolean mine) {
        synchronized (RESULTS) {
            RESULTS.put(h, mine ? State.MINE : State.LOOTED);
        }
        String key = Navigator.visitedKey(w.key, dim, h.x, h.z);
        ZhivchikSeedMap.config.looted.add(key);
        ZhivchikSeedMap.config.visited.add(key);
        if (mine) ZhivchikSeedMap.config.lootedMine.add(key);
        ZhivchikSeedMap.config.save();
        SharedVisited.push(mc, w, dim, h.x, h.z, "looted:" + h.category.id);
        if (mine) {
            LootAlerts.announceMine(w, dim, h, reason);
            Mc.chat(Component.literal(L.t("zsm.integritychecker.12", h.title(), h.x, h.z, reason)));
            if (isTarget && ZhivchikSeedMap.config.autoNext) Navigator.next(mc, true);
            return;
        }
        if (!isTarget) {
            if (mc.player.distanceToSqr(h.x, mc.player.getY(), h.z) <= (double) LootAlerts.ANNOUNCE * LootAlerts.ANNOUNCE) {
                LootAlerts.announce(w, dim, h, null, reason);
            }
            return;
        }
        LootAlerts.announce(w, dim, h, null, reason);
        Mc.chat(Component.literal(L.t("zsm.integritychecker.13", h.title(), h.x, h.z, reason)));
        if (ZhivchikSeedMap.config.autoNext) Navigator.next(mc, true);
    }

    public static void reset() {
        synchronized (RESULTS) {
            RESULTS.clear();
            TRACKS.clear();
            CONTAINERS.clear();
            worldKey = "";
            lastElytra = -1;
            watchedMenu = null;
            openedPos = null;
        }
    }
}
