package com.factorysim.ui.tab2;

import com.factorysim.core.model.Order;
import com.factorysim.part2.LifoCarLoader;
import com.factorysim.ui.ThemePalette;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;

/**
 * [M2-3.3] 130px bottom visual strip rendering the delivery van's LIFO cargo stack
 * side-by-side: Proposed Reverse-Route Stack (0 rehandles) vs. Order-ID Baseline Stack.
 */
public class LifoStackView extends JPanel {
    private String tripLabel = "No Trip Loaded";
    private LifoCarLoader.LoadingComparison comparison;

    public LifoStackView() {
        setPreferredSize(new Dimension(800, 130));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(ThemePalette.BORDER),
                "Delivery Van LIFO Cargo Stack (Rear Door on Right -> Stop #1 Pops First -> 0 Rehandles)"
        ));
    }

    public void updateComparison(String tripId, LifoCarLoader.LoadingComparison cmp) {
        this.tripLabel = (tripId == null) ? "No Trip Loaded" : tripId;
        this.comparison = cmp;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (comparison == null || comparison.proposedTopToBottom().isEmpty()) {
            g2.setColor(Color.GRAY);
            g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            g2.drawString("Click 'Build & Load Trips' (or finish picking) to visualize Proposed LIFO vs. Order-ID stacks.", 18, 68);
            return;
        }

        // Draw Proposed Row (Top)
        drawStackLane(
                g2,
                16,
                26,
                tripLabel + " Proposed LIFO (Rehandles: " + comparison.proposedRehandles() + ")",
                comparison.proposedTopToBottom(),
                new Color(0xCCFBF1),
                ThemePalette.M1_TEAL
        );

        // Draw Baseline Row (Bottom)
        drawStackLane(
                g2,
                16,
                74,
                "Order-ID Baseline (Rehandles: " + comparison.baselineRehandles() + " | Saved: " + comparison.rehandlesSaved() + ")",
                comparison.baselineTopToBottom(),
                new Color(0xFEF3C7),
                ThemePalette.M2_AMBER
        );
    }

    private void drawStackLane(Graphics2D g2, int x, int y, String label,
                               List<Order> topToBottom, Color fill, Color border) {
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        g2.setColor(ThemePalette.NAVY);
        g2.drawString(label, x, y + 11);

        // Draw boxes left-to-right from Cab Wall (bottom of stack) to Rear Door (top of stack = Stop #1)
        int boxW = 84;
        int boxH = 24;
        int startX = x + 290;
        int count = topToBottom.size();

        for (int idxFromBottom = 0; idxFromBottom < count; idxFromBottom++) {
            Order o = topToBottom.get(count - 1 - idxFromBottom);
            int bx = startX + idxFromBottom * (boxW + 6);
            if (bx + boxW > getWidth() - 16) break;

            g2.setColor(fill);
            g2.fillRoundRect(bx, y - 2, boxW, boxH, 6, 6);
            g2.setColor(border);
            g2.drawRoundRect(bx, y - 2, boxW, boxH, 6, 6);

            g2.setColor(ThemePalette.NAVY);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            String tag = o.getOrderId() + " [N" + o.getDestNodeId() + "]";
            g2.drawString(tag, bx + 5, y + 14);
        }

        int doorX = startX + Math.min(count, 5) * (boxW + 6) + 4;
        if (doorX < getWidth() - 48) {
            g2.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 10));
            g2.setColor(Color.DARK_GRAY);
            g2.drawString("<-- TOP", doorX, y + 14);
        }
    }
}
