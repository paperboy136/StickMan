import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/**
 * Entry point.
 * Creates the window (JFrame), a toolbar with AI and goal-target toggles, and the game panel.
 */
public class Main {

    public static void main(String[] args) {
        // Swing apps should start on the Event Dispatch Thread (EDT).
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Stickman Platform Game");

            GamePanel gamePanel = new GamePanel();

            JButton aiButton = new JButton();
            aiButton.setFocusable(false); // keep keyboard focus on the game for A/D/Space

            Runnable updateAiButtonText = () -> aiButton.setText(
                    gamePanel.isAiMode()
                            ? "AI: ON — learning obstacles (click to stop)"
                            : "AI: OFF — click to learn & play (Q-learning)"
            );

            gamePanel.setOnAiModeChanged(updateAiButtonText);
            updateAiButtonText.run();

            aiButton.addActionListener(e -> {
                gamePanel.setAiMode(!gamePanel.isAiMode());
                gamePanel.requestFocusInWindow();
            });

            JButton goalTargetButton = new JButton();
            goalTargetButton.setFocusable(false);

            Runnable updateGoalButtonText = () -> {
                boolean top = gamePanel.isTopGoalTarget();
                goalTargetButton.setText(top ? "Win target: TOP" : "Win target: GROUND");
                goalTargetButton.setToolTipText(
                        top
                                ? "Victory at the green goal on the upper platform. Click to use the ground goal."
                                : "Victory at the green goal on the right. Click to use the upper platform goal."
                );
            };

            gamePanel.setOnGoalTargetChanged(updateGoalButtonText);
            updateGoalButtonText.run();

            goalTargetButton.addActionListener(e -> {
                gamePanel.setTopGoalTarget(!gamePanel.isTopGoalTarget());
                gamePanel.requestFocusInWindow();
            });

            JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));
            topBar.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
            topBar.add(aiButton);
            topBar.add(goalTargetButton);

            JPanel root = new JPanel(new BorderLayout());
            root.add(topBar, BorderLayout.NORTH);
            root.add(gamePanel, BorderLayout.CENTER);

            frame.setContentPane(root);

            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setResizable(false);
            frame.setVisible(true);

            gamePanel.requestFocusInWindow();
        });
    }
}
