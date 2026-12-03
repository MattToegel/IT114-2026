package Project.Client.Interfaces;

/** Messages delivered to the chat and game events views. */
public interface IMessageEvents extends IClientEvents {
    /** Deliver text to the chat transcript when showInChat is true, or to game events otherwise. */
    void onMessage(String message, boolean showInChat);
}
