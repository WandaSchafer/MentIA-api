package com.mentia.supervision;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Locale;
import java.util.random.RandomGenerator;

import org.springframework.stereotype.Component;

/**
 * Códigos de invitación de 10 caracteres de un alfabeto de 32 símbolos (50 bits), en dos grupos de 5:
 * {@code 7KQ2M-X9PTD}. Son más cortos que el de recuperación porque se dictan o se copian a mano, y alcanza porque
 * vencen, se usan una vez y cada supervisado tiene uno solo vigente. Se guardan con SHA-256: el código es aleatorio,
 * así que no hace falta un hash lento, y hay que poder buscarlo por valor.
 */
@Component
public class InviteCodeGenerator {

    static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    static final int LENGTH = 10;
    private static final int GROUP = 5;

    private final RandomGenerator random;

    public InviteCodeGenerator() {
        this(new SecureRandom());
    }

    InviteCodeGenerator(RandomGenerator random) {
        this.random = random;
    }

    public String generate() {
        StringBuilder code = new StringBuilder(LENGTH + 1);
        for (int i = 0; i < LENGTH; i++) {
            if (i > 0 && i % GROUP == 0) {
                code.append('-');
            }
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** Hash del código en su forma canónica (sin guiones ni espacios y en mayúsculas). */
    public static String hash(String code) {
        String normalized = code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
