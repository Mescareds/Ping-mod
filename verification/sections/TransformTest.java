import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;

public class TransformTest {
    public static void main(String[] args) throws Exception {
        // Only initialize the class transformer. Never invoke a game entry point.
        ClassLoader loader = new Knot(EnvType.CLIENT).init(new String[0]);
        Class.forName("verify.Checks", true, loader).getMethod("run").invoke(null);
    }
}
