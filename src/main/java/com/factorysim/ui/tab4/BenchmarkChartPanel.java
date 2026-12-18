package com.factorysim.ui.tab4;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * [M1-5.1] Lightweight Java2D bar chart panel for Tab 4 benchmark comparisons.
 */
public class BenchmarkChartPanel extends JPanel {
    private String title = "Part 1 Weighted Pick Distance Comparison";
    private final Map<String, Double> data = new LinkedHashMap<>();

    public BenchmarkChartPanel() {
        setBackground(Color.WHITE);
    }

    public void setChartData(String title, Map<String, Double> values) {
        this.title = title;
        this.data.clear();
        this.data.putAll(values);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();
        g2.setColor(new Color(0x0F172A));
        g2.setFont(new Font("SansSerif", Font.BOLD, 14));
        g2.drawString(title, 20, 28);

        if (data.isEmpty()) {
            g2.setFont(new Font("SansSerif", Font.PLAIN, 12));
            g2.setColor(new Color(0x64748B));
            g2.drawString("Click 'Run Part 1 Benchmark Suite' to generate live CSV metrics and chart.", 20, 60);
            return;
        }

        double maxVal = data.values().stream().mapToDouble(Double::doubleValue).max().orElse(1.0);
        if (maxVal <= 0) maxVal = 1.0;

        int barCount = data.size();
        int chartLeft = 40;
        int chartTop = 55;
        int chartHeight = Math.max(80, h - 110);
        int chartWidth = Math.max(200, w - 80);
        int slotW = chartWidth / barCount;
        int barW = Math.max(24, Math.min(80, slotW - 24));

        Color[] palette = {new Color(0x64748B), new Color(0x0F766E), new Color(0x2563EB), new Color(0xD97706)};
        int i = 0;
        for (Map.Entry<String, Double> e : data.entrySet()) {
            double val = e.getValue();
            int barH = (int) ((val / maxVal) * chartHeight);
            int x = chartLeft + i * slotW + (slotW - barW) / 2;
            int y = chartTop + (chartHeight - barH);

            g2.setColor(palette[i % palette.length]);
            g2.fillRect(x, y, barW, barH);
            g2.setColor(new Color(0x0F172A));
            g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g2.drawString(String.format("%.1f", val), x, y - 6);
            g2.drawString(e.getKey(), x, chartTop + chartHeight + 18);
            i++;
        }
    }
}
