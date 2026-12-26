package io.github.djspiceroute.sceneandtype;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;

/**
 * Festival looks: on a festival's days the home shows that festival's wallpaper, greeting and day tint.
 *
 * Fixed-date festivals repeat every year. Movable ones are listed for 2027 and 2028 (New Delhi dates from
 * drikpanchang.com, read on 26 December 2026); after 2028 they simply stop showing until the table is extended.
 * Eid al-Fitr depends on the sighting of the moon and can fall a day either side of the date here.
 */
final class Festivals {
    static final class Festival {
        final String key;
        final int name, greeting, wallpaper, tint;

        Festival(String key, int name, int greeting, int wallpaper, int tint) {
            this.key = key;
            this.name = name;
            this.greeting = greeting;
            this.wallpaper = wallpaper;
            this.tint = tint;
        }
    }

    static final Festival[] ALL = {
            new Festival("new_year", R.string.fest_new_year, R.string.greet_new_year, R.drawable.fest_new_year, 0xFFFFE3B0),
            new Festival("lohri", R.string.fest_lohri, R.string.greet_lohri, R.drawable.fest_lohri, 0xFFFFD0A0),
            new Festival("sankranti", R.string.fest_sankranti, R.string.greet_sankranti, R.drawable.fest_sankranti, 0xFFFFE0A8),
            new Festival("republic", R.string.fest_republic, R.string.greet_republic, R.drawable.fest_republic, 0xFFFFD9B0),
            new Festival("holi", R.string.fest_holi, R.string.greet_holi, R.drawable.fest_holi, 0xFFFFC0E0),
            new Festival("eid", R.string.fest_eid, R.string.greet_eid, R.drawable.fest_eid, 0xFFC4F0E0),
            new Festival("ugadi", R.string.fest_ugadi, R.string.greet_ugadi, R.drawable.fest_ugadi, 0xFFE4F2A8),
            new Festival("independence", R.string.fest_independence, R.string.greet_independence, R.drawable.fest_independence, 0xFFFFD9B0),
            new Festival("rakhi", R.string.fest_rakhi, R.string.greet_rakhi, R.drawable.fest_rakhi, 0xFFFFC8D0),
            new Festival("janmashtami", R.string.fest_janmashtami, R.string.greet_janmashtami, R.drawable.fest_janmashtami, 0xFFBFD8FF),
            new Festival("ganesh", R.string.fest_ganesh, R.string.greet_ganesh, R.drawable.fest_ganesh, 0xFFFFD4A0),
            new Festival("dussehra", R.string.fest_dussehra, R.string.greet_dussehra, R.drawable.fest_dussehra, 0xFFFFCCA0),
            new Festival("diwali", R.string.fest_diwali, R.string.greet_diwali, R.drawable.fest_diwali, 0xFFFFD890),
            new Festival("gurpurab", R.string.fest_gurpurab, R.string.greet_gurpurab, R.drawable.fest_gurpurab, 0xFFFFE0A8),
            new Festival("rajyotsava", R.string.fest_rajyotsava, R.string.greet_rajyotsava, R.drawable.fest_rajyotsava, 0xFFFFE890),
            new Festival("christmas", R.string.fest_christmas, R.string.greet_christmas, R.drawable.fest_christmas, 0xFFC8F0D8),
    };

    /** Every year: key, first day and last day as month * 100 + day. */
    private static final Object[][] FIXED = {
            {"new_year", 1231, 1231}, {"new_year", 101, 101},
            {"republic", 126, 126},
            {"independence", 815, 815},
            {"rajyotsava", 1101, 1101},
            {"christmas", 1224, 1226},
    };

    /** One year only: key, first day and last day as year * 10000 + month * 100 + day. */
    private static final Object[][] MOVABLE = {
            {"lohri", 20270114, 20270114}, {"lohri", 20280114, 20280114},
            {"sankranti", 20270115, 20270115}, {"sankranti", 20280115, 20280115},
            // Holi with the evening before it (Holika Dahan).
            {"holi", 20270321, 20270322}, {"holi", 20280310, 20280311},
            // Approximate: set by the sighting of the moon.
            {"eid", 20270310, 20270310}, {"eid", 20280227, 20280227},
            {"ugadi", 20270407, 20270407}, {"ugadi", 20280327, 20280327},
            {"rakhi", 20270817, 20270817}, {"rakhi", 20280805, 20280805},
            {"janmashtami", 20270825, 20270825}, {"janmashtami", 20280813, 20280813},
            {"ganesh", 20270904, 20270904}, {"ganesh", 20280823, 20280823},
            {"dussehra", 20271009, 20271009}, {"dussehra", 20280927, 20280927},
            // Diwali's main day; the look runs two days either side (Dhanteras to Bhai Dooj), see look().
            {"diwali", 20271029, 20271029}, {"diwali", 20281017, 20281017},
            {"gurpurab", 20271114, 20271114}, {"gurpurab", 20281102, 20281102},
    };

    private Festivals() {
    }

    static Festival byKey(String key) {
        for (Festival f : ALL) {
            if (f.key.equals(key)) return f;
        }
        return null;
    }

    /** What the home shows for one day of a festival. */
    static final class Look {
        /** Unique per day; name is for the settings row. */
        String key, name, greeting;
        /** A small line under the clock ("DAY 3"), or null. */
        String note;
        int wallpaper, tint;
        /** A faint colour laid over the wallpaper, 0 for none. */
        int wash;
        /** Title, photographer and licence when the wallpaper is a photograph, else null. */
        String credit;
        /** The festival this day belongs to, and its drawn picture: what "Change wallpaper now" steps through. */
        String family;
        int drawn;
    }

    /** Every picture a festival has: its photographs across all its days, then the drawn one. */
    static int[] pictures(Look look) {
        List<Integer> all = new ArrayList<>();
        int[][] rows = rows(look.family);
        if (rows != null) {
            for (int[] row : rows) if (!all.contains(row[0])) all.add(row[0]);
        }
        if (look.drawn != 0 && !all.contains(look.drawn)) all.add(look.drawn);
        if (!all.contains(look.wallpaper)) all.add(0, look.wallpaper);
        int[] out = new int[all.size()];
        for (int i = 0; i < out.length; i++) out[i] = all.get(i);
        return out;
    }

    private static int[][] rows(String key) {
        if (key == null) return null;
        switch (key) {
            case "diwali": return DIWALI;
            case "new_year": return NEW_YEAR;
            case "navratri": return NAVRATRI;
            case "christmas": return CHRISTMAS;
            case "holi": return HOLI;
            case "lohri": return new int[][] {{R.drawable.photo_32, R.string.credit_lohri}};
            case "rajyotsava": return new int[][] {{R.drawable.photo_33, R.string.credit_rajyotsava}};
            default: return null;
        }
    }

    private static final String[] DIWALI_DAYS = {"Dhanteras", "Choti Diwali", "Diwali", "Govardhan Puja", "Bhai Dooj"};

    /**
     * Navratri's colour of the day by the usual weekday rule (Sunday first), then pink and purple for the
     * eighth and ninth nights, whose weekdays have already had their colour.
     */
    private static final int[] WEEKDAY_COLOUR = {0xFFFF9933, 0xFFFFFFFF, 0xFFE53935, 0xFF2456D6, 0xFFFFD21F, 0xFF2E9E4F, 0xFF9AA0A6};
    private static final String[] WEEKDAY_NAME = {"Orange", "White", "Red", "Royal blue", "Yellow", "Green", "Grey"};
    private static final int PINK = 0xFFF06292, PURPLE = 0xFF8E44AD;

    private static Look plain(Context context, Festival f) {
        Look look = new Look();
        look.key = f.key;
        look.name = context.getString(f.name);
        look.greeting = context.getString(f.greeting);
        look.wallpaper = f.wallpaper;
        look.tint = f.tint;
        return look;
    }

    /** Rows of {photograph, credit}; a festival's variant picks one, wrapping round. */
    private static final int[][] DIWALI = {{R.drawable.photo_21, R.string.credit_diwali}, {R.drawable.photo_22, R.string.credit_diwali_2}};
    private static final int[][] NEW_YEAR = {{R.drawable.photo_29, R.string.credit_new_year_3}, {R.drawable.photo_23, R.string.credit_new_year},
            {R.drawable.photo_24, R.string.credit_new_year_2}};
    private static final int[][] NAVRATRI = {{R.drawable.photo_27, R.string.credit_navratri}};
    private static final int[][] CHRISTMAS = {{R.drawable.photo_25, R.string.credit_christmas}};
    private static final int[][] HOLI = {{R.drawable.photo_30, R.string.credit_holi}};

    /** Festivals with photographs of their own take one in place of the drawn picture. */
    private static Look photo(Context context, Look look, String key, int variant) {
        look.family = key;
        look.drawn = look.wallpaper;
        int[][] rows = rows(key);
        if (rows == null) return look;
        int[] row = rows[Math.floorMod(variant, rows.length)];
        look.wallpaper = row[0];
        look.credit = context.getString(row[1]);
        return look;
    }

    private static Look diwali(Context context, int day) {
        Look look = plain(context, byKey("diwali"));
        look.key = "diwali" + day;
        look.name = DIWALI_DAYS[day];
        look.greeting = "Happy " + DIWALI_DAYS[day];
        return photo(context, look, "diwali", day);
    }

    /** night is 1 to 9; first is the date of the first night, which sets the colours. */
    private static Look navratri(Context context, int night, Calendar first) {
        Look look = plain(context, byKey("dussehra"));
        int weekday = (first.get(Calendar.DAY_OF_WEEK) - 1 + night - 1) % 7;
        int colour = night == 8 ? PINK : night == 9 ? PURPLE : WEEKDAY_COLOUR[weekday];
        String colourName = night == 8 ? "Pink" : night == 9 ? "Purple" : WEEKDAY_NAME[weekday];
        look.key = "navratri" + night;
        look.name = "Navratri day " + night;
        look.greeting = "Happy Navratri";
        look.note = "DAY " + night + " \u00B7 " + colourName.toUpperCase();
        // The day's text takes a pale version of the colour (three fifths white), which keeps it well clear of
        // 4.5:1 on this dark wallpaper; the wallpaper takes a faint wash of the colour itself.
        look.tint = 0xFF000000 | mix(colour >> 16 & 255) << 16 | mix(colour >> 8 & 255) << 8 | mix(colour & 255);
        look.wash = colour & 0x00FFFFFF | 0x24000000;
        return photo(context, look, "navratri", night - 1);
    }

    private static int mix(int channel) {
        return Math.round(channel * 0.4f + 255 * 0.6f);
    }

    private static Calendar date(int ymd) {
        return new GregorianCalendar(ymd / 10000, ymd / 100 % 100 - 1, ymd % 100);
    }

    /** Whole days from a to b. */
    private static int days(Calendar a, Calendar b) {
        return (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86_400_000.0);
    }

    /** The look for the TV's own date today, or null. The date is local, so looks change at local midnight. */
    static Look today(Context context) {
        Calendar c = Calendar.getInstance();
        Calendar today = new GregorianCalendar(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        int md = (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
        int ymd = c.get(Calendar.YEAR) * 10000 + md;
        for (Object[] row : MOVABLE) {
            String key = (String) row[0];
            if (key.equals("diwali")) {
                int offset = days(date((Integer) row[1]), today);
                if (offset >= -2 && offset <= 2) return diwali(context, offset + 2);
            } else if (key.equals("dussehra")) {
                Calendar main = date((Integer) row[1]);
                int offset = days(main, today);
                if (offset == 0) return photo(context, plain(context, byKey(key)), key, 0);
                if (offset >= -9 && offset <= -1) {
                    main.add(Calendar.DAY_OF_MONTH, -9);
                    return navratri(context, offset + 10, main);
                }
            } else if (ymd >= (Integer) row[1] && ymd <= (Integer) row[2]) {
                return photo(context, plain(context, byKey(key)), key,
                        key.equals("ganesh") ? ymd / 10000 - 2027 : ymd - (Integer) row[1]);
            }
        }
        for (Object[] row : FIXED) {
            if (md >= (Integer) row[1] && md <= (Integer) row[2]) {
                // New Year's Eve and New Year's Day take one photograph each.
                String key = (String) row[0];
                int year = c.get(Calendar.YEAR);
                int variant = key.equals("new_year") ? (md == 101 ? (year % 2 == 1 ? 1 : 3) : year % 2 == 0 ? 0 : 2)
                        : key.equals("christmas") ? md - (Integer) row[1] : year % 2;
                return photo(context, plain(context, byKey(key)), key, variant);
            }
        }
        return null;
    }

    /** Every look in calendar order, for "Preview festival". Navratri's colours are shown as they fall in 2027. */
    static List<Look> previews(Context context) {
        List<Look> all = new ArrayList<>();
        for (Festival f : ALL) {
            if (f.key.equals("diwali")) {
                for (int day = 0; day < 5; day++) all.add(diwali(context, day));
            } else if (f.key.equals("dussehra")) {
                Calendar first = date(20271009);
                first.add(Calendar.DAY_OF_MONTH, -9);
                for (int night = 1; night <= 9; night++) all.add(navratri(context, night, first));
                all.add(photo(context, plain(context, f), f.key, 0));
            } else {
                int count = f.key.equals("new_year") ? 4 : f.key.equals("ganesh") || f.key.equals("christmas") ? 3
                        : f.key.equals("republic") || f.key.equals("holi") ? 2 : 1;
                for (int v = 0; v < count; v++) {
                    Look look = photo(context, plain(context, f), f.key, v);
                    if (v > 0) {
                        look.key = f.key + (v + 1);
                        look.name = look.name + " (" + (v + 1) + ")";
                    }
                    all.add(look);
                }
            }
        }
        return all;
    }
}
