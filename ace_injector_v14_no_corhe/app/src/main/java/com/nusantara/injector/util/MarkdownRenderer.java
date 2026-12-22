package com.nusantara.injector.util;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.view.View;

/**
 * Small Markdown renderer for the ASPIRE AI chat.
 *
 * The model answers in Markdown (bold, lists, code fences, links). Rendering it
 * as plain text left literal ** and # on screen, so this turns the common subset
 * into spans. No third-party dependency: it only uses framework spans, which
 * keeps the APK small and avoids another library that needs AndroidX alignment.
 *
 * Supported: **bold**, __bold__, *italic*, _italic_, `code`, ~~strike~~,
 * [text](url), # headings, - / * / + bullets, 1. numbered lists, > quotes,
 * ``` fenced code blocks ``` and --- rules.
 */
public final class MarkdownRenderer {

    private static final int CODE_BG = 0x14000000;
    private static final int CODE_FG = 0xFF1B5E20;
    private static final int LINK_FG = 0xFF1565C0;
    private static final int QUOTE_FG = 0xFF5F6368;

    private MarkdownRenderer() {
    }

    public static CharSequence render(String markdown) {
        return render(markdown, Color.BLACK);
    }

    public static CharSequence render(String markdown, int baseColor) {
        if (markdown == null || markdown.isEmpty()) {
            return "";
        }
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        boolean inCode = false;
        StringBuilder code = new StringBuilder();

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();

            if (trimmed.startsWith("```")) {
                if (inCode) {
                    appendCodeBlock(out, code.toString());
                    code.setLength(0);
                    inCode = false;
                } else {
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                if (code.length() > 0) {
                    code.append('\n');
                }
                code.append(line);
                continue;
            }

            if (trimmed.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                continue;
            }

            if (isRule(trimmed)) {
                int start = out.length();
                out.append("\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");
                out.setSpan(new ForegroundColorSpan(0xFFBDBDBD), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append('\n');
                continue;
            }

            int headingLevel = headingLevel(trimmed);
            if (headingLevel > 0) {
                String text = trimmed.substring(headingLevel).trim();
                int start = out.length();
                appendInline(out, text, baseColor);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(headingLevel == 1 ? 1.28f : headingLevel == 2 ? 1.16f : 1.06f),
                        start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append('\n');
                continue;
            }

            if (trimmed.startsWith(">")) {
                String text = trimmed.substring(1).trim();
                int start = out.length();
                appendInline(out, text, baseColor);
                out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(QUOTE_FG), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new LeadingMarginSpan.Standard(28), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append('\n');
                continue;
            }

            if (isBullet(trimmed)) {
                String text = trimmed.substring(1).trim();
                int start = out.length();
                out.append("\u2022  ");
                appendInline(out, text, baseColor);
                out.setSpan(new LeadingMarginSpan.Standard(20), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append('\n');
                continue;
            }

            int ordered = orderedListMarker(trimmed);
            if (ordered > 0) {
                String number = trimmed.substring(0, ordered);
                String text = trimmed.substring(ordered).trim();
                int start = out.length();
                out.append(number).append(' ');
                appendInline(out, text, baseColor);
                out.setSpan(new LeadingMarginSpan.Standard(20), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.append('\n');
                continue;
            }

            appendInline(out, line, baseColor);
            out.append('\n');
        }

        if (inCode && code.length() > 0) {
            appendCodeBlock(out, code.toString());
        }
        while (out.length() > 1 && out.charAt(out.length() - 1) == '\n'
                && out.charAt(out.length() - 2) == '\n') {
            out.delete(out.length() - 1, out.length());
        }
        return out;
    }

    private static boolean isRule(String line) {
        if (line.length() < 3) {
            return false;
        }
        char first = line.charAt(0);
        if (first != '-' && first != '*' && first != '_') {
            return false;
        }
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c != first && c != ' ') {
                return false;
            }
        }
        return true;
    }

    private static int headingLevel(String line) {
        int level = 0;
        while (level < line.length() && level < 6 && line.charAt(level) == '#') {
            level++;
        }
        if (level > 0 && level < line.length() && line.charAt(level) == ' ') {
            return level;
        }
        return 0;
    }

    private static boolean isBullet(String line) {
        if (line.length() < 2) {
            return false;
        }
        char c = line.charAt(0);
        return (c == '-' || c == '*' || c == '+') && line.charAt(1) == ' ';
    }

    private static int orderedListMarker(String line) {
        int i = 0;
        while (i < line.length() && Character.isDigit(line.charAt(i))) {
            i++;
        }
        if (i > 0 && i < line.length() && (line.charAt(i) == '.' || line.charAt(i) == ')')
                && i + 1 < line.length() && line.charAt(i + 1) == ' ') {
            return i + 1;
        }
        return 0;
    }

    private static void appendCodeBlock(SpannableStringBuilder out, String code) {
        if (code.isEmpty()) {
            return;
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        int start = out.length();
        out.append(code);
        if (out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
        int end = out.length();
        out.setSpan(new TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new BackgroundColorSpan(CODE_BG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(CODE_FG), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new LeadingMarginSpan.Standard(16), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Single pass inline scanner: no nested emphasis, which is enough for chat. */
    private static void appendInline(SpannableStringBuilder out, String text, int baseColor) {
        int i = 0;
        int length = text.length();
        while (i < length) {
            char c = text.charAt(i);

            if (c == '`') {
                int close = text.indexOf('`', i + 1);
                if (close > i) {
                    int start = out.length();
                    out.append(text, i + 1, close);
                    out.setSpan(new TypefaceSpan("monospace"), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(CODE_BG), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(CODE_FG), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 1;
                    continue;
                }
            }

            if (c == '*' && i + 1 < length && text.charAt(i + 1) == '*') {
                int close = text.indexOf("**", i + 2);
                if (close > i) {
                    int start = out.length();
                    appendInline(out, text.substring(i + 2, close), baseColor);
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 2;
                    continue;
                }
            }

            if (c == '_' && i + 1 < length && text.charAt(i + 1) == '_') {
                int close = text.indexOf("__", i + 2);
                if (close > i) {
                    int start = out.length();
                    appendInline(out, text.substring(i + 2, close), baseColor);
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 2;
                    continue;
                }
            }

            if (c == '~' && i + 1 < length && text.charAt(i + 1) == '~') {
                int close = text.indexOf("~~", i + 2);
                if (close > i) {
                    int start = out.length();
                    out.append(text, i + 2, close);
                    out.setSpan(new StrikethroughSpan(), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 2;
                    continue;
                }
            }

            if (c == '*') {
                int close = text.indexOf('*', i + 1);
                if (close > i + 1) {
                    int start = out.length();
                    out.append(text, i + 1, close);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 1;
                    continue;
                }
            }

            if (c == '_') {
                int close = text.indexOf('_', i + 1);
                if (close > i + 1) {
                    int start = out.length();
                    out.append(text, i + 1, close);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = close + 1;
                    continue;
                }
            }

            if (c == '[') {
                int mid = text.indexOf("](", i + 1);
                int end = mid > 0 ? text.indexOf(')', mid + 2) : -1;
                if (mid > 0 && end > mid) {
                    String label = text.substring(i + 1, mid);
                    final String url = text.substring(mid + 2, end);
                    int start = out.length();
                    out.append(label);
                    out.setSpan(new ClickableSpan() {
                        @Override
                        public void onClick(View widget) {
                            LinkOpener.open(widget.getContext(), url);
                        }
                    }, start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new ForegroundColorSpan(LINK_FG), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new UnderlineSpan(), start, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }

            out.append(c);
            i++;
        }
    }
}
