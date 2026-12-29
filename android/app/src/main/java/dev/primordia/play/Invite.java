package dev.primordia.play;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An invite, read from a link or from any text that holds one: {@code primordia://join?c=100.64.0.1:8081&k=tskey-auth-…&n=Mia}.
 * {@code c} is the computer on the owner's network, {@code k} the one-time key and {@code n} the friend's name, which the owner sees
 * in the list of devices. A web page's address with the same fields after a # works too.
 */
record Invite(String computer, String key, String name) {
    private static final Pattern FIELD = Pattern.compile("[?&#](?:amp;)?([ckn])=([^&#\\s]+)");
    private static final Pattern COMPUTER = Pattern.compile("100\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}:\\d{1,5}");
    private static final Pattern KEY = Pattern.compile("tskey-auth-[A-Za-z0-9-]{1,200}");

    /** @return the invite, or null if the text holds none */
    static Invite read(String text) {
        if (text == null) return null;
        String computer = null, key = null, name = "friend";
        Matcher m = FIELD.matcher(text);
        while (m.find()) {
            String value;
            try {
                value = URLDecoder.decode(m.group(2), StandardCharsets.UTF_8.name());
            } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
                return null;
            }
            switch (m.group(1)) {
                case "c" -> computer = value;
                case "k" -> key = value;
                default -> name = value;
            }
        }
        if (computer == null || key == null || !COMPUTER.matcher(computer).matches() || !KEY.matcher(key).matches()) return null;
        return new Invite(computer, key, hostName(name));
    }

    /** The name as the network takes it: small letters, digits and dashes. */
    static String hostName(String name) {
        String plain = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (plain.length() > 40) plain = plain.substring(0, 40);
        return "primordia-" + (plain.isEmpty() ? "friend" : plain);
    }
}
