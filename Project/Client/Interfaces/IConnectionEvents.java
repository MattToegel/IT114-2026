package Project.Client.Interfaces;

/** Connection events used by the window to choose the active screen. */
public interface IConnectionEvents extends IClientEvents {
    /** Report whether this client has an open connection. */
    void onConnectionChanged(boolean connected);
}
