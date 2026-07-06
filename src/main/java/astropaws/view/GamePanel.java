package astropaws.view;

import astropaws.model.Cat;
import astropaws.model.Ship;
import astropaws.model.Vector2D;

import javax.swing.*;
import java.awt.*;

public class GamePanel extends JPanel {

    public static final int WIDTH = 1200;
    public static final int HEIGHT = 1000;

    private Ship ship;
    private Cat cat;

    // Debug data from controller
    private double beaconX;
    private double beaconY;
    private double dotProduct;

    // Minimal visual settings
    private boolean SHOW_TARGET_DOT = false;
    private boolean SHOW_LINE_TO_TARGET = false;
    private boolean SHOW_FORWARD_VECTOR = false;

    private int SHIP_DOT_R = 5;
    private int TARGET_DOT_R = 5;

    public GamePanel() {
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setFocusable(true);
        setBackground(Color.BLACK);
    }

    public void setShip(Ship ship) {
        this.ship = ship;
    }

    public void setCat(Cat cat) {
        this.cat = cat;
    }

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

        if (ship != null) {
            drawShipDot(g2d);
        }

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

        if (SHOW_LINE_TO_TARGET) {
            g2d.setColor(new Color(80, 80, 80));
            g2d.drawLine(shipX, shipY, targetX, targetY);
        }

        if (SHOW_FORWARD_VECTOR) {
            Vector2D fwd = ship.getForwardVector();
            int len = 50;
            int endX = (int) (shipX + fwd.x * len);
            int endY = (int) (shipY + fwd.y * len);

            if (dotProduct < -0.25) {
                g2d.setColor(Color.ORANGE);
            } else if (dotProduct > 0.995) {
                g2d.setColor(Color.GREEN);
            } else {
                g2d.setColor(Color.RED);
            }

            g2d.drawLine(shipX, shipY, endX, endY);
        }
    }

    public void setMinimalVisuals(boolean showTargetDot, boolean showLineToTarget, boolean showForwardVector) {
        this.SHOW_TARGET_DOT = showTargetDot;
        this.SHOW_LINE_TO_TARGET = showLineToTarget;
        this.SHOW_FORWARD_VECTOR = showForwardVector;
    }
}