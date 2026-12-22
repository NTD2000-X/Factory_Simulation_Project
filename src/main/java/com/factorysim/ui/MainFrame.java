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
 * Synchronizes TopControlBar (Play/Pause, Step +1, Reset, Speed, Seed, Mode, Tick, Validator)
 * cleanly with whichever tab is active, and auto-pauses cleanly when a tab finishes its run.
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
        cityTab.setOnTickChanged(t -> {
            if (tabs.getSelectedIndex() == 2) {
                topBar.updateTick(t);
                topBar.setValidatorStatus(cityTab.getLastValidatorStatus());
            }
        });

        topBar.getPlayPauseBtn().addActionListener(e -> {
            int activeTab = tabs.getSelectedIndex();
            if (activeTab == 3) {
                footerBar.setCursorStatus("Tab 4 uses its 'Run Benchmark Suite' buttons (no tick loop).");
                return;
            }
            if (simTimer.isRunning()) {
                stopGlobalPlay("Paused");
            } else {
                updateTimerDelay();
                simTimer.start();
                topBar.getPlayPauseBtn().setText("Pause");
                footerBar.setCursorStatus("Running active tab: " + tabs.getTitleAt(activeTab));
            }
        });

        topBar.getStepBtn().addActionListener(e -> {
            if (simTimer.isRunning()) {
                stopGlobalPlay("Stepped +1");
            }
            stepSimulationTick();
        });

        topBar.getResetBtn().addActionListener(e -> {
            stopGlobalPlay("Simulation reset | Ready");
            uiClock.reset();
            topBar.updateTick(0);
            int activeTab = tabs.getSelectedIndex();
            if (activeTab == 0) inboundTab.resetFromTopBar();
            else if (activeTab == 1) fulfillmentTab.resetFromTopBar();
            else if (activeTab == 2) cityTab.resetFromTopBar();
            refreshTopValidatorForActiveTab();
        });

        topBar.getSpeedSlider().addChangeListener(e -> updateTimerDelay());

        topBar.getSeedSpinner().addChangeListener(e -> {
            long seed = ((Number) topBar.getSeedSpinner().getValue()).longValue();
            footerBar.setSeed(seed);
            inboundTab.setSeed(seed);
            pipelineTab.setSeedFromTopBar(seed);
        });

        topBar.getRbProposed().addActionListener(e -> applyAlgorithmMode(true));
        topBar.getRbBaseline().addActionListener(e -> applyAlgorithmMode(false));
        topBar.getRbCompare().addActionListener(e -> applyAlgorithmMode(true));

        tabs.addChangeListener(e -> {
            if (simTimer.isRunning()) {
                stopGlobalPlay("Switched tab — paused");
            }
            refreshTopValidatorForActiveTab();
        });
    }

    private void stopGlobalPlay(String statusMsg) {
        simTimer.stop();
        topBar.getPlayPauseBtn().setText("Play");
        footerBar.setCursorStatus(statusMsg);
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

    private void refreshTopValidatorForActiveTab() {
        int idx = tabs.getSelectedIndex();
        if (idx == 0) {
            var rep = inboundTab.getLastValidationReport();
            topBar.setValidatorStatus(rep == null ? "VALIDATOR: READY"
                    : (rep.isValid() ? "VALIDATOR: PASS (0)" : "VALIDATOR: FAIL (" + rep.getViolations().size() + ")"));
        } else if (idx == 1) {
            topBar.setValidatorStatus(fulfillmentTab.getLastValidatorStatus());
        } else if (idx == 2) {
            topBar.setValidatorStatus(cityTab.getLastValidatorStatus());
        } else {
            topBar.setValidatorStatus("VALIDATOR: READY");
        }
    }

    private void stepSimulationTick() {
        int activeTab = tabs.getSelectedIndex();
        if (activeTab == 3) {
            stopGlobalPlay("Tab 4 ready — click a Benchmark button to run.");
            return;
        }
        if (activeTab == 0) {
            inboundTab.stepFromTopBar();
            int tick = uiClock.nextTick();
            topBar.updateTick(tick);
            if (!inboundTab.hasPendingCrates() && simTimer.isRunning()) {
                stopGlobalPlay("Tab 1 queue completed!");
            }
        } else if (activeTab == 1) {
            fulfillmentTab.stepFromTopBar();
            topBar.updateTick(fulfillmentTab.getStandaloneTick());
            if (!fulfillmentTab.hasActiveWork() && simTimer.isRunning()) {
                stopGlobalPlay("Tab 2 picking completed or paused!");
            }
        } else if (activeTab == 2) {
            cityTab.stepFromTopBar();
            if (!cityTab.hasActiveWork() && simTimer.isRunning()) {
                stopGlobalPlay("Tab 3 city run completed or boxed in!");
            }
        }
        refreshTopValidatorForActiveTab();
    }
}
