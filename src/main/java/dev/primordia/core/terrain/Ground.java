package dev.primordia.core.terrain;

/** The finished ground of a script that has land of its own: its swells, stamps and pads, as the world will make it bar caves and roughness. */
public final class Ground implements DressingField.Lie {
    private final TerrainScript script;
    private final StampField field;

    public Ground(TerrainScript script) {
        if (script.land() == null) throw new IllegalArgumentException("This script's plain ground is the game's to draw");
        this.script = script;
        this.field = new StampField(script, 0);
    }

    public StampField field() {
        return field;
    }

    @Override
    public double height(int x, int z) {
        return field.ground(x, z, script.land().at(x, z), (i, pad) -> script.land().at(pad.x(), pad.z()));
    }

    @Override
    public double slope(int x, int z) {
        return Math.hypot(height(x + 2, z) - height(x - 2, z), height(x, z + 2) - height(x, z - 2)) / 4;
    }
}
