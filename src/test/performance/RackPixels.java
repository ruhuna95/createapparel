import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

final class RackPixels {
    private static int[] pixels(Path path) throws IOException {
        var image = ImageIO.read(path.toFile());
        if (image.getWidth() != 1280 || image.getHeight() != 720) throw new IOException("Unexpected size " + path);
        return image.getRGB(0, 0, 1280, 720, null, 0, 1280);
    }

    public static void main(String[] args) throws IOException {
        var root = Path.of("build/performance/phase0");
        var batch = args[0];
        System.out.println("case,trial,changedPixels,over8,maxChannelDelta");
        var scenes = args.length > 2 ? List.of(args).subList(2, args.length) : List.of("DR_32_empty", "DR_32_max", "DR_128", "DR_128_manual",
                "DR_128_sale", "DR_1_tag_sale", "DH_128", "DX_128");
        String folder = args.length > 1 ? args[1] : "performance-720-200-30-1000";
        for (String name : scenes) {
            for (int trial = 1; trial <= Integer.getInteger("trials", 3); trial++) {
                String file = folder + "/" + name + "-1.png";
                int[] a = pixels(root.resolve(batch + "-" + System.getProperty("before", "before") + "-" + trial).resolve(file));
                int[] b = pixels(root.resolve(batch + "-" + System.getProperty("after", "after") + "-" + trial).resolve(file));
                int count = 0, max = 0, over = 0;
                for (int i = 0; i < a.length; i++) {
                    if (a[i] == b[i]) continue;
                    count++;
                    int diff = 0;
                    for (int shift = 0; shift < 24; shift += 8)
                        diff = Math.max(diff, Math.abs((a[i] >> shift & 255) - (b[i] >> shift & 255)));
                    max = Math.max(max, diff);
                    if (diff > 8) over++;
                }
                System.out.println(name + "," + trial + "," + count + "," + over + "," + max);
            }
        }
    }
}
