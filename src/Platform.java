import java.awt.Rectangle;

/**
 * A solid platform the player can stand on.
 */
public class Platform {
    public int x;
    public int y;
    public int width;
    public int height;

    public Platform(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public Rectangle getBounds() {
        return new Rectangle(x, y, width, height);
    }
}

