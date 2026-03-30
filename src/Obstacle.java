import java.awt.Rectangle;

/**
 * A hazard. Touching it causes a loss.
 */
public class Obstacle {
    public int x;
    public int y;
    public int width;
    public int height;

    public Obstacle(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public Rectangle getBounds() {
        return new Rectangle(x, y, width, height);
    }
}

