package com.factorysim.ui.tab4;

import com.factorysim.core.metrics.BenchmarkRunner;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [M1-5.1] Tab 4 unified pipeline & SwingWorker benchmark runner (zero UI freezes).
 */
public class PipelineDashboardTab extends JPanel {
    private final JTextArea csvOutput = new JTextArea(12, 80);
    private final BenchmarkChartPanel chartPanel = new BenchmarkChartPanel();
    private final JLabel statusLabel = new JLabel("Status: Idle");

    public PipelineDashboardTab() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        JButton runBenchBtn = new JButton("Run Part 1 Benchmark Suite (CSV)");
        top.add(runBenchBtn);
        top.add(statusLabel);

        csvOutput.setEditable(false);

        add(top, BorderLayout.NORTH);
        add(chartPanel, BorderLayout.CENTER);
        add(new JScrollPane(csvOutput), BorderLayout.SOUTH);

        runBenchBtn.addActionListener(e -> runBenchmarkInBackground(runBenchBtn));
    }

    private void runBenchmarkInBackground(JButton btn) {
        btn.setEnabled(false);
        statusLabel.setText("Status: Running seeded benchmarks in SwingWorker...");
        csvOutput.setText("");

        SwingWorker<Path, Void> worker = new SwingWorker<>() {
            @Override
            protected Path doInBackground() throws Exception {
                BenchmarkRunner runner = new BenchmarkRunner(42L);
                return runner.runPart1Suite(Path.of("benchmarks/results/part1_benchmark.csv"));
            }

            @Override
            protected void done() {
                try {
                    Path csvPath = get();
                    List<String> lines = Files.readAllLines(csvPath);
                    csvOutput.setText(String.join("\n", lines));

                    Map<String, Double> chartData = new LinkedHashMap<>();
                    for (String line : lines) {
                        if (line.startsWith("P1-Pack,") && line.contains(",5000,")) {
                            String[] cols = line.split(",");
                            if (cols.length >= 9) {
                                chartData.put(cols[1], Double.parseDouble(cols[8]));
                            }
                        }
                    }
                    chartPanel.setChartData("Part 1 Weighted Pick Distance (N=5,000 Crates, Seed=42)", chartData);
                    statusLabel.setText("Status: Done -> " + csvPath);
                } catch (Exception ex) {
                    statusLabel.setText("Status: Failed — " + ex.getMessage());
                } finally {
                    btn.setEnabled(true);
                }
            }
        };
        worker.execute();
    }
}
