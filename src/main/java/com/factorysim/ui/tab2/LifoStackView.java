package com.factorysim.ui.tab2;

import com.factorysim.ui.ThemePalette;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;

/** [M2-3.3] 130px bottom strip rendering each delivery van's physical LIFO parcel stack. */
public class LifoStackView extends JPanel {
    public LifoStackView() {
        setPreferredSize(new Dimension(800, 130));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(ThemePalette.BORDER), "Delivery Van LIFO Cargo Stacks (Stop #1 on Top -> 0 Rehandles)"));
        add(new JLabel("TODO [M2-3.3]: Render stacked boxes per car in reverse delivery order"));
    }
}
