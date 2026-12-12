package com.factorysim.ui;

import com.factorysim.core.clock.SimClock;
import com.factorysim.ui.tab1.InboundTabPanel;
import com.factorysim.ui.tab2.FulfillmentTabPanel;
import com.factorysim.ui.tab3.CityTabPanel;
import com.factorysim.ui.tab4.PipelineDashboardTab;

import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;

/**
 * Main 1440x860 (min 1280x720) 4-tab desktop window. Owned by Member 1.
 */
public class MainFrame extends JFrame {
    private final TopControlBar topBar = new TopControlBar();
    private final StatusFooterBar footerBar = new StatusFooterBar();
    private final SimClock uiClock = new SimClock();
    private final Timer simTimer;

    public MainFrame() {
        super("Smart Factory-to-City Logistics Simulator — DSA Final Project");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1440, 860);
        setMinimumSize(new Dimension(1280, 720));
        setLayout(new BorderLayout());

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("1. Inbound & Shelves (M1)", new InboundTabPanel());
        tabs.addTab("2. Picking & Loading (M2)", new FulfillmentTabPanel());
        tabs.addTab("3. City Routing & Traffic (M3)", new CityTabPanel());
        tabs.addTab("4. Pipeline & Benchmarks", new PipelineDashboardTab());

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        add(footerBar, BorderLayout.SOUTH);

        simTimer = new Timer(100, e -> stepSimulationTick());
        wireControlListeners();

        setLocationRelativeTo(null);
    }

    private void wireControlListeners() {
        topBar.getPlayPauseBtn().addActionListener(e -> {
            if (simTimer.isRunning()) {
                simTimer.stop();
                topBar.getPlayPauseBtn().setText("Play");
            } else {
                updateTimerDelay();
                simTimer.start();
                topBar.getPlayPauseBtn().setText("Pause");
            }
        });

        topBar.getStepBtn().addActionListener(e -> {
            if (simTimer.isRunning()) {
                simTimer.stop();
                topBar.getPlayPauseBtn().setText("Play");
            }
            stepSimulationTick();
        });

        topBar.getResetBtn().addActionListener(e -> {
            simTimer.stop();
            topBar.getPlayPauseBtn().setText("Play");
            uiClock.reset();
            topBar.updateTick(0);
            footerBar.setCursorStatus("Simulation reset | Ready");
        });

        topBar.getSpeedSlider().addChangeListener(e -> updateTimerDelay());
    }

    private void updateTimerDelay() {
        int ticksPerSec = Math.max(1, topBar.getSpeedSlider().getValue());
        simTimer.setDelay(Math.max(16, 1000 / ticksPerSec));
    }

    private void stepSimulationTick() {
        int tick = uiClock.nextTick();
        topBar.updateTick(tick);
    }
}
