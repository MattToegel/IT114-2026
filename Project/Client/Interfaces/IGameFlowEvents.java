package Project.Client.Interfaces;

import Project.Common.Phase;

/** Phase and round updates used by the game and the notices panel. */
public interface IGameFlowEvents extends IClientEvents {
    /** Report the authoritative phase, including the end of a session. */
    void onPhaseChanged(Phase phase);

    /** Report the new round. Views that only show phase can omit this callback. */
    default void onRoundChanged(int round) {}
}
