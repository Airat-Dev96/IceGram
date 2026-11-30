package org.icegram.messenger.icecore;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class IcecoreForwardDate {
    private IcecoreForwardDate() {}

    public static String format(int originalDate, Locale locale, TimeZone zone) {
        if (originalDate <= 0) return null;
        DateFormat formatter = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, locale);
        formatter.setTimeZone(zone);
        return "↪ " + formatter.format(new Date(originalDate * 1000L));
    }
}
