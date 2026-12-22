import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.*;
import javax.imageio.stream.FileImageOutputStream;

/** Draws the invented artwork, the same bytes for one JDK: 60 posters and 20 backdrops. */
public class MakeArt {
  public static void main(String[] args) throws Exception {
    File out = new File(args[0]);
    for (int i = 0; i < 60; i++) save(paint(300, 450, i, 0), new File(out, String.format("posters/p%02d.jpg", i)));
    for (int i = 0; i < 20; i++) save(paint(1280, 720, i, 1000), new File(out, String.format("backdrops/b%02d.jpg", i)));
  }

  static BufferedImage paint(int w, int h, int index, int salt) {
    Random random = new Random(index * 7919L + salt);
    BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    float hue = (index * 0.618f) % 1f;
    // Bright enough everywhere that a poster never matches the #1B2330 placeholder.
    g.setPaint(new GradientPaint(0, 0, Color.getHSBColor(hue, .55f, .85f), w, h, Color.getHSBColor(hue + .12f, .65f, .55f)));
    g.fillRect(0, 0, w, h);
    for (int i = 0; i < 26; i++) {
      g.setColor(new Color(Color.HSBtoRGB(hue + random.nextFloat() * .25f, .5f, .5f + random.nextFloat() * .45f) & 0xffffff | 0x70000000, true));
      double size = Math.min(w, h) * (.1 + random.nextDouble() * .5), x = random.nextDouble() * w - size / 2, y = random.nextDouble() * h - size / 2;
      if (i % 3 == 0) g.fill(new Rectangle2D.Double(x, y, size, size * 1.7));
      else if (i % 3 == 1) g.fill(new Ellipse2D.Double(x, y, size, size));
      else {
        Path2D path = new Path2D.Double();
        path.moveTo(x, y + size);
        path.lineTo(x + size / 2, y);
        path.lineTo(x + size, y + size);
        path.closePath();
        g.fill(path);
      }
    }
    g.dispose();
    // Film grain, so that a JPEG costs about as much to decode as a photograph of its size.
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int c = image.getRGB(x, y), n = (int) (random.nextGaussian() * 7);
        image.setRGB(x, y, clamp((c >> 16 & 255) + n) << 16 | clamp((c >> 8 & 255) + n) << 8 | clamp((c & 255) + n));
      }
    return image;
  }

  static int clamp(int v) {
    return Math.max(0, Math.min(255, v));
  }

  static void save(BufferedImage image, File file) throws Exception {
    file.getParentFile().mkdirs();
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    ImageWriteParam param = writer.getDefaultWriteParam();
    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
    param.setCompressionQuality(.85f);
    if (file.exists() && !file.delete()) throw new IllegalStateException("cannot replace " + file);
    try (FileImageOutputStream stream = new FileImageOutputStream(file)) {
      writer.setOutput(stream);
      writer.write(null, new IIOImage(image, null, null), param);
    }
  }
}
