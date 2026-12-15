package dev.primordia.core.part;

/**
 * A social display a part lets its body perform, and how strongly (the "display" field in a part file).
 *
 * @param type  a display id such as "primordia:flare"
 * @param power how impressive it is, added up over all parts
 */
public record PartDisplay(String type, int power) {
    public static final PartDisplay NONE = new PartDisplay("", 0);

    public boolean isNone() { return power <= 0 || type.isEmpty(); }
}
