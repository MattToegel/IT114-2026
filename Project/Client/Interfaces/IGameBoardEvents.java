package Project.Client.Interfaces;

import Project.Common.Card;
import java.util.List;

/** Accepted game data used by the view that owns the board and hand. */
public interface IGameBoardEvents extends IClientEvents {
    /** Deliver immutable board rows. */
    void onBoardChanged(List<List<Integer>> cells);

    /** Deliver the local player's held cards. */
    void onHandChanged(List<Card> cards);
}
