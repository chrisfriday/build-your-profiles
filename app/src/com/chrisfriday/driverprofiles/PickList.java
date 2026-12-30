package com.chrisfriday.driverprofiles;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * A pop-up list to pick one of several options from, long or short. It opens with the option in use in view and marked, its rows arriving one after
 * another. A tapped row gives under the finger, the marker springs over to it, and only then does the list close, so the driver sees what they chose.
 */
final class PickList {
    /** The rows come closer together than a screen's own ({@link Motion#stagger}): a long list must not keep the driver waiting. */
    private static final long BEAT_MS = 26, FIRST_MS = 0;
    /** How long the choice is shown before the list goes: the marker's spring is past its peak by then. */
    private static final long SHOWN_MS = 300;

    private PickList() {}

    /**
     * @param chosen the option in use, or -1 for none
     * @param picked told once, when the list has started to close. Not called when it is closed without a choice.
     */
    static void show(ScreenHost host, Context c, String title, String[] options, int chosen, IntConsumer picked) {
        final LinearLayout list = Panels.vertical(c);
        list.setPadding(0, 0, 0, Kit.dp(c, 12));
        final ScrollView scroll = new ScrollView(c);
        scroll.setVerticalFadingEdgeEnabled(true);   // more above or below fades out instead of being cut
        scroll.setFadingEdgeLength(Kit.dp(c, 28));
        scroll.addView(list);
        FrameLayout body = new FrameLayout(c);
        body.setPadding(0, Kit.dp(c, 12), 0, 0);   // clear of the title, where the rows fade out
        body.addView(scroll);

        final Ui.Radio[] radios = new Ui.Radio[options.length];
        final int[] pick = {-1};
        final AlertDialog[] up = new AlertDialog[1];
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Kit.dp(c, 60));
            row.setPadding(Kit.dp(c, 24), 0, Kit.dp(c, 24), 0);
            row.setBackground(Panels.pressed(Ui.mix(Colors.OVERLAY, Colors.TEXT, 0.08f)));
            row.setContentDescription(options[i]);
            row.setSelected(i == chosen);
            radios[i] = new Ui.Radio(c);
            radios[i].setOn(i == chosen, false);
            row.addView(radios[i], new LinearLayout.LayoutParams(Kit.dp(c, 28), Kit.dp(c, 28)));
            TextView t = Kit.text(c, options[i], 20, Colors.TEXT, false);
            t.setPaddingRelative(Kit.dp(c, 18), 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            Motion.press(row);
            row.setOnClickListener(v -> {
                if (pick[0] >= 0) return;   // the first tap counts
                pick[0] = idx;
                if (idx != chosen) {
                    if (chosen >= 0) radios[chosen].setOn(false, true);
                    radios[idx].setOn(true, true);
                }
                v.postDelayed(() -> { if (up[0].isShowing()) up[0].dismiss(); }, SHOWN_MS);
            });
            FrameLayout place = new FrameLayout(c) {
                @Override public boolean hasOverlappingRendering() { return false; }   // nothing in a row overlaps, so fading it needs no buffer of its own
            };   // the place arrives and the row in it gives to a press, so a tap on a row still arriving does not stop it half way
            place.addView(row, new FrameLayout.LayoutParams(-1, -2));
            list.addView(place, new LinearLayout.LayoutParams(-1, -2));
        }

        // before the first frame, once the heights are known: go to the option in use, and set only the rows in view off
        scroll.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (scroll.getHeight() == 0) return true;
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                if (chosen >= 0) {
                    View row = list.getChildAt(chosen);
                    scroll.scrollTo(0, row.getTop() - (scroll.getHeight() - row.getHeight()) / 2);   // held to the ends by the scroller
                }
                int top = scroll.getScrollY(), bottom = top + scroll.getHeight();
                List<View> seen = new ArrayList<>();
                for (int i = 0; i < list.getChildCount(); i++) {
                    View row = list.getChildAt(i);
                    if (row.getBottom() > top && row.getTop() < bottom) seen.add(row);
                }
                Motion.stagger(seen, FIRST_MS, BEAT_MS);
                return true;
            }
        });

        up[0] = host.show(host.dialog().setTitle(title).setView(body));
        up[0].setOnDismissListener(d -> { if (pick[0] >= 0) picked.accept(pick[0]); });   // also when Back closes it in the moment after the tap
    }
}
