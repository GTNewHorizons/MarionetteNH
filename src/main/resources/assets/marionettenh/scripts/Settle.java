import java.util.*;

import com.gtnewhorizons.marionettenh.common.script.Script;

/**
 * Runs ticks until they stop getting faster. Ticks are slow at first after a launch or a chunk-load, while the JIT
 * compiles the code and machines start up.
 *
 * args: seconds (40) before it gives up
 */
public class Settle extends Script {

    private static final int WINDOW_TICKS = 200;
    private static final int LEVEL_WINDOWS = 5;
    private static final double FASTER_RATIO = 0.95;
    private static final long NANOS_PER_SECOND = 1_000_000_000;
    private static final double NANOS_PER_MS = 1e6;

    @Override
    public Object run() {
        long end = System.nanoTime() + arg("seconds", 40) * NANOS_PER_SECOND;
        // The last window that was clearly faster, so many small steps add up to one
        double reference = Double.MAX_VALUE;
        double median = 0;
        int levelWindows = 0;
        long ranTicks = 0;
        while (levelWindows < LEVEL_WINDOWS && System.nanoTime() < end) {
            long[] nanos = runTicks(WINDOW_TICKS);
            ranTicks += WINDOW_TICKS;
            Arrays.sort(nanos);
            median = nanos[WINDOW_TICKS / 2];
            if (median < reference * FASTER_RATIO) {
                reference = median;
                levelWindows = 0;
            } else {
                levelWindows++;
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ticks", ranTicks);
        out.put("level", levelWindows == LEVEL_WINDOWS);
        out.put("msPerTick", median / NANOS_PER_MS);
        return out;
    }
}
