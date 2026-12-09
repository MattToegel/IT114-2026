package Project.Client;

import Project.Client.Interfaces.IConnectionEvents;
import Project.Client.Views.ChatView;
import Project.Client.Views.ConnectionView;
import Project.Client.Views.GameEventsView;
import Project.Client.Views.GameView;
import Project.Client.Views.UserDetailsView;
import Project.Client.Views.UserListView;
import Project.Common.Constants;
import Project.Common.Phase;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;

/** Navigate the Swing screens, forward user actions, and respond to connection events. */
public final class ClientUI extends JPanel implements IConnectionEvents {
    private static final String WINDOW_TITLE = "UCID Grid and Cards";
    private static final String CONNECTION_CARD = "connection";
    private static final String DETAILS_CARD = "details";
    private static final String GAME_CARD = "game";
    private static final Dimension START_SIZE = new Dimension(1100, 720);
    private static final Dimension MIN_SIZE = new Dimension(850, 580);
    private static final int INVALID_PORT = 0;

    private final Client client = Client.INSTANCE;
    private final ExecutorService actions = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "client-ui-actions");
        thread.setDaemon(true);
        return thread;
    });
    private final CardLayout screenLayout = new CardLayout();
    private final JPanel screens = new JPanel(screenLayout);
    private final ConnectionView connectionView = new ConnectionView(this::showUserDetails);
    private final UserDetailsView userDetailsView = new UserDetailsView(
            () -> screenLayout.show(screens, CONNECTION_CARD), this::connectFromFields);
    private final ChatView chatView = new ChatView(this::updateView, text -> enqueue(() -> send(() -> client.sendChat(text))));
    private final UserListView users = new UserListView(this::updateView,
            away -> enqueue(() -> send(() -> client.sendAway(away))));
    private final GameEventsView events = new GameEventsView(this::updateView);
    private final GameView game = new GameView(this::updateView,
            () -> enqueue(() -> send(client::sendReady)),
            (cardId, x, y) -> enqueue(() -> send(() -> client.sendCardAction(cardId, x, y))));
    private boolean closed;

    /** Assemble the connection, identity, and chat-and-game cards on the EDT. */
    public ClientUI() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Construct ClientUI on the EDT");
        }
        setLayout(new BorderLayout());
        screens.add(connectionView, CONNECTION_CARD);
        screens.add(userDetailsView, DETAILS_CARD);
        screens.add(buildChatGameView(), GAME_CARD);
        add(screens, BorderLayout.CENTER);
        screenLayout.show(screens, CONNECTION_CARD);
    }

    /** Put the chat and roster alongside the game and its event feed. */
    private JPanel buildChatGameView() {
        JPanel chat = new JPanel(new BorderLayout(6, 6));
        users.setPreferredSize(new Dimension(155, 120));
        chat.add(users, BorderLayout.WEST);
        chat.add(chatView, BorderLayout.CENTER);
        JPanel gameWithEvents = new JPanel(new BorderLayout(6, 6));
        gameWithEvents.add(game, BorderLayout.CENTER);
        gameWithEvents.add(events, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, chat, gameWithEvents);
        split.setResizeWeight(0.45);

        JPanel combined = new JPanel(new BorderLayout());
        JButton disconnect = new JButton("Disconnect");
        disconnect.addActionListener(event -> enqueue(client::disconnectClient));
        JPanel bar = new JPanel();
        bar.add(disconnect);
        combined.add(bar, BorderLayout.NORTH);
        combined.add(split, BorderLayout.CENTER);
        return combined;
    }

    /** Attach once after constructing the frame and register a close cleanup. */
    public void showWindow() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Show ClientUI on the EDT");
        }
        JFrame frame = new JFrame(WINDOW_TITLE);
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.setContentPane(this);
        frame.setSize(START_SIZE);
        frame.setMinimumSize(MIN_SIZE);
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                closeView();
            }
        });
        registerCallbacks();
        frame.setVisible(true);
    }

    /** Register each view before opening a socket. */
    void registerCallbacks() {
        client.registerCallback(this);
        client.registerCallback(chatView);
        client.registerCallback(users);
        client.registerCallback(game);
        client.registerCallback(events);
    }

    /** Detach this view and close only the connection it still observes. */
    void closeView() {
        if (closed) {
            return;
        }
        closed = true;
        events.showTime(0);
        actions.execute(client.unregisterForClose(this, chatView, users, game, events));
        actions.shutdown();
    }

    /** Advance to the name screen only after accepting the server address and port. */
    private void showUserDetails() {
        if (connectionView.getHost().isEmpty() || readPort() == INVALID_PORT) {
            connectionView.showStatus("Enter a host and port from " + Constants.MIN_PORT + " to " + Constants.MAX_PORT);
            return;
        }
        connectionView.showStatus("Choose a server");
        screenLayout.show(screens, DETAILS_CARD);
    }

    /** Read the address form's port, returning zero for invalid input. */
    private int readPort() {
        try {
            int port = Integer.parseInt(connectionView.getPort());
            return port >= Constants.MIN_PORT && port <= Constants.MAX_PORT ? port : INVALID_PORT;
        } catch (NumberFormatException e) {
            return INVALID_PORT;
        }
    }

    /** Take values from both forms and connect on the socket worker. */
    private void connectFromFields() {
        String name = userDetailsView.getUserName();
        String host = connectionView.getHost();
        int port = readPort();
        if (name.isEmpty() || host.isEmpty() || port == INVALID_PORT) {
            userDetailsView.showStatus("Enter a name and valid server address", false);
            return;
        }
        userDetailsView.showStatus("Connecting...", true);
        enqueue(() -> {
            try {
                if (!client.connectToServer(name, host, port)) {
                    showConnectionError("Check the name and server address, or disconnect before trying again");
                }
            } catch (IOException e) {
                showConnectionError("Connection failed: " + e.getMessage());
            }
        });
    }

    /** Leave the name screen open so the user can retry a failed connection. */
    private void showConnectionError(String message) {
        updateView(() -> userDetailsView.showStatus(message, false));
    }

    private interface Sending { void run() throws IOException; }

    /** Queue one ordered socket action from a Swing control.
     * @param command socket action to queue
     */
    private void send(Sending command) {
        try {
            command.run();
        } catch (IOException e) {
            events.onMessage("Send failed: " + e.getMessage(), false);
            client.disconnectClient();
        }
    }

    /** All UI-triggered network operations use this one ordered worker. */
    void enqueue(Runnable action) {
        if (!closed) {
            actions.execute(action);
        }
    }

    /** Queue one widget update and ignore callbacks for a closed view.
     * @param update short Swing work to run on the EDT
     */
    private void updateView(Runnable update) {
        SwingUtilities.invokeLater(() -> {
            if (!closed) {
                update.run();
            }
        });
    }

    /** Update the window title and switch screens after a connection event. */
    @Override
    public void onConnectionChanged(boolean connected, String clientName) {
        updateView(() -> {
            if (getTopLevelAncestor() instanceof JFrame frame) {
                frame.setTitle(connected ? WINDOW_TITLE + " - " + clientName : WINDOW_TITLE);
            }
            if (!connected) {
                users.showPlayers(Constants.DEFAULT_CLIENT_ID, List.of());
                game.showPhase(Phase.INACTIVE);
                chatView.clear();
                events.clear();
                userDetailsView.showStatus("Enter a name to join", false);
                connectionView.showStatus("Disconnected. Choose a server to reconnect.");
            }
            screenLayout.show(screens, connected ? GAME_CARD : CONNECTION_CARD);
        });
    }

    /** Start the GUI on the EDT while retaining the terminal entry point. */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientUI().showWindow());
    }
}
