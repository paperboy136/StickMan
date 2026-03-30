import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Random;

/**
 * AI agent: ray sensors (like your sketch) + simple Q-learning to learn obstacle avoidance.
 * <p>
 * {@link #beginFrame} runs before physics (sensors, Q update from last step, pick action).
 * {@link #endFrame} runs after physics (store reward for next step, or terminal Q update).
 * </p>
 */
public class AI {

    public static class Control {
        public boolean left;
        public boolean right;
        public boolean jump;
    }

    /**
     * Number of sensor rays (also length of {@link #sensorLineXs1} etc.).
     * Indices: 0=left, 1=right, 2=up, 3=down, 4=feet forward, 5=mid forward, 6=head forward,
     * 7=diagonal down-right from feet, 8=diagonal up-right from chest.
     */
    public static final int NUM_SENSOR_LINES = 9;

    /** Sensor line segments for drawing: see {@link #NUM_SENSOR_LINES}. */
    public final int[] sensorLineXs1 = new int[NUM_SENSOR_LINES];
    public final int[] sensorLineYs1 = new int[NUM_SENSOR_LINES];
    public final int[] sensorLineXs2 = new int[NUM_SENSOR_LINES];
    public final int[] sensorLineYs2 = new int[NUM_SENSOR_LINES];

    public int distLeft;
    public int distRight;
    public int distUp;
    public int distDown;
    public int distFeetAhead;
    public int distMidAhead;
    public int distHeadAhead;
    public int distDiagDownAhead;
    public int distDiagUpAhead;

    private static final int ACTION_LEFT = 0;
    private static final int ACTION_RIGHT = 1;
    private static final int ACTION_JUMP = 2;
    private static final int NUM_ACTIONS = 3;

    private static final int DIST_BINS = 4;
    /** Four distance bins per feet/mid/head/min-diagonal, times 2 for onGround. */
    private static final int NUM_STATES = DIST_BINS * DIST_BINS * DIST_BINS * DIST_BINS * 2;

    private final double[][] qTable = new double[NUM_STATES][NUM_ACTIONS];
    private final Random random = new Random();

    private double alpha = 0.18;
    private double gamma = 0.92;
    private double epsilon = 0.14;

    /** Reward that will be used at the <b>start</b> of the next frame for Q-learning. */
    private double rewardPending;

    private int lastState = -1;
    private int lastAction = -1;

    /** Previous Manhattan distance to goal center (for dense reward). */
    private int lastDistToGoalManhattan = -1;

    public void resetEpisode() {
        rewardPending = 0;
        lastState = -1;
        lastAction = -1;
        lastDistToGoalManhattan = -1;
    }

    /** Call when turning AI mode on mid-game so Q-learning does not use a stale transition. */
    public void clearStateForToggle() {
        rewardPending = 0;
        lastState = -1;
        lastAction = -1;
        lastDistToGoalManhattan = -1;
    }

    /**
     * Call at the <b>start</b> of {@code updateGame}, before movement / physics.
     */
    public Control beginFrame(
            Player player,
            Rectangle groundRect,
            ArrayList<Platform> platforms,
            Obstacle obstacle,
            Goal goal,
            int panelWidth,
            int panelHeight) {

        int cx = player.x + player.width / 2;
        int cy = player.y + player.height / 2;
        updateSensorRaysAndDistances(player, groundRect, platforms, obstacle, panelWidth, panelHeight, cx, cy);

        int state = encodeState(player);

        // Learn from last transition: (lastState, lastAction) -> state, with rewardPending.
        if (lastState >= 0 && lastAction >= 0) {
            double old = qTable[lastState][lastAction];
            double maxNext = maxQ(state);
            qTable[lastState][lastAction] = old + alpha * (rewardPending + gamma * maxNext - old);
        }

        int action = epsilonGreedy(state, player.onGround);

        lastState = state;
        lastAction = action;

        return actionToControl(action, player.onGround);
    }

    /**
     * Call at the <b>end</b> of {@code updateGame}, after win/lose checks.
     * Sets {@code rewardPending} for the next frame, or applies terminal Q if the episode just ended.
     */
    public void endFrame(
            boolean gameOver,
            boolean win,
            boolean prevGameOver,
            boolean prevWin,
            Player player,
            Goal goal) {

        if (win && !prevWin) {
            applyTerminalReward(120.0);
            lastDistToGoalManhattan = -1;
            return;
        }
        if (gameOver && !prevGameOver) {
            applyTerminalReward(-120.0);
            lastDistToGoalManhattan = -1;
            return;
        }

        // While the episode is already finished, do not keep writing rewards.
        if (gameOver || win) {
            return;
        }

        rewardPending = computeStepReward(player, goal);
    }

    private void applyTerminalReward(double terminalR) {
        if (lastState >= 0 && lastAction >= 0) {
            double old = qTable[lastState][lastAction];
            qTable[lastState][lastAction] = old + alpha * (terminalR - old);
        }
        lastState = -1;
        lastAction = -1;
        rewardPending = 0;
    }

    private double computeStepReward(Player player, Goal goal) {
        double r = -0.015;

        int gx = goal.x + goal.width / 2;
        int gy = goal.y + goal.height / 2;
        int px = player.x + player.width / 2;
        int py = player.y + player.height / 2;
        // Manhattan distance so "under the goal" still gets a gradient (must climb / move sideways).
        int d = Math.abs(gx - px) + Math.abs(gy - py);
        if (lastDistToGoalManhattan >= 0) {
            r += 0.08 * (lastDistToGoalManhattan - d);
        }
        lastDistToGoalManhattan = d;

        return r;
    }

    private void updateSensorRaysAndDistances(
            Player player,
            Rectangle ground,
            ArrayList<Platform> platforms,
            Obstacle obstacle,
            int panelWidth,
            int panelHeight,
            int cx,
            int cy) {

        distLeft = rayHorizontalLeft(cx, cy, obstacle, platforms, ground);
        setRay(0, cx, cy, cx - distLeft, cy);

        distRight = rayHorizontalRight(cx, cy, obstacle, platforms, ground, panelWidth);
        setRay(1, cx, cy, cx + distRight, cy);

        distUp = rayVerticalUp(cx, cy, obstacle, platforms, ground);
        setRay(2, cx, cy, cx, cy - distUp);

        distDown = rayVerticalDown(cx, cy, obstacle, platforms, ground, panelHeight);
        setRay(3, cx, cy, cx, cy + distDown);

        int feetY = player.y + player.height - 1;
        int fx = player.x + player.width;
        distFeetAhead = rayHorizontalRightFrom(fx, feetY, obstacle, platforms, ground, panelWidth);
        setRay(4, fx, feetY, fx + distFeetAhead, feetY);

        int midY = player.y + player.height / 2;
        int midX = player.x + player.width;
        distMidAhead = rayHorizontalRightFrom(midX, midY, obstacle, platforms, ground, panelWidth);
        setRay(5, midX, midY, midX + distMidAhead, midY);

        int headY = player.y + player.height / 4;
        distHeadAhead = rayHorizontalRightFrom(midX, headY, obstacle, platforms, ground, panelWidth);
        setRay(6, midX, headY, midX + distHeadAhead, headY);

        distDiagDownAhead = rayDiagonalDownRight(fx, feetY, obstacle, platforms, ground, panelWidth, panelHeight);
        int ddx = fx + distDiagDownAhead;
        int ddy = feetY + distDiagDownAhead;
        setRay(7, fx, feetY, ddx, ddy);

        distDiagUpAhead = rayDiagonalUpRight(midX, midY, obstacle, platforms, ground, panelWidth);
        int dux = midX + distDiagUpAhead;
        int duy = midY - distDiagUpAhead;
        setRay(8, midX, midY, dux, duy);
    }

    private void setRay(int i, int x1, int y1, int x2, int y2) {
        sensorLineXs1[i] = x1;
        sensorLineYs1[i] = y1;
        sensorLineXs2[i] = x2;
        sensorLineYs2[i] = y2;
    }

    /**
     * March down-right with step (1,1) until a world rect or panel edge blocks.
     * Returns clear distance along the diagonal in pixel steps (Manhattan along the ray).
     */
    private int rayDiagonalDownRight(
            int x0,
            int y0,
            Obstacle obstacle,
            ArrayList<Platform> platforms,
            Rectangle ground,
            int panelWidth,
            int panelHeight) {
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        int k = 0;
        while (true) {
            int nx = x0 + k + 1;
            int ny = y0 + k + 1;
            if (nx >= panelWidth || ny >= panelHeight) {
                return k;
            }
            if (pointInAnySolid(nx, ny, rects)) {
                return k;
            }
            k++;
        }
    }

    /**
     * March up-right with step (1,-1) until a world rect or panel edge blocks.
     */
    private int rayDiagonalUpRight(
            int x0,
            int y0,
            Obstacle obstacle,
            ArrayList<Platform> platforms,
            Rectangle ground,
            int panelWidth) {
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        int k = 0;
        while (true) {
            int nx = x0 + k + 1;
            int ny = y0 - k - 1;
            if (nx >= panelWidth || ny < 0) {
                return k;
            }
            if (pointInAnySolid(nx, ny, rects)) {
                return k;
            }
            k++;
        }
    }

    private boolean pointInAnySolid(int x, int y, Rectangle[] rects) {
        for (Rectangle r : rects) {
            if (r.contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    private int rayHorizontalLeft(int cx, int cy, Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground) {
        int minDist = cx;
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        for (Rectangle r : rects) {
            if (cy >= r.y && cy <= r.y + r.height && r.x + r.width <= cx) {
                int d = cx - (r.x + r.width);
                if (d >= 0 && d < minDist) {
                    minDist = d;
                }
            }
        }
        return minDist;
    }

    private int rayHorizontalRight(int cx, int cy, Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground, int panelWidth) {
        int minDist = panelWidth - cx;
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        for (Rectangle r : rects) {
            if (cy >= r.y && cy <= r.y + r.height && r.x >= cx) {
                int d = r.x - cx;
                if (d >= 0 && d < minDist) {
                    minDist = d;
                }
            }
        }
        return minDist;
    }

    private int rayHorizontalRightFrom(int x0, int y0, Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground, int panelWidth) {
        int minDist = panelWidth - x0;
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        for (Rectangle r : rects) {
            if (y0 >= r.y && y0 <= r.y + r.height && r.x >= x0) {
                int d = r.x - x0;
                if (d >= 0 && d < minDist) {
                    minDist = d;
                }
            }
        }
        return minDist;
    }

    private int rayVerticalUp(int cx, int cy, Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground) {
        int minDist = cy;
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        for (Rectangle r : rects) {
            if (cx >= r.x && cx <= r.x + r.width && r.y + r.height <= cy) {
                int d = cy - (r.y + r.height);
                if (d >= 0 && d < minDist) {
                    minDist = d;
                }
            }
        }
        return minDist;
    }

    private int rayVerticalDown(int cx, int cy, Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground, int panelHeight) {
        int minDist = panelHeight - cy;
        Rectangle[] rects = collectWorldRects(obstacle, platforms, ground);
        for (Rectangle r : rects) {
            if (cx >= r.x && cx <= r.x + r.width && r.y >= cy) {
                int d = r.y - cy;
                if (d >= 0 && d < minDist) {
                    minDist = d;
                }
            }
        }
        return minDist;
    }

    private Rectangle[] collectWorldRects(Obstacle obstacle, ArrayList<Platform> platforms, Rectangle ground) {
        int n = 2 + platforms.size();
        Rectangle[] out = new Rectangle[n];
        out[0] = obstacle.getBounds();
        out[1] = ground;
        for (int i = 0; i < platforms.size(); i++) {
            out[2 + i] = platforms.get(i).getBounds();
        }
        return out;
    }

    private int encodeState(Player player) {
        int binFeet = binDistance(distFeetAhead);
        int binMid = binDistance(distMidAhead);
        int binHead = binDistance(distHeadAhead);
        int minDiag = Math.min(distDiagDownAhead, distDiagUpAhead);
        int binDiag = binDistance(minDiag);
        int g = player.onGround ? 1 : 0;
        return binFeet * 128 + binMid * 32 + binHead * 8 + binDiag * 2 + g;
    }

    private int binDistance(int distPixels) {
        if (distPixels > 220) {
            return 0;
        }
        if (distPixels > 120) {
            return 1;
        }
        if (distPixels > 55) {
            return 2;
        }
        return 3;
    }

    private double maxQ(int state) {
        double m = qTable[state][0];
        for (int a = 1; a < NUM_ACTIONS; a++) {
            if (qTable[state][a] > m) {
                m = qTable[state][a];
            }
        }
        return m;
    }

    private int epsilonGreedy(int state, boolean onGround) {
        if (random.nextDouble() < epsilon) {
            return randomValidAction(onGround);
        }
        return bestAction(state, onGround);
    }

    private int randomValidAction(boolean onGround) {
        for (int tries = 0; tries < 12; tries++) {
            int a = random.nextInt(NUM_ACTIONS);
            if (a != ACTION_JUMP || onGround) {
                return a;
            }
        }
        return ACTION_RIGHT;
    }

    private int bestAction(int state, boolean onGround) {
        int best = ACTION_RIGHT;
        double bestVal = Double.NEGATIVE_INFINITY;
        for (int a = 0; a < NUM_ACTIONS; a++) {
            if (a == ACTION_JUMP && !onGround) {
                continue;
            }
            double v = qTable[state][a];
            if (v > bestVal) {
                bestVal = v;
                best = a;
            }
        }
        return best;
    }

    private Control actionToControl(int action, boolean onGround) {
        Control c = new Control();
        if (action == ACTION_LEFT) {
            c.left = true;
        } else if (action == ACTION_RIGHT) {
            c.right = true;
        } else {
            // Jump only (no default right). Otherwise the agent cannot jump in place or jump while
            // moving left — e.g. stuck under a platform with the goal above.
            if (onGround) {
                c.jump = true;
            }
        }
        return c;
    }

    public double getAverageQ() {
        double sum = 0;
        for (int s = 0; s < NUM_STATES; s++) {
            for (int a = 0; a < NUM_ACTIONS; a++) {
                sum += qTable[s][a];
            }
        }
        return sum / (NUM_STATES * NUM_ACTIONS);
    }
}
