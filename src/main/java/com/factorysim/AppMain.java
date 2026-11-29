package com.factorysim;

import com.factorysim.core.metrics.BenchmarkRunner;
import com.factorysim.ui.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Entry point for the Smart Factory-to-City Logistics Simulator.
 * Supports GUI mode (default) and headless CLI --benchmark mode.
 */
public final class AppMain {
    private AppMain() {}

    public static void main(String[] args) {
        boolean benchmarkMode = false;
        long seed = 42L;

        for (int i = 0; i < args.length; i++) {
            if ("--benchmark".equalsIgnoreCase(args[i])) {
                benchmarkMode = true;
            } else if ("--seed".equalsIgnoreCase(args[i]) && i + 1 < args.length) {
                seed = Long.parseLong(args[++i]);
            }
        }

        if (benchmarkMode) {
            BenchmarkRunner runner = new BenchmarkRunner(seed);
            runner.runAll();
            return;
        }

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Fallback to default Swing LookAndFeel
            }
            MainFrame frame = new MainFrame();
            frame.setVisible(true);
        });
    }
}
