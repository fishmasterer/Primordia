package dev.primordia.core.sim;

import java.util.UUID;

/**
 * One member of a group, kept as data. An entity is only spawned to show it while a player is near.
 *
 * @param id      stable id; a shown entity carries it, so the record and the entity find each other
 * @param species the member's species (species registry id); the body comes from there
 * @param role    its job ({@link Roles}); jobs and work orders are built on this later
 * @param health  0 to 1; a shown entity's health is written back when it's hidden
 * @param ageDays days since it joined or hatched
 */
public record SimMember(UUID id, UUID species, String role, float health, int ageDays) {
    public SimMember {
        role = role == null || role.isEmpty() ? Roles.IDLE : role;
        health = Math.max(0f, Math.min(1f, health));
        ageDays = Math.max(0, ageDays);
    }

    public SimMember withHealth(float h) {
        return new SimMember(id, species, role, h, ageDays);
    }

    public SimMember withRole(String r) {
        return new SimMember(id, species, r, health, ageDays);
    }

    public SimMember older(int days) {
        return new SimMember(id, species, role, Math.min(1f, health + 0.25f * days), ageDays + days);
    }
}
