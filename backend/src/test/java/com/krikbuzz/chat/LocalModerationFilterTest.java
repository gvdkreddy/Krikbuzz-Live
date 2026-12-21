package com.krikbuzz.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LocalModerationFilterTest {
    private final LocalModerationFilter filter = new LocalModerationFilter();

    @Test
    void allowsNormalCricketBanter() {
        assertFalse(filter.check("that was a terrible shot").blocked());
        assertFalse(filter.check("What a massive six! Deccan Comets on fire!").blocked());
        assertFalse(filter.check("Terrible bowling from the spinner today").blocked());
        assertFalse(filter.check("Superb yorker! Cleaned him up.").blocked());
    }

    @Test
    void blocksMultilingualAndObfuscatedAbuse() {
        assertTrue(filter.check("you are a f*cking idiot").blocked());
        assertTrue(filter.check("f u c k off").blocked());
        assertTrue(filter.check("b1tch bowler").blocked());
        assertTrue(filter.check("tu chutiya hai").blocked());
        assertTrue(filter.check("बहनचोद क्या खेला").blocked());
        assertTrue(filter.check("dengey ra").blocked());
        assertTrue(filter.check("దెంగేయ్").blocked());
    }
}
