import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.util.ArrayList;

/**
 * The main game panel:
 * - Runs the game loop using a Swing Timer
 * - Handles keyboard input
 * - Updates physics and collisions
 * - Draws the world and the stickman player
 */
public class GamePanel extends JPanel implements ActionListener, KeyListener {

    // -------------------------
    // Window / world settings
    // -------------------------
    private static final int PANEL_WIDTH = 1000;
    private static final int PANEL_HEIGHT = 500;

    // Ground is a rectangle across the bottom of the screen.
    private static final int GROUND_HEIGHT = 70;
    private final Rectangle ground = new Rectangle(0, PANEL_HEIGHT - GROUND_HEIGHT, PANEL_WIDTH, GROUND_HEIGHT);

    // -------------------------
    // Player tuning values
    // -------------------------
    private static final int PLAYER_WIDTH = 40;
    private static final int PLAYER_HEIGHT = 90;

    private static final double MOVE_SPEED = 5.0;
    private static final double JUMP_SPEED = -14.0; // negative because y increases downward
    private static final double GRAVITY = 0.75;
    private static final double MAX_FALL_SPEED = 16.0;

    // Timer delay ~16 ms = ~60 FPS.
    private static final int TIMER_DELAY_MS = 16;

    // -------------------------
    // Game objects
    // -------------------------
    private Player player;
    private final ArrayList<Platform> platforms = new ArrayList<>();
    private Obstacle obstacle;
    /** Win target on the ground (right side). */
    private Goal goal;
    /** Extra goal on the upper platform; which one counts is toggled from the toolbar. */
    private Goal goalTop;

    // -------------------------
    // Input state
    // -------------------------
    private boolean leftHeld;
    private boolean rightHeld;

    // -------------------------
    // Game state
    // -------------------------
    private boolean gameOver;
    private boolean win;

    // -------------------------
    // AI (ray sensors + Q-learning)
    // -------------------------
    private final AI ai = new AI();
    /** Press I or use the toolbar button: AI drives movement and learns over many runs. */
    private boolean aiMode;

    /** Optional: called when AI mode changes (e.g. update a JButton label). */
    private Runnable onAiModeChanged;

    /** When true, reaching {@link #goalTop} wins; when false, {@link #goal} (ground) wins. */
    private boolean topGoalTarget;

    /** Optional: called when the active goal target changes (toolbar / G key). */
    private Runnable onGoalTargetChanged;

    private final Timer timer;

    public GamePanel() {
        setPreferredSize(new Dimension(PANEL_WIDTH, PANEL_HEIGHT));
        setBackground(Color.WHITE);
        setFocusable(true);
        setFocusTraversalKeysEnabled(false); // keeps key handling simple/predictable

        // KeyListener needs focus on this panel to receive key events.
        addKeyListener(this);

        setupLevel();

        timer = new Timer(TIMER_DELAY_MS, this);
        timer.start();
    }

    /**
     * Called when the panel is added to a container (like the JFrame).
     * A common beginner gotcha: KeyListener won't work unless the panel has focus,
     * so we request focus here.
     */
    @Override
    public void addNotify() {
        super.addNotify();
        requestFocusInWindow();
    }

    /**
     * Creates or resets all game objects to their starting positions.
     */
    private void setupLevel() {
        // Reset state flags.
        gameOver = false;
        win = false;
        leftHeld = false;
        rightHeld = false;

        ai.resetEpisode();

        // Player starts on the left, standing on the ground.
        int startX = 60;
        int startY = ground.y - PLAYER_HEIGHT;
        player = new Player(startX, startY, PLAYER_WIDTH, PLAYER_HEIGHT);
        player.vx = 0;
        player.vy = 0;
        player.onGround = true;

        // Platforms: one in the middle, one near upper right.
        platforms.clear();
        platforms.add(new Platform(420, 310, 220, 20)); // middle platform
        platforms.add(new Platform(760, 190, 190, 20)); // upper-right platform

        // Obstacle: on the ground near the right side.
        obstacle = new Obstacle(740, ground.y - 40, 50, 40);

        // Goal: far right side, on the ground.
        goal = new Goal(940, ground.y - 80, 40, 80);

        // Second goal: on the upper-right platform (platform top at y=190).
        Platform upperRight = platforms.get(1);
        int gw = 40;
        int gh = 80;
        int goalTopX = upperRight.x + (upperRight.width - gw) / 2;
        int goalTopY = upperRight.y - gh;
        goalTop = new Goal(goalTopX, goalTopY, gw, gh);
    }

    /** The goal that currently counts for a win (and for AI reward shaping). */
    private Goal getActiveGoal() {
        return topGoalTarget ? goalTop : goal;
    }

    // -------------------------
    // Game loop
    // -------------------------
    @Override
    public void actionPerformed(ActionEvent e) {
        // Run simulation while playing; when win/lose, the last frame already updated AI.
        if (!gameOver && !win) {
            updateGame();
        }
        // In AI mode, start the next episode without pressing R after a loss or win.
        if (aiMode && (gameOver || win)) {
            setupLevel();
            requestFocusInWindow();
        }
        repaint(); // always repaint so messages show instantly
    }

    /**
     * Update physics, movement, and collisions.
     * (Kept separate from paintComponent for clarity.)
     */
    private void updateGame() {
        // Remember win/lose state at the start of this frame (used by AI learning).
        boolean prevGameOver = gameOver;
        boolean prevWin = win;

        // 1) Horizontal movement: AI or keyboard
        if (aiMode && !gameOver && !win) {
            AI.Control c = ai.beginFrame(player, ground, platforms, obstacle, getActiveGoal(), PANEL_WIDTH, PANEL_HEIGHT);
            leftHeld = c.left;
            rightHeld = c.right;
            if (c.jump && player.onGround) {
                player.vy = JUMP_SPEED;
                player.onGround = false;
            }
        }

        if (leftHeld && !rightHeld) {
            player.vx = -MOVE_SPEED;
        } else if (rightHeld && !leftHeld) {
            player.vx = MOVE_SPEED;
        } else {
            player.vx = 0;
        }

        // 2) Apply gravity
        player.vy += GRAVITY;
        if (player.vy > MAX_FALL_SPEED) {
            player.vy = MAX_FALL_SPEED;
        }

        // 3) Move and collide (X then Y is common and easy to reason about)
        moveAndCollideX();
        moveAndCollideY();

        // 4) Screen wrap (instead of blocking at the walls)
        // If the player moves fully off one side, they appear on the other.
        if (player.x + player.width < 0) {
            player.x = PANEL_WIDTH;
        } else if (player.x > PANEL_WIDTH) {
            player.x = -player.width;
        }

        // 5) Win/Lose checks
        Rectangle p = player.getBounds();

        if (p.intersects(obstacle.getBounds())) {
            gameOver = true;
        }

        if (p.intersects(getActiveGoal().getBounds())) {
            win = true;
        }

        // Lose if falling off the map (below the window).
        if (player.y > PANEL_HEIGHT + 200) {
            gameOver = true;
        }

        // 6) AI: reward / Q-learning after we know the outcome of this frame
        if (aiMode) {
            ai.endFrame(gameOver, win, prevGameOver, prevWin, player, getActiveGoal());
        }
    }

    /**
     * Handles X movement (left/right). We keep this simple:
     * - Move the player
     * - Stop them from entering platforms (basic solid sides)
     */
    private void moveAndCollideX() {
        int newX = (int) Math.round(player.x + player.vx);
        Rectangle next = new Rectangle(newX, player.y, player.width, player.height);

        // Block sideways movement into platforms.
        for (Platform plat : platforms) {
            Rectangle r = plat.getBounds();
            if (next.intersects(r)) {
                if (player.vx > 0) {
                    // Moving right: place player to the left of platform
                    newX = r.x - player.width;
                } else if (player.vx < 0) {
                    // Moving left: place player to the right of platform
                    newX = r.x + r.width;
                }
                next.x = newX;
            }
        }

        player.x = newX;
    }

    /**
     * Handles Y movement (jumping/falling). This is where "standing on ground/platforms" is decided.
     */
    private void moveAndCollideY() {
        player.onGround = false;

        int newY = (int) Math.round(player.y + player.vy);
        Rectangle next = new Rectangle(player.x, newY, player.width, player.height);

        // 1) Ground collision
        if (next.intersects(ground)) {
            if (player.vy >= 0) {
                // Falling onto the ground: snap to top of ground
                newY = ground.y - player.height;
                player.vy = 0;
                player.onGround = true;
                next.y = newY;
            }
        }

        // 2) Platform collisions
        for (Platform plat : platforms) {
            Rectangle r = plat.getBounds();

            // Only handle collisions if we would overlap after moving.
            if (!next.intersects(r)) {
                continue;
            }

            // Determine if we are landing on top of the platform.
            // We check the player's previous bottom compared to the platform top.
            int playerBottomBefore = player.y + player.height;
            int platformTop = r.y;

            if (player.vy >= 0 && playerBottomBefore <= platformTop) {
                // Land on top
                newY = platformTop - player.height;
                player.vy = 0;
                player.onGround = true;
                next.y = newY;
            } else if (player.vy < 0) {
                // Hitting the underside of a platform while jumping
                int platformBottom = r.y + r.height;
                newY = platformBottom;
                player.vy = 0;
                next.y = newY;
            }
        }

        player.y = newY;
    }

    // -------------------------
    // Drawing
    // -------------------------
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        drawGround(g2);
        drawPlatforms(g2);
        drawObstacle(g2);
        drawBothGoals(g2);
        if (aiMode) {
            drawAiSensors(g2);
        }
        drawStickman(g2);
        drawMessages(g2);

        g2.dispose();
    }

    private void drawGround(Graphics2D g2) {
        g2.setColor(new Color(230, 230, 230));
        g2.fillRect(ground.x, ground.y, ground.width, ground.height);

        g2.setColor(Color.BLACK);
        g2.drawLine(ground.x, ground.y, ground.x + ground.width, ground.y);
    }

    private void drawPlatforms(Graphics2D g2) {
        g2.setColor(new Color(200, 200, 200));
        for (Platform p : platforms) {
            g2.fillRect(p.x, p.y, p.width, p.height);
            g2.setColor(Color.BLACK);
            g2.drawRect(p.x, p.y, p.width, p.height);
            g2.setColor(new Color(200, 200, 200));
        }
    }

    private void drawObstacle(Graphics2D g2) {
        g2.setColor(new Color(220, 60, 60));
        g2.fillRect(obstacle.x, obstacle.y, obstacle.width, obstacle.height);
        g2.setColor(Color.BLACK);
        g2.drawRect(obstacle.x, obstacle.y, obstacle.width, obstacle.height);
    }

    private void drawBothGoals(Graphics2D g2) {
        drawOneGoal(g2, goal);
        drawOneGoal(g2, goalTop);
    }

    private void drawOneGoal(Graphics2D g2, Goal g) {
        boolean active = (g == goal && !topGoalTarget) || (g == goalTop && topGoalTarget);
        if (active) {
            g2.setColor(new Color(70, 180, 90));
        } else {
            g2.setColor(new Color(190, 220, 195));
        }
        g2.fillRect(g.x, g.y, g.width, g.height);
        g2.setColor(Color.BLACK);
        g2.drawRect(g.x, g.y, g.width, g.height);

        g2.setFont(new Font("Arial", Font.BOLD, 12));
        g2.drawString("GOAL", g.x + 6, g.y + 16);
        if (active) {
            g2.setFont(new Font("Arial", Font.PLAIN, 10));
            g2.drawString("(target)", g.x + 4, g.y + 30);
        }
    }

    /**
     * Draw a simple stickman using the player's hitbox as the alignment reference.
     * The hitbox is still what we use for collisions.
     */
    private void drawStickman(Graphics2D g2) {
        int x = player.x;
        int y = player.y;
        int w = player.width;
        int h = player.height;

        g2.setColor(Color.BLACK);

        // Head
        int headSize = (int) (w * 0.6);
        int headX = x + (w - headSize) / 2;
        int headY = y;
        g2.drawOval(headX, headY, headSize, headSize);

        // Body
        int bodyTopX = x + w / 2;
        int bodyTopY = headY + headSize;
        int bodyBottomY = y + (int) (h * 0.68);
        g2.drawLine(bodyTopX, bodyTopY, bodyTopX, bodyBottomY);

        // Arms
        int armsY = y + (int) (h * 0.38);
        g2.drawLine(bodyTopX, armsY, x + (int) (w * 0.20), y + (int) (h * 0.48));
        g2.drawLine(bodyTopX, armsY, x + (int) (w * 0.80), y + (int) (h * 0.48));

        // Legs
        int legY = y + h;
        g2.drawLine(bodyTopX, bodyBottomY, x + (int) (w * 0.25), legY);
        g2.drawLine(bodyTopX, bodyBottomY, x + (int) (w * 0.75), legY);
    }

    private void drawMessages(Graphics2D g2) {
        g2.setColor(Color.BLACK);
        g2.setFont(new Font("Arial", Font.BOLD, 22));

        if (win) {
            g2.drawString("You Win! Press R to restart.", 330, 80);
        } else if (gameOver) {
            g2.drawString("Game Over! Press R to restart.", 310, 80);
        }

        // Small controls hint
        g2.setFont(new Font("Arial", Font.PLAIN, 14));
        g2.drawString("A/D to move, Space to jump, R to restart, I = AI toggle, G = goal target", 20, 24);
        if (aiMode) {
            int feetMidAvg = (ai.distFeetAhead + ai.distMidAhead) / 2;
            g2.drawString(String.format("AI ON  |  avg Q = %.2f  |  feet/mid avg = %d px (feet %d, mid %d)", ai.getAverageQ(), feetMidAvg, ai.distFeetAhead, ai.distMidAhead), 20, 42);
        }
    }

    /**
     * Draw the AI "sensor" rays (like the sketch): cardinals, forward at feet/mid/head, and diagonals.
     */
    private void drawAiSensors(Graphics2D g2) {
        g2.setColor(new Color(255, 70, 70));
        for (int i = 0; i < AI.NUM_SENSOR_LINES; i++) {
            g2.drawLine(ai.sensorLineXs1[i], ai.sensorLineYs1[i], ai.sensorLineXs2[i], ai.sensorLineYs2[i]);
        }
    }

    // -------------------------
    // AI mode (button + keyboard)
    // -------------------------

    public boolean isAiMode() {
        return aiMode;
    }

    /**
     * Turn AI on or off. When on, the agent moves and Q-learning updates from rewards.
     */
    public void setAiMode(boolean enabled) {
        if (aiMode == enabled) {
            return;
        }
        aiMode = enabled;
        if (aiMode) {
            ai.clearStateForToggle();
        }
        leftHeld = false;
        rightHeld = false;
        fireAiModeChanged();
    }

    public void toggleAiMode() {
        setAiMode(!aiMode);
    }

    /** Lets the window update a button label when mode changes (including via the I key). */
    public void setOnAiModeChanged(Runnable callback) {
        onAiModeChanged = callback;
    }

    private void fireAiModeChanged() {
        if (onAiModeChanged != null) {
            onAiModeChanged.run();
        }
    }

    // -------------------------
    // Win target: ground goal vs upper platform goal (toolbar + G key)
    // -------------------------

    public boolean isTopGoalTarget() {
        return topGoalTarget;
    }

    public void setTopGoalTarget(boolean top) {
        if (topGoalTarget == top) {
            return;
        }
        topGoalTarget = top;
        if (aiMode) {
            ai.clearStateForToggle();
        }
        fireGoalTargetChanged();
    }

    public void toggleTopGoalTarget() {
        setTopGoalTarget(!topGoalTarget);
    }

    public void setOnGoalTargetChanged(Runnable callback) {
        onGoalTargetChanged = callback;
    }

    private void fireGoalTargetChanged() {
        if (onGoalTargetChanged != null) {
            onGoalTargetChanged.run();
        }
    }

    // -------------------------
    // Keyboard input
    // -------------------------
    @Override
    public void keyPressed(KeyEvent e) {
        int key = e.getKeyCode();

        if (key == KeyEvent.VK_I) {
            toggleAiMode();
            return;
        }

        if (key == KeyEvent.VK_G) {
            toggleTopGoalTarget();
            return;
        }

        if (aiMode) {
            if (key == KeyEvent.VK_R) {
                if (win || gameOver) {
                    setupLevel();
                    requestFocusInWindow();
                }
            }
            return;
        }

        if (key == KeyEvent.VK_A) {
            leftHeld = true;
        } else if (key == KeyEvent.VK_D) {
            rightHeld = true;
        } else if (key == KeyEvent.VK_SPACE) {
            // Jump only if standing on something
            if (!win && !gameOver && player.onGround) {
                player.vy = JUMP_SPEED;
                player.onGround = false;
            }
        } else if (key == KeyEvent.VK_R) {
            // Restart if the player has won or lost
            if (win || gameOver) {
                setupLevel();
                requestFocusInWindow(); // keep keyboard working after restart
            }
        }
    }

    @Override
    public void keyReleased(KeyEvent e) {
        if (aiMode) {
            return;
        }

        int key = e.getKeyCode();

        if (key == KeyEvent.VK_A) {
            leftHeld = false;
        } else if (key == KeyEvent.VK_D) {
            rightHeld = false;
        }
    }

    @Override
    public void keyTyped(KeyEvent e) {
        // Not used (we use keyPressed/keyReleased for responsive movement).
    }
}

