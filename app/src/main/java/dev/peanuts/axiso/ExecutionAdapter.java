package dev.peanuts.axiso;

import java.util.List;

/**
 * One execution engine of Axiso (Axiso 2.0, execution adapters). A new engine is added by implementing this interface and
 * registering it in {@link ExecutionAdapters}; the rest of the app asks the registry instead of testing platform names.
 * <ul>
 * <li>{@link State#READY}: the engine is in this build and can start a game of its platform once the player supplies the files.</li>
 * <li>{@link State#NEEDS_SETUP}: the engine is in this build, but the game must be imported or built first.</li>
 * <li>{@link State#NOT_BUILT}: the engine is planned and is not in this build yet.</li>
 * <li>{@link State#UNAVAILABLE}: the engine cannot be in this app (another app supplies it, or the method does not fit).</li>
 * </ul>
 * A state is a fact about this build. It is never a guess, and no adapter reports READY without code behind it.
 */
public interface ExecutionAdapter {
    enum State { READY, NEEDS_SETUP, NOT_BUILT, UNAVAILABLE }

    Platform platform();

    State state();

    /** One sentence for the player: what this engine does, or why it is not here */
    String detail();

    /** The files the player must supply; empty when none */
    List<String> requirements();
}
