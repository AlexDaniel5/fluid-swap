package fluidswap;

import java.awt.GraphicsEnvironment;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Launches the windowed game.
 *
 * <ul>
 *   <li>No arguments: opens the level-select menu.</li>
 *   <li>{@code lvl1}, {@code lvl2}, ...: skips the menu and starts that level
 *       (e.g. {@code ./run.sh lvl1}).</li>
 *   <li>{@code --debug} (see {@code debug.sh}): draws every collision hitbox and
 *       trigger region over the scene. F5 reloads the current level's file.</li>
 *   <li>{@code --padcheck}: no window; prints what the gamepad reads, to
 *       check a real pad (see {@link PadCheck}).</li>
 * </ul>
 * The levels are read from {@code levels/levelN.txt} (see {@link Level}).
 * Run from the JAR ({@code ./run.sh jar} builds it), the same options follow
 * {@code java -jar FluidSwap.jar}.
 */
public final class Main {
    public static void main(String[] args) {
        if (Level.COUNT == 0) {
            fail("No level files found: expected level1.txt in "
                    + Level.dir().toAbsolutePath() + " (set -Dfluidswap.levels=<folder> to use another).");
        }
        boolean debug = false;
        int levelIndex = -1; // negative: show the level-select menu
        for (String arg : args) {
            if (arg.equals("--padcheck")) {
                PadCheck.run(System.out);
                return;
            } else if (arg.equals("--debug")) {
                debug = true;
            } else if (arg.matches("lvl[0-9]+")) {
                int n = Integer.parseInt(arg.substring("lvl".length()));
                if (n < 1 || n > Level.COUNT) {
                    usage("no level " + n + " (levels are 1-" + Level.COUNT + ")");
                }
                levelIndex = n - 1;
            } else {
                usage("unknown argument '" + arg + "'");
            }
        }
        final boolean withDebug = debug;
        final int startLevel = levelIndex;
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame(withDebug ? "Fluid Swap [DEBUG: hitboxes]" : "Fluid Swap");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            GamePanel panel = new GamePanel(startLevel, withDebug);
            frame.add(panel);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setResizable(true);
            frame.setVisible(true);
            panel.requestFocusInWindow();
        });
    }

    private static void usage(String problem) {
        System.err.println("Error: " + problem);
        System.err.println("Usage: ./run.sh [lvl1 .. lvl" + Level.COUNT + "] [--debug] | --padcheck"
                + "   (or: java -jar FluidSwap.jar [lvlN] [--debug] | --padcheck)");
        System.exit(2);
    }

    /**
     * Report a problem that stops the game from starting, and exit. Also in a
     * dialog, since a double-clicked JAR has no terminal to print to.
     */
    private static void fail(String problem) {
        System.err.println(problem);
        if (!GraphicsEnvironment.isHeadless()) {
            JOptionPane.showMessageDialog(null, problem, "Fluid Swap", JOptionPane.ERROR_MESSAGE);
        }
        System.exit(1);
    }
}
