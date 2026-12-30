package com.roysitumorang.busify.services;

import java.security.SecureRandom;

/** BKG-09: makes booking codes that are easy to say on the phone: six letters and digits, without 0/O, 1/I/L and U/V. */
public final class BookingCode {
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTWXYZ";
    static final int LENGTH = 6;
    private static final SecureRandom RANDOM = new SecureRandom();

    private BookingCode() {
    }

    public static String next() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int index = 0; index < LENGTH; index++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
