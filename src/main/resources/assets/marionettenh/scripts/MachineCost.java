import java.util.*;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.marionettenh.common.script.Script;

/**
 * Lists which kinds of tile entity take the most time in a dimension. A GregTech tile entity counts as its machine.
 * Each tile entity gets extra updates outside of a tick, so machines move ahead by that many ticks.
 *
 * args:
 * - dim (0)
 * - rounds (20), the extra updates of each tile entity
 * - top (15), how many kinds to list
 */
public class MachineCost extends Script {

    private static final double NANOS_PER_MICRO = 1000;

    @Override
    public Object run() throws Throwable {
        WorldServer world = world(arg("dim", 0));
        int rounds = arg("rounds", 20);
        // By identity, as a mod's tile entities can be equal to each other
        Map<TileEntity, Cost> costs = new IdentityHashMap<>();
        Map<String, Cost> byKind = new HashMap<>();
        for (TileEntity tile : tileEntities(world)) {
            if (tile.canUpdate()) costs.put(tile, byKind.computeIfAbsent(findKind(tile), Cost::new));
        }

        for (int round = 0; round < rounds; round++) {
            for (Map.Entry<TileEntity, Cost> entry : costs.entrySet()) {
                TileEntity tile = entry.getKey();
                if (tile.isInvalid() || !tile.hasWorldObj()) continue;
                checkTime();
                long start = System.nanoTime();
                tile.updateEntity();
                entry.getValue().add(System.nanoTime() - start);
            }
        }

        List<Cost> sorted = new ArrayList<>(byKind.values());
        sorted.removeIf(cost -> cost.updates == 0);
        sorted.sort(Comparator.comparingLong(cost -> -cost.nanos));
        List<Object> top = new ArrayList<>();
        for (Cost cost : sorted.subList(0, Math.min(arg("top", 15), sorted.size()))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", cost.kind);
            row.put("count", cost.updates / rounds);
            row.put("microsPerTick", cost.nanos / NANOS_PER_MICRO / rounds);
            row.put("nanosEach", cost.nanos / cost.updates);
            top.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ticking", costs.size());
        out.put("top", top);
        return out;
    }

    private String findKind(TileEntity tile) throws Throwable {
        Object machine = null;
        try {
            machine = call(tile, "getMetaTileEntity");
        } catch (IllegalArgumentException e) {
            // Only GregTech's tile entities have that method
        }
        return (machine == null ? tile : machine).getClass().getName();
    }

    private static final class Cost {

        final String kind;
        long nanos;
        long updates;

        Cost(String kind) {
            this.kind = kind;
        }

        void add(long updateNanos) {
            nanos += updateNanos;
            updates++;
        }
    }
}
