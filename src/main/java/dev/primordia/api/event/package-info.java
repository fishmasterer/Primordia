/**
 * Primordia's events for add-ons and compatibility. Every event here is posted on NeoForge's main bus
 * ({@code NeoForge.EVENT_BUS}) on the server thread; listen with {@code NeoForge.EVENT_BUS.addListener(...)}.
 * Events that implement {@code ICancellableEvent} can be cancelled to stop the action. The full list, with when
 * each fires, is in {@code docs/events.md}.
 *
 * <p>This package is the stable surface: classes outside {@code dev.primordia.api} may change between versions.
 */
package dev.primordia.api.event;
