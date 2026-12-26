package com.birblabs.crows.account;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;

/** Phone numbers written with the calling code of their country. */
public final class PhoneNumbers {
    // No number is longer than 15 digits; the server takes 30 characters.
    private static final int DIGITS = 20;

    private PhoneNumbers() {
    }

    public static String prefix(String country) {
        var code = code(country);
        return code == 0 ? "" : "+" + code;
    }

    /** What was typed, spaced the way the country writes it, even while it is still incomplete. */
    public static String format(String country, String typed) {
        var digits = digits(typed);
        var international = typed.strip().startsWith("+");
        var code = code(country);
        if (digits.isEmpty() || international && digits.equals(String.valueOf(code))) {
            return "";
        }
        if (!international && code == 0) {
            return digits;
        }
        var util = PhoneNumberUtil.getInstance();
        var full = "+" + (international ? "" : code) + digits;
        try {
            var number = util.parse(international ? full : digits, code == 0 ? "ZZ" : country);
            if (util.isValidNumber(number)) {
                return accepted(util.format(number, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL));
            }
        } catch (NumberParseException e) {
            // Too short to be read yet.
        }
        var formatter = util.getAsYouTypeFormatter(code == 0 ? "ZZ" : country);
        var shaped = "";
        for (var character : full.toCharArray()) {
            shaped = formatter.inputDigit(character);
        }
        return accepted(shaped);
    }

    /** The same number under the calling code of another country; one with a code of its own stays. */
    public static String move(String from, String to, String typed) {
        var old = prefix(from);
        if (from.equals(to) || prefix(to).isEmpty() || typed.isEmpty()) {
            return typed;
        }
        if (!typed.startsWith("+")) {
            return format(to, typed);
        }
        return old.isEmpty() || !typed.startsWith(old) ? typed : format(to, digits(typed.substring(old.length())));
    }

    private static int code(String country) {
        return country.isEmpty() ? 0 : PhoneNumberUtil.getInstance().getCountryCodeForRegion(country);
    }

    private static String digits(String text) {
        var digits = text.replaceAll("[^0-9]", "");
        return digits.length() > DIGITS ? digits.substring(0, DIGITS) : digits;
    }

    private static String accepted(String shaped) {
        return shaped.replaceAll("[^0-9 ()+-]", " ");
    }
}
