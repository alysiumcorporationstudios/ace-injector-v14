package com.nusantara.injector.preference;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroupAdapter;
import androidx.recyclerview.widget.RecyclerView;

import vpn.aceinjector.by.toxicdeemodder.R;

/**
 * Draws each preference category as a rounded card with a gap between cards
 * (the look of the Appearance screen). Call {@link #attach} from onViewCreated.
 */
@android.annotation.SuppressLint("RestrictedApi")
public final class PrefCards {
    private PrefCards() {
    }

    public static void attach(PreferenceFragmentCompat fragment) {
        try {
            RecyclerView rv = fragment.getListView();
            if (rv == null) return;
            fragment.setDivider(null);
            fragment.setDividerHeight(0);
            rv.setVerticalScrollBarEnabled(false);
            rv.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            rv.setClipToPadding(false);
            float d = rv.getResources().getDisplayMetrics().density;
            rv.setPadding((int) (2 * d), 0, (int) (2 * d), (int) (24 * d));
            rv.addItemDecoration(new Decoration(rv.getContext()));
        } catch (Throwable ignored) {
        }
    }

    private static final Object ROOT = new Object();

    @android.annotation.SuppressLint("RestrictedApi")
    private static final class Decoration extends RecyclerView.ItemDecoration {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radius;
        private final int gap;

        Decoration(Context c) {
            float d = c.getResources().getDisplayMetrics().density;
            radius = 20 * d;
            gap = (int) (12 * d);
            paint.setColor(ContextCompat.getColor(c, R.color.surface));
        }

        private static Object group(Preference p) {
            if (p == null) return null;
            if (p instanceof PreferenceCategory) return p;
            if (p.getParent() instanceof PreferenceCategory) return p.getParent();
            return ROOT;
        }

        private static Preference item(RecyclerView rv, int pos) {
            RecyclerView.Adapter<?> a = rv.getAdapter();
            if (!(a instanceof PreferenceGroupAdapter) || pos < 0 || pos >= a.getItemCount()) {
                return null;
            }
            return ((PreferenceGroupAdapter) a).getItem(pos);
        }

        @Override
        public void getItemOffsets(Rect out, View view, RecyclerView rv, RecyclerView.State st) {
            int pos = rv.getChildAdapterPosition(view);
            if (pos == RecyclerView.NO_POSITION) return;
            Object g = group(item(rv, pos));
            Object prev = pos == 0 ? null : group(item(rv, pos - 1));
            if (g != prev) out.top = gap;
        }

        @Override
        public void onDraw(Canvas c, RecyclerView rv, RecyclerView.State st) {
            int n = rv.getChildCount();
            int i = 0;
            while (i < n) {
                View first = rv.getChildAt(i);
                int pos = rv.getChildAdapterPosition(first);
                if (pos == RecyclerView.NO_POSITION) { i++; continue; }
                Object g = group(item(rv, pos));
                int j = i;
                View last = first;
                int lastPos = pos;
                while (j + 1 < n) {
                    View next = rv.getChildAt(j + 1);
                    int np = rv.getChildAdapterPosition(next);
                    if (np == RecyclerView.NO_POSITION || group(item(rv, np)) != g) break;
                    last = next;
                    lastPos = np;
                    j++;
                }
                float top = first.getTop();
                float bottom = last.getBottom();
                if (i == 0 && pos > 0 && group(item(rv, pos - 1)) == g) top = -radius * 2;
                if (j == n - 1 && group(item(rv, lastPos + 1)) == g) bottom = rv.getHeight() + radius * 2;
                rect.set(first.getLeft(), top, first.getRight(), bottom);
                c.drawRoundRect(rect, radius, radius, paint);
                i = j + 1;
            }
        }
    }
}
