package fluidswap;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Launches the windowed game. Pass {@code --debug} (see {@code debug.sh}) to
 * draw every collision hitbox and trigger region over the scene.
 */
public final class Main {
    public static void main(String[] args) {
        boolean debug = java.util.Arrays.asList(args).contains("--debug");
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame(debug ? "Fluid Swap [DEBUG: hitboxes]" : "Fluid Swap");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            GamePanel panel = new GamePanel(0, debug);
            frame.add(panel);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setResizable(true);
            frame.setVisible(true);
            panel.requestFocusInWindow();
        });
    }
}
