package dev.primordia.play;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class InviteTest {
    private static final Invite MIA = new Invite("100.93.0.1:8081", "tskey-auth-abc-DEF", "primordia-mia-b");

    @Test public void readsLinksAndTextAroundThem() {
        assertEquals(MIA, Invite.read("primordia://join?c=100.93.0.1:8081&k=tskey-auth-abc-DEF&n=Mia%20B"));
        // As the join page writes it (join/index.html).
        assertEquals(new Invite("100.64.0.1:8081", "tskey-auth-FAKE-TEST", "primordia-mia-zoe"),
                Invite.read("primordia://join?c=100.64.0.1%3A8081&k=tskey-auth-FAKE-TEST&n=Mia+%26+Zo%C3%AB"));
        assertEquals(MIA, Invite.read("Come play!\nhttps://example.com/join#c=100.93.0.1%3A8081&k=tskey-auth-abc-DEF&n=Mia+B\nsee you"));
    }

    @Test public void refusesTheRest() {
        assertNull(Invite.read(null));
        assertNull(Invite.read("hello"));
        assertNull(Invite.read("primordia://join?c=100.93.0.1:8081"));
        assertNull(Invite.read("primordia://join?c=evil.example:80&k=tskey-auth-abc"));
        assertNull(Invite.read("primordia://join?c=100.93.0.1:8081&k=%zz"));
    }

    @Test public void namesAreFitForTheNetwork() {
        assertEquals("primordia-zoe", Invite.hostName("Zoë!"));
        assertEquals("primordia-friend", Invite.hostName("美"));
    }
}
