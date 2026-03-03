package astropaws.view;

import astropaws.model.*;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
// import javax.imageio.ImageIO;
// import java.io.IOException;

public class GamePanel extends JPanel {

    public static final int WIDTH = 1400;
    public static final int HEIGHT = 1000;

    private Ship ship;
    private Cat cat;

    // --- OPTIONAL: old background image (disabled for minimal visuals)
    private BufferedImage backgroundImage;

    // DEBUG DATA FROM CONTROLLER
    private double beaconX;
    private double beaconY;
    private double dotProduct;

    // -----------------------------
    // Minimal visual settings
    // -----------------------------
    // For "everyone plays blind", keep these false except ship dot.
    private boolean SHOW_TARGET_DOT = false;
    private boolean SHOW_LINE_TO_TARGET = false;
    private boolean SHOW_FORWARD_VECTOR = false;

    // Ship dot size (radius)
    private int SHIP_DOT_R = 5;
    private int TARGET_DOT_R = 5;

    public GamePanel() {
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setFocusable(true);

        // Minimal black background
        setBackground(Color.BLACK);

        // --- OLD: background image load (commented out for blind-first mode)
        /*
        try {
            backgroundImage = ImageIO.read(
                    getClass().getResourceAsStream("/images/Space.png")
            );
        } catch (IOException e) {
            backgroundImage = null;
        }
        */
    }

    public void setShip(Ship ship) {
        this.ship = ship;
    }

    public void setCat(Cat cat) {
        this.cat = cat;
    }

    // CALLED EVERY FRAME
    public void setDebugData(double bx, double by, double dot) {
        this.beaconX = bx;
        this.beaconY = by;
        this.dotProduct = dot;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        requestFocusInWindow();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        Graphics2D g2d = (Graphics2D) g;
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // --- OLD: draw background image (commented out)
        /*
        if (backgroundImage != null) {
            g2d.drawImage(backgroundImage, 0, 0, WIDTH, HEIGHT, null);
        }
        */

        // --- OLD: sprite rendering (commented out for blind-first mode)
        /*
        if (cat != null) cat.render(g2d);
        if (ship != null) ship.render(g2d);
        */

        // Minimal: draw ship as a dot so the window isn't "dead"
        if (ship != null) {
            drawShipDot(g2d);
        }

        // Minimal debug visuals (optional toggles)
        if (ship != null && cat != null) {
            if (SHOW_LINE_TO_TARGET || SHOW_FORWARD_VECTOR) {
                drawMinimalDebug(g2d);
            }
            if (SHOW_TARGET_DOT) {
                drawTargetDot(g2d);
            }
        }
    }

    private void drawShipDot(Graphics2D g2d) {
        int shipX = (int) ship.getPosition().x;
        int shipY = (int) ship.getPosition().y;

        g2d.setColor(Color.WHITE);
        g2d.fillOval(shipX - SHIP_DOT_R, shipY - SHIP_DOT_R, SHIP_DOT_R * 2, SHIP_DOT_R * 2);
    }

    private void drawTargetDot(Graphics2D g2d) {
        int targetX = (int) beaconX;
        int targetY = (int) beaconY;

        g2d.setColor(Color.LIGHT_GRAY);
        g2d.fillOval(targetX - TARGET_DOT_R, targetY - TARGET_DOT_R, TARGET_DOT_R * 2, TARGET_DOT_R * 2);
    }

    private void drawMinimalDebug(Graphics2D g2d) {
        int shipX = (int) ship.getPosition().x;
        int shipY = (int) ship.getPosition().y;

        int targetX = (int) beaconX;
        int targetY = (int) beaconY;

        g2d.setStroke(new BasicStroke(2));

        // Ship -> Target line (optional)
        if (SHOW_LINE_TO_TARGET) {
            g2d.setColor(new Color(80, 80, 80)); // dim gray
            g2d.drawLine(shipX, shipY, targetX, targetY);
        }

        // Forward vector (optional)
        if (SHOW_FORWARD_VECTOR) {
            Vector2D fwd = ship.getForwardVector();
            int len = 50;
            int endX = (int) (shipX + fwd.x * len);
            int endY = (int) (shipY + fwd.y * len);

            // Green when aligned, red when not (uses your existing dotProduct)
            g2d.setColor(dotProduct > 0.995 ? Color.GREEN : Color.RED);
            g2d.drawLine(shipX, shipY, endX, endY);
        }
    }

    // Optional: call this from GameController if you want a switchable debug mode
    public void setMinimalVisuals(boolean showTargetDot, boolean showLineToTarget, boolean showForwardVector) {
        this.SHOW_TARGET_DOT = showTargetDot;
        this.SHOW_LINE_TO_TARGET = showLineToTarget;
        this.SHOW_FORWARD_VECTOR = showForwardVector;
    }
}