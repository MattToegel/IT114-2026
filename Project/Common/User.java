package Project.Common;

import java.util.ArrayList;
import java.util.List;

/**
 * Identity, session progress, and the local hand for one connected user.
 * ServerThread holds this record; Server uses it for recipients and user lists.
 * Payloads may carry the record between Client and ServerThread.
 */
public class User implements java.io.Serializable {
    private final long clientId;
    private final String clientName;
    private volatile boolean ready;
    private volatile boolean away;
    private volatile boolean submitted;
    private volatile boolean isMyTurn;
    private volatile int points;
    // User lists cross the network. Sync the actual card IDs separately to their owner.
    private transient List<Integer> hand = new ArrayList<>();

    /** Return whether this connected user has stepped away from play. */
    public boolean isAway() {
        return away;
    }

    /**
     * Store the accepted presence value for this connected user.
     * @param away true while the user is away
     */
    public void setAway(boolean away) {
        this.away = away;
    }

    /** Read a safe copy for display or an owner-only sync.
     * @return the local hand, or an empty list after receiving a roster record
     */
    public List<Integer> getHand() {
        return hand == null ? List.of() : List.copyOf(hand);
    }

    /** Replace the hand with a mutable copy for later draws and plays.
     * @param cards actual IDs on the server or owner, or count-only placeholders on observers
     */
    public void setHand(List<Integer> cards) {
        hand = new ArrayList<>(cards);
    }

    /** Add one drawn card to this player on the server.
     * @param cardId the drawn card ID
     */
    public void addCard(int cardId) {
        hand.add(cardId);
    }

    /** Check whether this player can spend the requested card on the server.
     * @param cardId the requested card ID
     * @return true when the hand contains the card
     */
    public boolean hasCard(int cardId) {
        return hand.contains(cardId);
    }

    /** Spend one copy of a held card by ID on the server.
     * @param cardId the validated card ID
     */
    public void removeCardById(int cardId) {
        hand.remove(Integer.valueOf(cardId));
    }

    public User(long clientId, String clientName) {
        this.clientId = clientId;
        this.clientName = clientName;
    }

    public long getClientId() {
        return clientId;
    }

    public String getClientName() {
        return clientName;
    }

    public String getDisplayName() {
        return (clientName == null ? "Client" : clientName) + "#" + clientId;
    }

    /** The server sets this state; clients retain the received copy for display. */
    public boolean isReady() {
        return ready;
    }

    /**
     * Set authoritative readiness on the server or apply its update on a client.
     * @param ready whether this user joined the ready window
     */
    public void setReady(boolean ready) {
        this.ready = ready;
    }

        /**
     * Report public action completion without exposing a private hand.
     * @return true after a valid submission or individual-turn timeout
     */
    public boolean isSubmitted() {
        return submitted;
    }

    /**
     * Record public action completion on the server or apply its update on a client.
     * @param submitted whether this user has acted this round
     */
    public void setSubmitted(boolean submitted) {
        this.submitted = submitted;
    }

    /**
     * Let a user-list row read the server-selected turn status for this user.
     * @return true when this user owns the current turn
     */
    public boolean isMyTurn() {
        return isMyTurn;
    }

    /**
     * Store GameServer's turn decision or apply its update on the client.
     * @param myTurn whether this user owns the current turn
     */
    public void setMyTurn(boolean myTurn) {
        isMyTurn = myTurn;
    }

        /**
     * Report the public total calculated by GameServer.
     * @return this participant's current session points
     */
    public int getPoints() {
        return points;
    }

    /**
     * Set GameServer's total on the server or apply a public score update on a client.
     * @param points this participant's current session total
     */
    public void setPoints(int points) {
        this.points = points;
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
