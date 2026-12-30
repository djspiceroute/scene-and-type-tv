package io.github.djspiceroute.sceneandtype;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import java.util.Arrays;

/**
 * What one wallpaper asks of the text drawn over it: the colour of each group of text, and how strong the
 * shade behind that group has to be. Worked out once per picture, off the main thread, from a small copy of it.
 *
 * Each group (the app names, the clock corner, the top bar, the line at the bottom) is measured where it
 * actually sits. A group over a part of the picture that is bright all over takes deep text in the picture's
 * own hue and no shade. Everywhere else it takes pale text with a hint of that hue, over the weakest shade
 * that still gives 4.5:1 against the brighter parts behind it.
 */
final class Tone {
    /** The chosen app name, and the other names in the column. */
    int listChosen = Color.WHITE, listOther = 0xFFAEB4BF;
    /** Strength of the shade behind the names, 0 to 1, and whether the names are deep (dark) text. */
    float listShade = 0.66f;
    boolean listDeep;
    /**
     * How far right a name may run, in pixels from where the names start. The whole column, except over a
     * picture whose left is bright enough for deep text but whose middle is not: there the chosen name is kept
     * to the bright part.
     */
    int listRoom = 1500;

    /** The clock and date; the day of the week takes clockDay. */
    int clockText = Color.WHITE, clockDay = Color.WHITE;
    float clockShade;
    boolean clockDeep;

    int barText = Color.WHITE;
    float barShade = 0.62f;
    boolean barDeep;

    /** The "Last opened" line and the strength of the fade behind it, 0 to 1. */
    int footText = Color.WHITE;
    float footFade = 0.55f;

    /** A pale tint of the picture's main hue that is always light: for controls drawn on dark panels. */
    int accent = Color.WHITE;

    /** The idle screen: its clock, the smaller line under it, and how far the picture is dimmed. */
    int idleText = 0xFFD5DEE6, idleLine = 0xFFC2CCD6;
    float idleDim = 0.6f;

    /** Regions of a 1920 x 1080 screen: left, top, right, bottom. */
    private static final int[] LIST = {144, 250, 1150, 830}, LIST_NEAR = {144, 250, 850, 830},
            LIST_FULL = {144, 250, 1644, 830}, CLOCK = {1330, 50, 1824, 330}, BAR = {120, 30, 760, 120},
            FOOT = {1100, 960, 1824, 1040}, IDLE = {200, 380, 1000, 760};

    private static final float[] LIST_STEPS = {0.42f, 0.6f, 0.66f, 0.78f, 0.88f};
    private static final float[] CLOCK_STEPS = {0f, 0.5f, 0.62f, 0.78f};
    private static final float[] BAR_STEPS = {0.38f, 0.62f, 0.78f};
    private static final float[] FOOT_STEPS = {0.55f, 0.7f, 0.85f};
    private static final float[] IDLE_STEPS = {0.45f, 0.55f, 0.68f, 0.78f};

    /** One region of the picture: its darker and brighter parts, and its average colour. */
    private static final class Patch {
        double dark, bright;
        float hue, saturation;
        boolean coloured;
    }

    static Tone of(Resources resources, int id) {
        Tone tone = new Tone();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inSampleSize = 16;
        Bitmap small = null;
        try {
            small = BitmapFactory.decodeResource(resources, id, options);
        } catch (RuntimeException | OutOfMemoryError ignored) {
        }
        if (small == null) return tone;
        try {
            int w = small.getWidth(), h = small.getHeight();
            int[] pixels = new int[w * h];
            small.getPixels(pixels, 0, w, 0, 0, w, h);
            tone.measure(pixels, w, h);
        } catch (RuntimeException | OutOfMemoryError ignored) {
        } finally {
            small.recycle();
        }
        return tone;
    }

    private void measure(int[] pixels, int w, int h) {
        // The picture's main hue: a histogram weighted by how colourful and bright each pixel is.
        float[] weight = new float[36];
        float[] hsv = new float[3];
        float total = 0;
        for (int i = 0; i < pixels.length; i += 3) {
            Color.colorToHSV(pixels[i], hsv);
            float each = hsv[1] * hsv[2];
            weight[Math.min(35, (int) (hsv[0] / 10))] += each;
            total += each;
        }
        int best = 0;
        for (int i = 0; i < 36; i++) if (weight[i] > weight[best]) best = i;
        boolean hue = total >= pixels.length / 3f * 0.04f;
        float mainHue = best * 10 + 5;
        accent = hue ? Color.HSVToColor(new float[] {mainHue, 0.25f, 1f}) : Color.WHITE;

        Patch list = patch(pixels, w, h, LIST), clock = patch(pixels, w, h, CLOCK), bar = patch(pixels, w, h, BAR);
        Patch foot = patch(pixels, w, h, FOOT), idle = patch(pixels, w, h, IDLE);

        // The names. Deep text is decided by the part of the picture nearest the left edge, where most names
        // end; how far a long name may then run is decided by the picture further right.
        Patch near = patch(pixels, w, h, LIST_NEAR);
        float listHue = near.coloured ? near.hue : list.coloured ? list.hue : mainHue;
        boolean listHued = near.coloured || list.coloured || hue;
        int deep = deep(listHue, listHued, 0.18f);
        if (reads(deep, near.dark)) {
            listDeep = true;
            listShade = 0f;
            listChosen = deep;
            listOther = deep(listHue, listHued, 0.28f);
            if (!reads(listOther, near.dark)) listOther = deep;
            listRoom = reads(deep, patch(pixels, w, h, LIST_FULL).dark) ? 1500
                    : reads(deep, list.dark) ? LIST[2] - LIST[0] : LIST_NEAR[2] - LIST_NEAR[0];
        } else {
            // Light text: across where the names sit the shade averages about seven tenths of its full strength.
            listChosen = pale(listHue, listHued, 0.05f, 0.96f);
            listOther = pale(listHue, listHued, 0.11f, 0.91f);
            listShade = weakest(LIST_STEPS, 0.7f, listChosen, list.bright);
        }

        // The clock corner: the patch behind it is at full strength under the clock itself.
        float clockHue = clock.coloured ? clock.hue : mainHue;
        boolean clockHued = clock.coloured || hue;
        int clockDeepColour = deep(clockHue, clockHued, 0.17f);
        if (reads(clockDeepColour, clock.dark)) {
            clockDeep = true;
            clockShade = 0f;
            clockText = clockDay = clockDeepColour;
        } else {
            clockText = pale(clockHue, clockHued, 0.08f, 0.97f);
            clockShade = weakest(CLOCK_STEPS, 0.7f, clockText, clock.bright);
            // The day of the week wears the picture's hue a little more strongly, where that still reads.
            clockDay = hue && contrast(accent, under(clock.bright, clockShade * 0.7f)) >= 4.5 ? accent : clockText;
        }

        float barHue = bar.coloured ? bar.hue : mainHue;
        boolean barHued = bar.coloured || hue;
        int barDeepColour = deep(barHue, barHued, 0.17f);
        // The shade behind the names runs the full height of the screen, so it lies over the top bar as well,
        // at about four fifths of its strength there. The bar is judged on the picture as that shade leaves it.
        float over = listDeep ? 0f : listShade * 0.85f;
        if (reads(barDeepColour, under(bar.dark, over))) {
            barDeep = true;
            barShade = 0f;
            barText = barDeepColour;
        } else {
            barText = pale(barHue, barHued, 0.06f, 0.97f);
            barShade = weakest(BAR_STEPS, 0.85f, barText, under(bar.bright, over));
        }

        // The line at the bottom keeps light text over its fade; the fade is nine tenths strong where the text is.
        footFade = weakest(FOOT_STEPS, 0.9f, Color.WHITE, foot.bright);
        double footBack = under(foot.bright, footFade * 0.9f);
        int strong = Color.HSVToColor(new float[] {mainHue, 0.45f, 1f});
        footText = !hue ? Color.WHITE : contrast(strong, footBack) >= 4.5 ? strong
                : contrast(accent, footBack) >= 4.5 ? accent : Color.WHITE;

        // Idle: a soft colour in the picture's hue, and the least dimming that lets it read.
        float idleHue = idle.coloured ? idle.hue : mainHue;
        boolean idleHued = idle.coloured || hue;
        idleText = pale(idleHue, idleHued, 0.2f, 0.89f);
        idleLine = pale(idleHue, idleHued, 0.22f, 0.83f);
        idleDim = weakest(IDLE_STEPS, 1f, idleLine, idle.bright);
    }

    /** Deep text in a hue: nearly black, with enough of the hue to belong to the picture. */
    private static int deep(float hue, boolean hued, float value) {
        return Color.HSVToColor(new float[] {hue, hued ? 0.82f : 0f, value});
    }

    private static int pale(float hue, boolean hued, float saturation, float value) {
        return Color.HSVToColor(new float[] {hue, hued ? saturation : 0f, value});
    }

    /** Deep text reads when even the darker parts behind it are 4.5:1 brighter. */
    private static boolean reads(int text, double darkBehind) {
        return (darkBehind + 0.05) / (luminance(text) + 0.05) >= 4.5;
    }

    private static double contrast(int lightText, double behind) {
        return (luminance(lightText) + 0.05) / (behind + 0.05);
    }

    /** The luminance left under a black shade of the given strength. */
    private static double under(double luminance, float shade) {
        return luminance * Math.pow(1 - shade, 2.2);
    }

    /** The first step that gives the text 4.5:1 against the brighter parts behind it; the last one if none does. */
    private static float weakest(float[] steps, float atText, int text, double bright) {
        for (float step : steps) {
            if (contrast(text, under(bright, step * atText)) >= 4.5) return step;
        }
        return steps[steps.length - 1];
    }

    private static Patch patch(int[] pixels, int w, int h, int[] box) {
        int left = Math.max(0, box[0] * w / 1920), right = Math.min(w, Math.max(left + 1, box[2] * w / 1920));
        int top = Math.max(0, box[1] * h / 1080), bottom = Math.min(h, Math.max(top + 1, box[3] * h / 1080));
        double[] light = new double[(right - left) * (bottom - top)];
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = pixels[y * w + x];
                r += Color.red(c);
                g += Color.green(c);
                b += Color.blue(c);
                light[n++] = luminance(c);
            }
        }
        Patch patch = new Patch();
        if (n == 0) return patch;
        Arrays.sort(light, 0, n);
        // The 10th and 90th percentiles: a few stray pixels do not decide anything.
        patch.dark = light[n / 10];
        patch.bright = light[Math.min(n - 1, n * 9 / 10)];
        float[] hsv = new float[3];
        Color.colorToHSV(Color.rgb((int) (r / n), (int) (g / n), (int) (b / n)), hsv);
        patch.hue = hsv[0];
        patch.saturation = hsv[1];
        patch.coloured = hsv[1] >= 0.12f && hsv[2] >= 0.08f;
        return patch;
    }

    static double luminance(int colour) {
        double[] c = {Color.red(colour) / 255.0, Color.green(colour) / 255.0, Color.blue(colour) / 255.0};
        for (int i = 0; i < 3; i++) c[i] = c[i] <= 0.03928 ? c[i] / 12.92 : Math.pow((c[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }
}
