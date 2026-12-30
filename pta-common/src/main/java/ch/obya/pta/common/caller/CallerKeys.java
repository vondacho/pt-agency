package ch.obya.pta.common.caller;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The key of each caller of a service, worked out from the platform's main key and the caller's name: the services, which
 * hold the main key, know everybody's; a portal, which holds its own only, can pass for nobody else.
 * The same in {@code scripts/caller-key.sh}.
 */
public final class CallerKeys {

    /** Who calls. */
    public static final String CALLER = "X-PTA-Caller";
    /** The caller's key. */
    public static final String KEY = "X-PTA-Caller-Key";

    private static final int SHORTEST = 32;

    private final SecretKeySpec main;

    public CallerKeys(String main) {
        if (main == null || main.length() < SHORTEST) {
            throw new IllegalStateException("PTA_CALLERS_KEY, the platform's main key, is missing or shorter than %d characters".formatted(SHORTEST));
        }
        this.main = new SecretKeySpec(main.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String of(String caller) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(main);
            return HexFormat.of().formatHex(mac.doFinal(caller.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether it is the caller's key; takes as long whatever is wrong in it. */
    public boolean isOf(String caller, String key) {
        return MessageDigest.isEqual(of(caller).getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8));
    }
}
