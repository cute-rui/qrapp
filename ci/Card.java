import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

class Card {
    public static void main(String[] args) throws Exception {
        BufferedImage image = new BufferedImage(800, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 300);
        g.setColor(Color.BLUE);
        g.fillRect(60, 90, 120, 120);
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 54));
        g.drawString("TRAIN STATION", 215, 135);
        g.drawString("EXIT 73", 215, 210);
        g.dispose();
        ImageIO.write(image, "jpg", new File(args[0]));
    }
}
