package com.nusantara.injector.util;

/**
 * Legacy screen colours, extracted from scattered colour literals across
 * the older screens. Every constant mirrors the same-value hex_* resource
 * in values/colors.xml — the single file where colour values live.
 * The new ACE screens do NOT use these: they resolve the semantic theme
 * tokens (AceUi.txt / .mut / .accent / ...).
 */
public final class AceColors {
    private AceColors() {}

    public static final int hex_ffffcd50 = 0xFFFFCD50; // gold
    public static final int hex_ff3ddc84 = 0xFF3DDC84; // green

    public static final int hex_4422ffff = 0x4422FFFF;
    public static final int hex_cc000000 = 0xCC000000;
    public static final int hex_ff026600 = 0xFF026600;
    public static final int hex_ff03a300 = 0xFF03A300;
    public static final int hex_ff04a300 = 0xFF04A300;
    public static final int hex_ff04d000 = 0xFF04D000;
    public static final int hex_ff111827 = 0xFF111827;
    public static final int hex_ff1d4ed8 = 0xFF1D4ED8;
    public static final int hex_ff6b7280 = 0xFF6B7280;
    public static final int hex_ff7f1d1d = 0xFF7F1D1D;
    public static final int hex_ffdc2626 = 0xFFDC2626;
    public static final int hex_ffe5e7eb = 0xFFE5E7EB;
}
