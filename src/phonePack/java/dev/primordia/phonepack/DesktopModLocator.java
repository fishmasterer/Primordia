package dev.primordia.phonepack;

/**
 * The same updater for a computer. Copies of Play Primordia from before the move to GitHub Releases fetch {@code builds/<jar>} from the
 * builds repository and know no other place, so a small jar with this in it lies there and fetches the real one (docs/phone-pack.md).
 */
public final class DesktopModLocator extends PhoneModLocator {
    public DesktopModLocator() { super(false); }
}
