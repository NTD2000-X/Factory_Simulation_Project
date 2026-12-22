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
 * Plots the clean non-saturated N=1,000 weighted pick distance comparison (-35.7% vs. First-Fit)
 * and supports both Part 1 and full 3-stage seeded benchmark suites.
 */
public class PipelineDashboardTab extends JPanel {
    private final JTextArea csvOutput = new JTextArea(12, 80);
    private final BenchmarkChartPanel chartPanel = new BenchmarkChartPanel();
    private final JLabel statusLabel = new JLabel("Status: Idle");
    private long activeSeed = 42L;

    public PipelineDashboardTab() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        JButton runPart1Btn = new JButton("Run Part 1 Benchmark Suite (CSV)");
        JButton runAllBtn = new JButton("Run Full 3-Stage Benchmark Suite (Parts 1-3)");
        top.add(runPart1Btn);
        top.add(runAllBtn);
        top.add(statusLabel);

        csvOutput.setEditable(false);

        add(top, BorderLayout.NORTH);
        add(chartPanel, BorderLayout.CENTER);
        add(new JScrollPane(csvOutput), BorderLayout.SOUTH);

        runPart1Btn.addActionListener(e -> runBenchmarkInBackground(runPart1Btn, runAllBtn, false));
        runAllBtn.addActionListener(e -> runBenchmarkInBackground(runPart1Btn, runAllBtn, true));
    }

    public void setSeedFromTopBar(long seed) {
        this.activeSeed = seed;
    }

    private void runBenchmarkInBackground(JButton btn1, JButton btnAll, boolean fullAllStages) {
        btn1.setEnabled(false);
        btnAll.setEnabled(false);
        statusLabel.setText(fullAllStages
                ? "Status: Running full Parts 1-3 seeded benchmarks (Seed=" + activeSeed + ")..."
                : "Status: Running Part 1 seeded benchmarks (Seed=" + activeSeed + ")...");
        csvOutput.setText("");

        SwingWorker<Path, Void> worker = new SwingWorker<>() {
            @Override
            protected Path doInBackground() throws Exception {
                BenchmarkRunner runner = new BenchmarkRunner(activeSeed);
                return fullAllStages
                        ? runner.runAll(false)
                        : runner.runPart1Suite(Path.of("benchmarks/results/part1_benchmark.csv"));
            }

            @Override
            protected void done() {
                try {
                    Path csvPath = get();
                    List<String> lines = Files.readAllLines(csvPath);
                    csvOutput.setText(String.join("\n", lines));

                    Map<String, Double> chartData = new LinkedHashMap<>();
                    for (String line : lines) {
                        if (line.startsWith("P1-Pack,") && line.contains(",1000,")) {
                            String[] cols = line.split(",");
                            if (cols.length >= 9) {
                                chartData.put(cols[1], Double.parseDouble(cols[8]));
                            }
                        }
                    }
                    chartPanel.setChartData(
                            "Part 1 Weighted Pick Distance (N=1,000 Crates, S=200 Shelves, Seed=" + activeSeed + ")",
                            chartData
                    );
                    statusLabel.setText("Status: Done (" + (lines.size() - 1) + " rows) -> " + csvPath);
                } catch (Exception ex) {
                    statusLabel.setText("Status: Failed — " + ex.getMessage());
                } finally {
                    btn1.setEnabled(true);
                    btnAll.setEnabled(true);
                }
            }
        };
        worker.execute();
    }
}
