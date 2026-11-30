package Project.Client.Interfaces;

/** Messages delivered to the chat and game events views. */
public interface IMessageEvents extends IClientEvents {
    /** Deliver text. The chat flag distinguishes player chat from notices and replies. */
    void onMessage(String message, boolean chat);
}
