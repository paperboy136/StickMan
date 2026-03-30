import java.awt.Rectangle;

/**
 * Stores player position, size, and movement state.
 * Uses a rectangular hitbox for collisions.
 */
public class Player {
    public int x;
    public int y;
    public int width;
    public int height;

    public double vx; // horizontal velocity
    public double vy; // vertical velocity

    public boolean onGround;

    public Player(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public Rectangle getBounds() {
        return new Rectangle(x, y, width, height);
    }
}

