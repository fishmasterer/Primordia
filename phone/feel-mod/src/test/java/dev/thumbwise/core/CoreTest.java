package dev.thumbwise.core;

import static org.junit.jupiter.api.Assertions.*;

import dev.thumbwise.core.Row.Cell;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoreTest {
    private static final double[] EYE = {0, 1.6, 0}, AHEAD = {0, 0, 1};

    // Pace
    @Test void hitsAgainOnlyAtFullStrength() {
        Pace p = new Pace();
        p.press(0, false);
        assertFalse(p.due(12, 0.9f));
        assertTrue(p.due(13, 1));
    }
    @Test void aQuickWeaponWaitsUntilAHitCounts() {
        Pace p = new Pace();
        p.press(0, false);
        assertFalse(p.due(5, 1));
        assertTrue(p.due(10, 1));
    }
    @Test void aMoveOfAnotherModIsLeftAlone() {
        Pace p = new Pace();
        p.press(0, true);
        assertFalse(p.due(100, 1));
    }
    @Test void lettingGoEndsIt() {
        Pace p = new Pace();
        p.press(0, false);
        p.release();
        assertFalse(p.due(100, 1));
    }
    @Test void keepsTheWeaponsPace() { // a sword is back after 12.5 ticks
        Pace p = new Pace();
        long last = 0;
        int hits = 0;
        p.press(0, false);
        for (long t = 1; t <= 130; t++) if (p.due(t, Math.min(1, (t - last) / 12.5f))) { p.press(t, false); last = t; hits++; }
        assertEquals(10, hits);
    }

    // Aim
    private static double[] box(double x, double y, double z) { return new double[] {x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3}; }
    @Test void straightAtItIsNoAngle() { assertEquals(0, Aim.off(EYE, AHEAD, box(0, 0, 3)).angle(), 1e-6); }
    @Test void aNearMissIsAFewDegrees() {
        var o = Aim.off(EYE, AHEAD, box(0.5, 0, 3));
        assertTrue(o.angle() > 3.3 && o.angle() < 4.4, () -> "" + o);
        assertEquals(2.71, o.distance(), 0.01);
    }
    @Test void besideIsFarOff() { assertTrue(Aim.off(EYE, AHEAD, box(2, 0, 2)).angle() > 30); }
    @Test void behindIsNothing() { assertNull(Aim.off(EYE, AHEAD, box(0, 0, -3))); }
    @Test void insideIsNoAngle() { assertEquals(0, Aim.off(EYE, AHEAD, box(0, 0, 0)).angle(), 1e-6); }
    @Test void throughABox() {
        double s = Math.sqrt(0.5);
        assertTrue(Aim.through(EYE, new double[] {0, -s, s}, new double[] {-0.5, -1, 0.5, 0.5, 0, 1.5 + 1}, 4.5));
        assertFalse(Aim.through(EYE, AHEAD, new double[] {-0.5, -1, 0.5, 0.5, 0, 1.5}, 4.5));
        assertFalse(Aim.through(EYE, new double[] {0, 0, 1}, new double[] {-1, 1, 5, 1, 2, 6}, 4.5), "out of reach");
    }

    // Row
    private static List<Cell> go(Row r, int x, int y, int z) {
        var n = r.next(new Cell(x, y, z), false);
        n.forEach(r::placed);
        return n;
    }
    @Test void theSamePlaceIsNotFilledTwice() { assertTrue(go(new Row(new Cell(0, 0, 0)), 0, 0, 0).isEmpty()); }
    @Test void theSecondBlockSettlesTheDirection() {
        Row r = new Row(new Cell(0, 0, 0));
        assertEquals(List.of(new Cell(0, 0, 1)), go(r, 0, 0, 1));
        assertArrayEquals(new int[] {0, 0, 1}, r.way());
        assertTrue(go(r, 0, 0, 0).isEmpty(), "not back");
        assertTrue(go(r, 0, 1, 2).isEmpty(), "not up");
        assertTrue(go(r, 3, 0, 2).isEmpty(), "not far to the side");
    }
    @Test void movingFastLeavesNoGap() {
        Row r = new Row(new Cell(0, 0, 0));
        go(r, 1, 0, 0);
        assertEquals(List.of(new Cell(2, 0, 0), new Cell(3, 0, 0), new Cell(4, 0, 0)), go(r, 4, 0, 0));
    }
    @Test void aWanderingAimStaysOnTheLine() {
        Row r = new Row(new Cell(0, 0, 0));
        go(r, 1, 0, 0);
        assertEquals(List.of(new Cell(2, 0, 0)), go(r, 2, 0, 1));
    }
    @Test void lookingAtTheBlockJustLaidIsNoRowTowardsThePlayer() {
        Row r = new Row(new Cell(0, 0, 0));
        Cell nearer = new Cell(0, 0, -1);
        assertFalse(r.meant(nearer, 0, 0));
        assertFalse(r.meant(nearer, 2, 0), "going sideways");
        assertTrue(r.meant(nearer, 0, -0.7), "going backwards");
        assertTrue(r.meant(new Cell(0, 1, 0), 0, 0), "a tower");
    }
    @Test void askewIsNoDirection() { assertTrue(go(new Row(new Cell(0, 0, 0)), 1, 0, 1).isEmpty()); }
    @Test void tooFarIsSomewhereElse() { assertTrue(go(new Row(new Cell(0, 0, 0)), 5, 0, 0).isEmpty()); }
    @Test void upOnlyForSomebodyWhoClimbs() {
        Row r = new Row(new Cell(0, 0, 0));
        assertTrue(r.next(new Cell(0, 1, 0), false).isEmpty());
        assertEquals(List.of(new Cell(0, 1, 0)), r.next(new Cell(0, 1, 0), true));
        r.placed(new Cell(0, 1, 0));
        assertEquals(List.of(new Cell(0, 2, 0)), r.next(new Cell(0, 2, 0), true));
        assertTrue(r.next(new Cell(1, 2, 0), true).isEmpty(), "a tower stays straight");
    }
}
