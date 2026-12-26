import com.example.pingmod.client.TerrainListSizes;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;

/** Run against each built jar with the same JVM. No Minecraft instance required. */
public final class TerrainAllocations {
    private static final Object MARKER = new Object();
    private static volatile ArrayList<Object> published;
    private static final com.sun.management.ThreadMXBean MEMORY =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    private static void fill(ArrayList<Object> list, int count) {
        if (!list.isEmpty() || list == published) throw new AssertionError("reused live list");
        for (int i = 0; i < count; i++) list.add(MARKER);
        published = list;
    }

    private static void run(String name, int... counts) {
        var hints = new TerrainListSizes();
        long[] bytes = new long[4096];
        for (int frame = 0; frame < 8192; frame++) {
            int n = counts[frame % counts.length];
            long start = MEMORY.getCurrentThreadAllocatedBytes();
            fill(hints.begin(), n);
            for (int i = 0; i < 4; i++) fill(hints.group(), n / 2 + i);
            hints.finish(n);
            if (frame >= 4096) bytes[frame - 4096] = MEMORY.getCurrentThreadAllocatedBytes() - start;
        }
        Arrays.sort(bytes);
        System.out.printf("%s average=%.1f p99=%d peak=%d bytes/frame%n", name,
            Arrays.stream(bytes).average().orElseThrow(), bytes[4055], bytes[4095]);
    }

    public static void main(String[] args) {
        run("steady", 256);
        run("jitter", 256, 258, 256, 254);
        run("pan", 240, 244, 248, 252, 256, 260, 264, 268);
        run("jump", 64, 512, 512, 64);
        run("empty", 0);
        var hints = new TerrainListSizes();
        fill(hints.begin(), 50);
        for (int i = 0; i < 20; i++) fill(hints.group(), i);
        fill(hints.begin(), 0); // interrupted previous frame
        hints.finish(0);
        System.out.println("PASS independent lists, group overflow and interrupted traversal");
    }
}
