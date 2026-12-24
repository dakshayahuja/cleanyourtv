package com.gathin.photodream;

import android.content.Context;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** The looks of the bottom line. PLAIN is the one in overlay.xml; the others share bottom_line_styled.xml. */
enum ClockStyle {
    PLAIN(R.string.style_plain, 0, 0, 0, false),
    OUTFIT(R.string.style_outfit, R.font.outfit_time, R.font.outfit_text, 105, true),
    CORMORANT(R.string.style_cormorant, R.font.cormorant_time, R.font.cormorant_text, 130, false),
    BODONI(R.string.style_bodoni, R.font.bodoni_time, R.font.jost_text, 105, true),
    SHOULDERS(R.string.style_shoulders, R.font.shoulders_time, R.font.outfit_text, 140, true);

    final int label;
    private final int timeFont;
    private final int textFont;
    private final int timeSize;
    /** The small lines in spaced capitals, or as they are and a little larger. */
    private final boolean capitals;

    ClockStyle(int label, int timeFont, int textFont, int timeSize, boolean capitals) {
        this.label = label;
        this.timeFont = timeFont;
        this.textFont = textFont;
        this.timeSize = timeSize;
        this.capitals = capitals;
    }

    /** The saved name's style; PLAIN for none, or for one this version does not have. */
    static ClockStyle of(String name) {
        for (ClockStyle style : values()) if (style.name().equals(name)) return style;
        return PLAIN;
    }

    /** Puts this style's bottom line, which has the same view ids, in the place of the plain one. */
    void apply(Context context, ViewGroup overlay) {
        View plain = overlay.findViewById(R.id.bottomLine);
        int at = overlay.indexOfChild(plain);
        overlay.removeView(plain);
        View line = LayoutInflater.from(context).inflate(R.layout.bottom_line_styled, overlay, false);
        overlay.addView(line, at);
        Typeface numbers = context.getResources().getFont(timeFont);
        Typeface words = context.getResources().getFont(textFont);
        ((TextView) line.findViewById(R.id.time)).setTextSize(timeSize);
        for (int id : new int[] {R.id.time, R.id.weather}) ((TextView) line.findViewById(id)).setTypeface(numbers);
        for (int id : new int[] {R.id.date, R.id.ampm, R.id.conditions}) {
            TextView text = line.findViewById(id);
            text.setTypeface(words);
            text.setAllCaps(capitals);
            text.setLetterSpacing(capitals ? 0.14f : 0f);
            if (!capitals) text.setTextSize(id == R.id.date ? 23 : 19);
        }
        ((TextView) overlay.findViewById(R.id.credit)).setTypeface(words);
    }
}
