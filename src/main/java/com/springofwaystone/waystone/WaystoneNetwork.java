package com.springofwaystone.waystone;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * World SavedData that stores all waystone-relay node connections.
 * Each waystone has its own tree of connected relay nodes with distance/depth constraints.
 */
public class WaystoneNetwork extends SavedData {
    private static final String DATA_NAME = "waystone_network";

    private final Map<Long, NetworkData> networks = new HashMap<>();
    private transient final Map<Long, AuraCache> auraCache = new ConcurrentHashMap<>();

    public record Vec2d(double x, double z) {
        public double distSqr(Vec2d other) {
            double dx = x - other.x;
            double dz = z - other.z;
            return dx * dx + dz * dz;
        }
        public Vec2d add(Vec2d o) { return new Vec2d(x + o.x, z + o.z); }
        public Vec2d scale(double s) { return new Vec2d(x * s, z * s); }
        public static Vec2d from(BlockPos pos) { return new Vec2d(pos.getX() + 0.5, pos.getZ() + 0.5); }
    }

    public record Circle(Vec2d center, double radius) {
        public boolean contains(Vec2d p) {
            return center.distSqr(p) <= radius * radius + 1e-9;
        }
    }

    public record AuraCache(Circle circle, int directRelayCount) {
        public AuraCache { } // canonical constructor needed for record visibility
    }

    // ---- Serialization ----

    public static WaystoneNetwork get(Level level) {
        if (!(level instanceof ServerLevel serverLevel)) {
            throw new IllegalStateException("WaystoneNetwork is server-only");
        }
        var factory = new Factory<>(WaystoneNetwork::new, WaystoneNetwork::load, null);
        return serverLevel.getDataStorage().computeIfAbsent(factory, DATA_NAME);
    }

    private static WaystoneNetwork load(CompoundTag tag, HolderLookup.Provider registries) {
        WaystoneNetwork network = new WaystoneNetwork();
        ListTag networksTag = tag.getList("Networks", Tag.TAG_COMPOUND);
        for (int i = 0; i < networksTag.size(); i++) {
            CompoundTag netTag = networksTag.getCompound(i);
            NetworkData nd = NetworkData.load(netTag);
            network.networks.put(nd.waystone, nd);
        }
        return network;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag networksTag = new ListTag();
        for (NetworkData nd : networks.values()) {
            networksTag.add(nd.save());
        }
        tag.put("Networks", networksTag);
        return tag;
    }

    // ---- Network Data ----

    static class NetworkData {
        long waystone;
        final Map<Long, List<Long>> adjacency = new HashMap<>();  // node -> children
        final Map<Long, Long> parent = new HashMap<>();            // node -> parent
        final Map<Long, Integer> depths = new HashMap<>();          // node -> depth from waystone
        final Map<Long, Direction> directions = new HashMap<>();    // node -> direction from parent

        NetworkData(long waystone) {
            this.waystone = waystone;
            this.adjacency.put(waystone, new ArrayList<>());
            this.depths.put(waystone, 0);
        }

        int getDepthInDirection(long nodePos) {
            if (nodePos == waystone) return 0;
            int count = 0;
            long current = nodePos;
            Direction dir = directions.get(current);
            while (current != waystone && directions.get(current) == dir) {
                count++;
                Long p = parent.get(current);
                if (p == null) break;
                current = p;
            }
            return count;
        }

        Set<Long> allNodes() {
            Set<Long> nodes = new HashSet<>();
            collectNodes(waystone, nodes);
            return nodes;
        }

        private void collectNodes(long node, Set<Long> nodes) {
            nodes.add(node);
            for (long child : adjacency.getOrDefault(node, Collections.emptyList())) {
                collectNodes(child, nodes);
            }
        }

        void removeNode(long pos, WaystoneNetwork network) {
            // Remove all descendants
            List<Long> children = new ArrayList<>(adjacency.getOrDefault(pos, Collections.emptyList()));
            for (long child : children) {
                removeNode(child, network);
            }
            // Remove from parent
            Long p = parent.remove(pos);
            if (p != null) {
                adjacency.get(p).remove(pos);
            }
            adjacency.remove(pos);
            depths.remove(pos);
            directions.remove(pos);
            network.auraCache.remove(waystone);
        }

        static NetworkData load(CompoundTag tag) {
            long ws = tag.getLong("Waystone");
            NetworkData nd = new NetworkData(ws);

            ListTag adjTag = tag.getList("Adjacency", Tag.TAG_COMPOUND);
            for (int i = 0; i < adjTag.size(); i++) {
                CompoundTag entry = adjTag.getCompound(i);
                long from = entry.getLong("From");
                long to = entry.getLong("To");
                nd.adjacency.computeIfAbsent(from, k -> new ArrayList<>()).add(to);
                nd.parent.put(to, from);
            }

            ListTag depthTag = tag.getList("Depths", Tag.TAG_COMPOUND);
            for (int i = 0; i < depthTag.size(); i++) {
                CompoundTag entry = depthTag.getCompound(i);
                nd.depths.put(entry.getLong("Node"), entry.getInt("Depth"));
            }

            ListTag dirTag = tag.getList("Directions", Tag.TAG_COMPOUND);
            for (int i = 0; i < dirTag.size(); i++) {
                CompoundTag entry = dirTag.getCompound(i);
                nd.directions.put(entry.getLong("Node"), Direction.byName(entry.getString("Dir")));
            }

            return nd;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Waystone", waystone);

            ListTag adjTag = new ListTag();
            for (var entry : adjacency.entrySet()) {
                for (long child : entry.getValue()) {
                    CompoundTag e = new CompoundTag();
                    e.putLong("From", entry.getKey());
                    e.putLong("To", child);
                    adjTag.add(e);
                }
            }
            tag.put("Adjacency", adjTag);

            ListTag depthTag = new ListTag();
            for (var entry : depths.entrySet()) {
                CompoundTag e = new CompoundTag();
                e.putLong("Node", entry.getKey());
                e.putInt("Depth", entry.getValue());
                depthTag.add(e);
            }
            tag.put("Depths", depthTag);

            ListTag dirTag = new ListTag();
            for (var entry : directions.entrySet()) {
                CompoundTag e = new CompoundTag();
                e.putLong("Node", entry.getKey());
                e.putString("Dir", entry.getValue().getSerializedName());
                dirTag.add(e);
            }
            tag.put("Directions", dirTag);

            return tag;
        }
    }

    // ---- Public API ----

    /**
     * Try to add a connection from a waystone to a relay node.
     * @return null if success, error message string if failed
     */
    public String addWaystoneToRelay(BlockPos waystone, BlockPos relay, ServerLevel level) {
        NetworkData nd = networks.computeIfAbsent(waystone.asLong(), NetworkData::new);

        if (nd.allNodes().contains(relay.asLong())) {
            return "This relay node is already connected to this waystone.";
        }

        double dist = Math.sqrt(waystone.distSqr(relay));
        if (dist > 16) {
            return "Too far! Max distance from waystone is 16 blocks (current: " + String.format("%.1f", dist) + ").";
        }

        // Check that this relay isn't already in another network
        for (Map.Entry<Long, NetworkData> entry : networks.entrySet()) {
            if (entry.getKey() != waystone.asLong() && entry.getValue().allNodes().contains(relay.asLong())) {
                return "This relay node is already connected to another waystone.";
            }
        }

        Direction dir = getDirection(waystone, relay);
        nd.adjacency.computeIfAbsent(waystone.asLong(), k -> new ArrayList<>()).add(relay.asLong());
        nd.parent.put(relay.asLong(), waystone.asLong());
        nd.adjacency.computeIfAbsent(relay.asLong(), k -> new ArrayList<>());
        nd.depths.put(relay.asLong(), 1);
        nd.directions.put(relay.asLong(), dir);

        auraCache.remove(waystone.asLong());
        setDirty();
        return null; // success
    }

    /**
     * Try to connect two relay nodes.
     * @return null if success, error message string if failed
     */
    public String addRelayToRelay(BlockPos source, BlockPos target, ServerLevel level) {
        // Find which network the source belongs to
        long waystoneKey = findWaystoneKey(source);
        if (waystoneKey == -1) {
            return "Source relay is not connected to any waystone.";
        }
        NetworkData nd = networks.get(waystoneKey);
        if (nd == null) return "Network not found.";

        // Check source depth
        int sourceDepth = nd.depths.getOrDefault(source.asLong(), -1);
        if (sourceDepth < 0) return "Source relay is not in this network.";

        // Check max depth
        if (sourceDepth >= 3) {
            return "Max depth reached! Cannot extend beyond depth 3 from waystone.";
        }

        // Check distance
        double dist = Math.sqrt(source.distSqr(target));
        if (dist > 8) {
            return "Too far! Max distance between relays is 8 blocks (current: " + String.format("%.1f", dist) + ").";
        }

        // Check if target is already connected
        for (NetworkData other : networks.values()) {
            if (other.allNodes().contains(target.asLong())) {
                return "This relay node is already connected to a network.";
            }
        }

        // Check direction consistency
        Direction parentDir = nd.directions.get(source.asLong());
        Direction newDir = getDirection(source, target);
        if (parentDir != null && newDir != parentDir && source.asLong() != waystoneKey) {
            return "Direction mismatch! Must extend in the same direction (" + parentDir.getSerializedName() + ").";
        }

        // Add connection
        nd.adjacency.computeIfAbsent(source.asLong(), k -> new ArrayList<>()).add(target.asLong());
        nd.parent.put(target.asLong(), source.asLong());
        nd.adjacency.computeIfAbsent(target.asLong(), k -> new ArrayList<>());
        nd.depths.put(target.asLong(), sourceDepth + 1);
        nd.directions.put(target.asLong(), newDir);

        auraCache.remove(waystoneKey);
        setDirty();
        return null; // success
    }

    /**
     * Remove a node (waystone or relay) and all its descendants.
     */
    public void removeNode(BlockPos pos) {
        long key = pos.asLong();

        // Check if it's a waystone
        if (networks.containsKey(key)) {
            networks.remove(key);
            auraCache.remove(key);
            setDirty();
            return;
        }

        // Check if it's a relay in any network
        long ws = findWaystoneKey(pos);
        if (ws != -1) {
            NetworkData nd = networks.get(ws);
            if (nd != null) {
                nd.removeNode(key, this);
            }
            auraCache.remove(ws);
            setDirty();
        }
    }

    /**
     * Check if a block is a waystone in any network.
     */
    public boolean isWaystone(BlockPos pos) {
        return networks.containsKey(pos.asLong());
    }

    /**
     * Check if a block is any kind of network node.
     */
    public boolean isNetworkNode(BlockPos pos) {
        if (isWaystone(pos)) return true;
        return findWaystoneKey(pos) != -1;
    }

    // ---- Aura Calculation ----

    /**
     * Get the aura data (circle + direct relay count) for a waystone's network.
     */
    public AuraCache getAura(BlockPos waystone) {
        long key = waystone.asLong();
        return auraCache.computeIfAbsent(key, k -> {
            NetworkData nd = networks.get(k);
            if (nd == null) return new AuraCache(new Circle(Vec2d.from(waystone), 0), 0);

            Set<Long> allNodes = nd.allNodes();
            List<Vec2d> points = new ArrayList<>();
            for (long node : allNodes) {
                points.add(Vec2d.from(BlockPos.of(node)));
            }

            Circle circle = minimumEnclosingCircle(points);

            // Count direct relay connections (depth 1 from waystone)
            int directCount = 0;
            for (long node : nd.depths.keySet()) {
                if (nd.depths.get(node) == 1) directCount++;
            }

            return new AuraCache(circle, directCount);
        });
    }

    // ---- Internal helpers ----

    private long findWaystoneKey(BlockPos nodePos) {
        long key = nodePos.asLong();
        for (Map.Entry<Long, NetworkData> entry : networks.entrySet()) {
            if (entry.getValue().allNodes().contains(key)) {
                return entry.getKey();
            }
        }
        return -1;
    }

    /** Get the waystone that a relay node belongs to, or null. */
    public BlockPos findWaystoneForNode(BlockPos nodePos) {
        long wsKey = findWaystoneKey(nodePos);
        return wsKey != -1 ? BlockPos.of(wsKey) : null;
    }

    static Direction getDirection(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        } else {
            return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
        }
    }

    // ---- Minimum Enclosing Circle (Welzl's Algorithm) ----

    public static Circle minimumEnclosingCircle(List<Vec2d> points) {
        if (points.isEmpty()) return new Circle(new Vec2d(0, 0), 0);
        if (points.size() == 1) return new Circle(points.get(0), 0);

        List<Vec2d> shuffled = new ArrayList<>(points);
        Collections.shuffle(shuffled);
        return welzl(shuffled, new ArrayList<>(), 0);
    }

    private static Circle welzl(List<Vec2d> pts, List<Vec2d> boundary, int i) {
        if (i == pts.size() || boundary.size() == 3) {
            return makeCircleFromBoundary(boundary);
        }
        Circle c = welzl(pts, boundary, i + 1);
        if (!c.contains(pts.get(i))) {
            boundary.add(pts.get(i));
            c = welzl(pts, boundary, i + 1);
            boundary.remove(boundary.size() - 1);
        }
        return c;
    }

    private static Circle makeCircleFromBoundary(List<Vec2d> b) {
        return switch (b.size()) {
            case 0 -> new Circle(new Vec2d(0, 0), 0);
            case 1 -> new Circle(b.get(0), 0);
            case 2 -> circleFrom2(b.get(0), b.get(1));
            default -> circleFrom3(b.get(0), b.get(1), b.get(2));
        };
    }

    private static Circle circleFrom2(Vec2d a, Vec2d b) {
        Vec2d center = a.add(b).scale(0.5);
        double radius = Math.sqrt(a.distSqr(b)) / 2.0;
        return new Circle(center, radius);
    }

    private static Circle circleFrom3(Vec2d a, Vec2d b, Vec2d c) {
        double ax = a.x, az = a.z;
        double bx = b.x, bz = b.z;
        double cx = c.x, cz = c.z;

        double d = 2 * (ax * (bz - cz) + bx * (cz - az) + cx * (az - bz));
        if (Math.abs(d) < 1e-9) {
            // Collinear - fall back to circle from 2 farthest points
            Circle c1 = circleFrom2(a, b);
            Circle c2 = circleFrom2(b, c);
            Circle c3 = circleFrom2(a, c);
            if (c1.contains(c)) return c1;
            if (c2.contains(a)) return c2;
            return c3;
        }

        double ux = ((ax * ax + az * az) * (bz - cz) + (bx * bx + bz * bz) * (cz - az) + (cx * cx + cz * cz) * (az - bz)) / d;
        double uz = ((ax * ax + az * az) * (cx - bx) + (bx * bx + bz * bz) * (ax - cx) + (cx * cx + cz * cz) * (bx - ax)) / d;
        Vec2d center = new Vec2d(ux, uz);
        double radius = Math.sqrt(center.distSqr(a));
        return new Circle(center, radius);
    }

    private static final Random RANDOM = new Random();

    /**
     * Get the effective radius for monster protection (R_new = r_min + R_default).
     */
    public double getMonsterRadius(BlockPos waystone) {
        AuraCache cache = getAura(waystone);
        return cache.circle.radius + Config.baseMonsterRadius;
    }

    /**
     * Get the effective radius for healing (H_new = H_default + direct_relay_count).
     */
    public double getHealRadius(BlockPos waystone) {
        AuraCache cache = getAura(waystone);
        return Config.baseHealRadius + cache.directRelayCount;
    }

    /**
     * Check if a position is within the monster protection cylinder of any waystone network.
     */
    public boolean isInMonsterProtection(BlockPos pos, ServerLevel level) {
        for (long wsKey : networks.keySet()) {
            BlockPos ws = BlockPos.of(wsKey);
            if (level.isLoaded(ws)) {
                AuraCache cache = getAura(ws);
                double r = cache.circle.radius + Config.baseMonsterRadius;
                Vec2d v = Vec2d.from(pos);
                double hDistSq = cache.circle.center.distSqr(v);
                if (hDistSq <= r * r) {
                    double vDist = Math.abs(pos.getY() - ws.getY());
                    if (vDist <= r) return true;
                }
            }
        }
        return false;
    }

    /**
     * Find the nearest waystone network center that the given position is within healing range of.
     * Returns null if not in any healing zone.
     */
    public BlockPos findWaystoneForHealing(BlockPos pos, ServerLevel level) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (long wsKey : networks.keySet()) {
            BlockPos ws = BlockPos.of(wsKey);
            if (level.isLoaded(ws)) {
                AuraCache cache = getAura(ws);
                double r = Config.baseHealRadius + cache.directRelayCount;
                Vec2d v = Vec2d.from(pos);
                double hDistSq = cache.circle.center.distSqr(v);
                if (hDistSq <= r * r) {
                    double vDist = Math.abs(pos.getY() - ws.getY());
                    if (vDist <= r) {
                        if (hDistSq < bestDist) {
                            bestDist = hDistSq;
                            best = ws;
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * Check protection using all known waystones (including standalone ones not in any network).
     */
    public boolean isInMonsterProtection(BlockPos pos, ServerLevel level, Set<BlockPos> allWaystones) {
        for (BlockPos ws : allWaystones) {
            if (!level.isLoaded(ws)) continue;
            AuraCache cache = getAura(ws);
            double r = cache.circle.radius + Config.baseMonsterRadius;
            Vec2d v = Vec2d.from(pos);
            if (cache.circle.center.distSqr(v) <= r * r) {
                if (Math.abs(pos.getY() - ws.getY()) <= r) return true;
            }
        }
        return false;
    }

    /**
     * Find healing waystone using all known waystones (including standalone ones).
     */
    public BlockPos findWaystoneForHealing(BlockPos pos, ServerLevel level, Set<BlockPos> allWaystones) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos ws : allWaystones) {
            if (!level.isLoaded(ws)) continue;
            AuraCache cache = getAura(ws);
            double r = Config.baseHealRadius + cache.directRelayCount;
            Vec2d v = Vec2d.from(pos);
            double hDistSq = cache.circle.center.distSqr(v);
            if (hDistSq <= r * r && Math.abs(pos.getY() - ws.getY()) <= r) {
                if (hDistSq < bestDist) {
                    bestDist = hDistSq;
                    best = ws;
                }
            }
        }
        return best;
    }

    /**
     * Get the XZ center of a network for repulsion calculations.
     */
    public Vec2d getNetworkCenter(BlockPos waystone) {
        return getAura(waystone).circle.center;
    }
}
