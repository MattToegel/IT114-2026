package Project.Client.Interfaces;

import Project.Common.User;
import java.util.List;

/** Public roster updates for the player list and game controls. */
public interface IPlayerEvents extends IClientEvents {
    /** Deliver public User copies and the local ID. Views read the copies for display. */
    void onPlayersChanged(long clientId, List<User> players);
}
