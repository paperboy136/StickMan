import java.awt.Rectangle;

/**
 * The goal zone. Touching it causes a win.
 */
public class Goal {
    public int x;
    public int y;
    public int width;
    public int height;

    public Goal(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public Rectangle getBounds() {
        return new Rectangle(x, y, width, height);
    }
}

