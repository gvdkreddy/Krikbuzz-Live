package com.krikbuzz.chat;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fast local moderation filter for abusive content across English, Hindi, and Telugu
 * (native scripts, transliterations, and common character obfuscations).
 * Explicitly permits normal cricket banter like "that was a terrible shot".
 */
@Component
public class LocalModerationFilter {
    private static final Set<String> BLOCKED_EXACT_TOKENS = Set.of(
            // English abusive / slurs / vulgar (including vowel-masked forms)
            "fuck", "fucker", "fucking", "fcking", "fck", "fuk", "fuking", "motherfucker",
            "shithead", "asshole", "bastard", "bitch", "btch", "dickhead", "cunt", "slut",
            "whore", "faggot", "nigger", "retard", "rape", "rapist", "stfu", "kys", "dumbass", "jackass",
            // Hindi transliterated abuse
            "madarchod", "bhenchod", "behenchod", "chutiya", "chutiye", "bhosdike",
            "bhosdi", "gandu", "gaandu", "harami", "haramkhor", "kamina", "kutti",
            "kutta", "randi", "loda", "lodu", "lauda", "mc", "bc",
            // Telugu transliterated abuse
            "lanjakodaka", "lanja", "dengey", "dengu", "modda", "erripuka",
            "puku", "puka", "pooka", "konda", "sulli", "gudda", "velli", "donga",
            "nakodaka", "kodaka"
    );

    private static final List<String> BLOCKED_SUBSTRINGS = List.of(
            // Multi-word / threats / obfuscation targets
            "kill yourself", "go die", "i will kill", "beat you to death", "mother fuck",
            "madar chod", "bhen chod", "behen chod", "lanja kodaka", "erri puka",
            // Hindi Devanagari abusive terms
            "मादरचोद", "बहनचोद", "चूतिया", "भोसड़ी", "भोसडीके", "गांडू", "रंडी", "हरामी", "कमीना", "लौड़ा",
            // Telugu script abusive terms
            "లంజ", "లంజకొడకా", "దెంగేయ్", "దెంగు", "మొడ్డ", "ఎర్రిపూకా", "పూకు", "సూల్లి"
    );

    private static final Pattern NON_LETTER = Pattern.compile("[^\\p{L}\\p{N}\\s]+");
    private static final Pattern REPEATED_CHARS = Pattern.compile("(.)\\1{2,}");

    public record FilterResult(boolean blocked, String reason) {
        public static FilterResult clean() { return new FilterResult(false, null); }
        public static FilterResult flag(String reason) { return new FilterResult(true, reason); }
    }

    public FilterResult check(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return FilterResult.clean();
        }
        String lower = rawText.toLowerCase(Locale.ROOT);

        // 1. Check native scripts & multi-word phrases directly
        for (String phrase : BLOCKED_SUBSTRINGS) {
            if (lower.contains(phrase)) {
                return FilterResult.flag("Abusive language detected");
            }
        }

        // 2. De-obfuscate leetspeak and punctuation (e.g. f*ck, f.u.c.k, b1tch, ch0tiya)
        String normalized = normalizeObfuscation(lower);
        String collapsed = REPEATED_CHARS.matcher(normalized).replaceAll("$1");
        String spaceless = normalized.replace(" ", "");

        for (String token : normalized.split("\\s+")) {
            if (token.isEmpty()) continue;
            if (BLOCKED_EXACT_TOKENS.contains(token)) {
                return FilterResult.flag("Abusive language detected");
            }
        }
        for (String token : collapsed.split("\\s+")) {
            if (token.isEmpty()) continue;
            if (BLOCKED_EXACT_TOKENS.contains(token)) {
                return FilterResult.flag("Abusive language detected");
            }
        }
        // Catch separated obfuscations like "f u c k" or "b c"
        for (String bad : BLOCKED_EXACT_TOKENS) {
            if (bad.length() >= 4 && spaceless.contains(bad)) {
                return FilterResult.flag("Abusive language detected");
            }
        }
        return FilterResult.clean();
    }

    private static String normalizeObfuscation(String input) {
        String nfkd = Normalizer.normalize(input, Normalizer.Form.NFKC);
        StringBuilder sb = new StringBuilder(nfkd.length());
        for (int i = 0; i < nfkd.length(); i++) {
            char c = nfkd.charAt(i);
            switch (c) {
                case '@' -> sb.append('a');
                case '4' -> sb.append('a');
                case '3' -> sb.append('e');
                case '1', '!' -> sb.append('i');
                case '0' -> sb.append('o');
                case '$', '5' -> sb.append('s');
                case '7' -> sb.append('t');
                case '*' -> { /* strip masking asterisk */ }
                case '.', '_', '-', '/', '\\', '|', '~' -> sb.append(' ');
                default -> sb.append(c);
            }
        }
        return NON_LETTER.matcher(sb.toString()).replaceAll(" ").trim();
    }
}
