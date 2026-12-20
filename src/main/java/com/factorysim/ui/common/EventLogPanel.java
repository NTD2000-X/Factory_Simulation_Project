package com.factorysim.ui.common;

import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.Font;

public class EventLogPanel extends JScrollPane {
    private final JTextArea area = new JTextArea(10, 22);

    public EventLogPanel() {
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        setViewportView(area);
    }

    public void appendLine(String line) {
        area.append(line + "\n");
        area.setCaretPosition(area.getDocument().getLength());
    }

    public void append(String line) {
        appendLine(line);
    }
}
