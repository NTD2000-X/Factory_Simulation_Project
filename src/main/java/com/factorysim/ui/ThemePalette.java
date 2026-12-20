package com.factorysim.ui;

import java.awt.Color;

/** Colorblind-safe unified visual palette matching Section 2.3 of the Master Plan. */
public final class ThemePalette {
    private ThemePalette() {}

    public static final Color CANVAS_BG     = new Color(0xF8FAFC);
    public static final Color GRID_LINE     = new Color(0xE2E8F0);
    public static final Color BORDER        = new Color(0xCBD5E1);
    public static final Color NAVY          = new Color(0x1B365D);

    public static final Color M1_TEAL       = new Color(0x0F766E);
    public static final Color M2_AMBER      = new Color(0xD97706);
    public static final Color M3_INDIGO     = new Color(0x5B21B6);

    public static final Color ROAD_FREE     = new Color(0x10B981);
    public static final Color ROAD_MOD      = new Color(0xF59E0B);
    public static final Color ROAD_JAM      = new Color(0xEF4444);
    public static final Color TRAM_CYAN     = new Color(0x06B6D4);

    public static final Color SHELF_EMPTY   = new Color(0xE2E8F0);
    public static final Color SHELF_MID     = new Color(0x14B8A6);
    public static final Color SHELF_FULL    = new Color(0x0F766E);
    public static final Color SHELF_BLOCKED = new Color(0x475569);
}
