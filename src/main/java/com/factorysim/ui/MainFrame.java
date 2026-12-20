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
 * Wires TopControlBar playback, seed, speed, and Proposed/Baseline mode to the active tab.
 */
public class MainFrame extends JFrame {
    private final TopControlBar topBar = new TopControlBar();
    private final StatusFooterBar footerBar = new StatusFooterBar();
    private final SimClock uiClock = new SimClock();
    private final JTabbedPane tabs = new JTabbedPane();

    private final InboundTabPanel inboundTab = new InboundTabPanel();
    private final FulfillmentTabPanel fulfillmentTab = new FulfillmentTabPanel();
    private final CityTabPanel cityTab = new CityTabPanel();
    private final PipelineDashboardTab pipelineTab = new PipelineDashboardTab();
    private final Timer simTimer;

    public MainFrame() {
        super("Smart Factory-to-City Logistics Simulator — DSA Final Project");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1440, 860);
        setMinimumSize(new Dimension(1280, 720));
        setLayout(new BorderLayout());

        tabs.addTab("1. Inbound & Shelves (M1)", inboundTab);
        tabs.addTab("2. Picking & Loading (M2)", fulfillmentTab);
        tabs.addTab("3. City Routing & Traffic (M3)", cityTab);
        tabs.addTab("4. Pipeline & Benchmarks", pipelineTab);

        add(topBar, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
        add(footerBar, BorderLayout.SOUTH);

        simTimer = new Timer(120, e -> stepSimulationTick());
        wireControlListeners();

        setLocationRelativeTo(null);
    }

    private void wireControlListeners() {
        topBar.getPlayPauseBtn().addActionListener(e -> {
            if (simTimer.isRunning()) {
                simTimer.stop();
                topBar.getPlayPauseBtn().setText("Play");
                footerBar.setCursorStatus("Paused at tick " + uiClock.currentTick());
            } else {
                updateTimerDelay();
                simTimer.start();
                topBar.getPlayPauseBtn().setText("Pause");
                footerBar.setCursorStatus("Running active tab: " + tabs.getTitleAt(tabs.getSelectedIndex()));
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
            topBar.setValidatorStatus("VALIDATOR: READY");
            int activeTab = tabs.getSelectedIndex();
            if (activeTab == 0) inboundTab.resetFromTopBar();
            else if (activeTab == 1) fulfillmentTab.resetFromTopBar();
            else if (activeTab == 2) cityTab.resetFromTopBar();
            footerBar.setCursorStatus("Simulation reset | Ready");
        });

        topBar.getSpeedSlider().addChangeListener(e -> updateTimerDelay());

        topBar.getSeedSpinner().addChangeListener(e -> {
            long seed = ((Number) topBar.getSeedSpinner().getValue()).longValue();
            footerBar.setSeed(seed);
            inboundTab.setSeed(seed);
        });

        topBar.getRbProposed().addActionListener(e -> applyAlgorithmMode(true));
        topBar.getRbBaseline().addActionListener(e -> applyAlgorithmMode(false));
        topBar.getRbCompare().addActionListener(e -> applyAlgorithmMode(true));
    }

    private void applyAlgorithmMode(boolean proposed) {
        inboundTab.setAlgorithmModeFromTopBar(proposed);
        fulfillmentTab.setAlgorithmModeFromTopBar(proposed);
        cityTab.setAlgorithmModeFromTopBar(proposed);
        footerBar.setCursorStatus("Global mode switched to: " + (proposed ? "Proposed (Optimized DSA)" : "Baseline (Naive)"));
    }

    private void updateTimerDelay() {
        int ticksPerSec = Math.max(1, topBar.getSpeedSlider().getValue());
        int delayMs = Math.max(25, 1000 / ticksPerSec);
        simTimer.setDelay(delayMs);
        inboundTab.setAnimationDelayMs(delayMs);
    }

    private void stepSimulationTick() {
        int tick = uiClock.nextTick();
        topBar.updateTick(tick);
        int activeTab = tabs.getSelectedIndex();
        if (activeTab == 0) {
            inboundTab.stepFromTopBar();
            var rep = inboundTab.getLastValidationReport();
            if (rep != null) {
                topBar.setValidatorStatus(rep.isValid() ? "VALIDATOR: PASS" : "VALIDATOR: FAIL (" + rep.getViolations().size() + ")");
            }
        } else if (activeTab == 1) {
            fulfillmentTab.stepFromTopBar();
        } else if (activeTab == 2) {
            cityTab.stepFromTopBar();
        }
    }
}
