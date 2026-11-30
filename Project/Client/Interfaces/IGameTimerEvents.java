package Project.Client.Interfaces;

/** Countdown updates used by the game events panel. */
public interface IGameTimerEvents extends IClientEvents {
    /** Report remaining milliseconds, or zero to clear the countdown. */
    void onTimerChanged(int remainingMillis);
}
