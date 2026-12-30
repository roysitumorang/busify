package com.roysitumorang.busify.cli;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

/** {@code keys}: prints a new pair of RSA keys, ready to paste in .env. */
public final class KeysCommand {
    private KeysCommand() {
    }

    static void print() {
        KeyPair keys = generate();
        System.out.println("RSA_PRIVATE_KEY=" + Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()));
        System.out.println("RSA_PUBLIC_KEY=" + Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));
    }

    public static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("this JDK can't make RSA keys", exception);
        }
    }
}
