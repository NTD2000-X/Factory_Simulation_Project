package com.factorysim.ui;

import com.factorysim.ui.tab1.InboundTabPanel;
import com.factorysim.ui.tab2.FulfillmentTabPanel;
import com.factorysim.ui.tab3.CityTabPanel;
import com.factorysim.ui.tab4.PipelineDashboardTab;

import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import java.awt.BorderLayout;
import java.awt.Dimension;

/**
 * Main 1440x860 (min 1280x720) 4-tab desktop window. Owned by Member 1.
 */
public class MainFrame extends JFrame {
    public MainFrame() {
        super("Smart Factory-to-City Logistics Simulator — DSA Final Project");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1440, 860);
        setMinimumSize(new Dimension(1280, 720));
        setLayout(new BorderLayout());

        TopControlBar topBar = new TopControlBar();
        StatusFooterBar footerBar = new StatusFooterBar();

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("1. Inbound & Shelves (M1)", new InboundTabPanel());
        tabs.addTab("2. Picking & Loading (M2)", new FulfillmentTabPanel());
        tabs.addTab("3. City Routing & Traffic (M3)", new CityTabPanel());
        tabs.addTab("4. Pipeline & Benchmarks", new PipelineDashboardTab());

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        add(footerBar, BorderLayout.SOUTH);

        setLocationRelativeTo(null);
    }
}
