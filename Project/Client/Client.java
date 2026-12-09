package Project.Client;

import Project.Client.Interfaces.IClientEvents;
import Project.Client.Interfaces.IConnectionEvents;
import Project.Client.Interfaces.IMessageEvents;
import Project.Client.Interfaces.IPlayerEvents;
import Project.Client.Interfaces.IGameFlowEvents;
import Project.Client.Interfaces.IGameBoardEvents;
import Project.Client.Interfaces.IGameTimerEvents;
import Project.Common.*;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Scanner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;



/** Shared client library for terminal and Swing, with a background server receiver. */
public enum Client {

    INSTANCE;

    static {
        LoggerUtil.LoggerConfig config = new LoggerUtil.LoggerConfig();
        config.setFileSizeLimit(2048 * 1024);
        config.setFileCount(1);
        config.setLogLocation("client.log");
        LoggerUtil.INSTANCE.setConfig(config);
    }

    private volatile Socket server;

    private ObjectOutputStream out;

    private boolean isRunning = true;

    private String clientName;
    private int roundNumber;

    private long clientId = Constants.DEFAULT_CLIENT_ID;

    private Grid grid;

    private Map<Integer, Card> cardCatalog = new HashMap<>();


    private final ConcurrentHashMap<Long, User> knownUsers = new ConcurrentHashMap<>();





    private static final int HIDDEN_CARD_ID = 0;
    private final CopyOnWriteArrayList<IClientEvents> listeners = new CopyOnWriteArrayList<>();

    private enum Command {
        CONNECT("/connect"), DISCONNECT("/disconnect"), QUIT("/quit"),
        USERS("/users"), REVERSE("/reverse"), SET_NAME("/name"),
        READY("/ready"), RESET("/reset"), CARD("/card"), HAND("/hand"), SHOW_GRID("/showgrid");

        private final String trigger;

        /** Store the slash command spelling without changing argument text. */
        Command(String trigger) {
            this.trigger = trigger;
        }

        /** Match a command token without requiring a particular letter case. */
        static Command fromText(String token) {
            for (Command command : values()) {
                if (command.trigger.equalsIgnoreCase(token)) {
                    return command;
                }
            }
            return null;
        }
    }

    /** Check whether the current socket and output stream are available. */
    public synchronized boolean isConnected() {
        return server != null && !server.isClosed() && out != null;
    }

    /**
     * Use the terminal socket path for a Swing connection after validating its endpoint.
     * @param name chosen player name
     * @param host server hostname
     * @param port server port
     * @return true when the local connection request was sent
     * @throws IOException if the connection cannot be opened or the name cannot be sent
     */
    public synchronized boolean connectToServer(String name, String host, int port) throws IOException {
        if (isConnected() || name == null || name.isBlank()
                || host == null || host.isBlank() || port < Constants.MIN_PORT || port > Constants.MAX_PORT) {
            return false;
        }
        clientName = name.trim();
        if (!connect(host.trim(), port)) {
            return false;
        }
        try {
            sendConnectionData();
            return true;
        } catch (IOException e) {
            closeServerConnection(server);
            throw e;
        }
    }

    /** Process a Swing chat entry through the same parser as terminal input.
     * @param text chat or slash command
     * @throws IOException when a local write fails
     */
    public void sendChat(String text) throws IOException {
        if (text == null || text.isBlank()) {
            return;
        }
        if (!processClientCommand(text)) {
            sendMessage(text);
        }
    }

    /** Close only this client's current socket; Server observes its departure. */
    public synchronized void disconnectClient() {
        closeServerConnection(server);
    }

    /** Register a view before connecting so it receives the server's events as they arrive.
     * @param listener subscriber whose callbacks should return quickly
     */
    public void registerCallback(IClientEvents listener) {
        listeners.addIfAbsent(Objects.requireNonNull(listener));
    }

    /** Remove this subscriber without closing the connection.
     * @param listener subscriber to remove
     * @return whether the subscriber was registered
     */
    public boolean unregisterCallback(IClientEvents listener) {
        return listeners.remove(listener);
    }

    /** Capture the socket this window observed so a deferred close cannot affect a newer socket.
     * @param listener window being closed
     * @param views event subscribers owned by that window
     * @return cleanup for that socket, or a no-op if already detached
     */
    synchronized Runnable unregisterForClose(IClientEvents listener, IClientEvents... views) {
        for (IClientEvents view : views) {
            unregisterCallback(view);
        }
        if (!unregisterCallback(listener)) {
            return () -> {};
        }
        Socket connection = server;
        return () -> closeServerConnection(connection);
    }

    /** Copy the public roster before Swing queues its update on the EDT.
     * @return detached users sorted by client ID, with placeholder cards for public counts
     */
    private List<User> playerRows() {
        return knownUsers.values().stream()
                .sorted(Comparator.comparingLong(User::getClientId))
                .map(user -> {
                    User copy = new User(user.getClientId(), user.getClientName());
                    copy.setReady(user.isReady());
                    copy.setAway(user.isAway());
                    copy.setSubmitted(user.isSubmitted());
                    copy.setMyTurn(user.isMyTurn());
                    copy.setPoints(user.getPoints());
                    // Zero is a placeholder, so the roster never gets private card IDs.
                    copy.setHand(Collections.nCopies(user.getHand().size(), HIDDEN_CARD_ID));
                    return copy;
                })
                .toList();
    }

    /** Copy accepted board values before handing them to a view.
     * @return immutable grid rows, or an empty list when there is no board
     */
    private List<List<Integer>> boardRows() {
        if (grid == null) {
            return List.of();
        }
        List<List<Integer>> rows = new ArrayList<>();
        for (int y = 0; y < grid.getHeight(); y++) {
            List<Integer> row = new ArrayList<>();
            for (int x = 0; x < grid.getWidth(); x++) {
                row.add(grid.getValue(x, y));
            }
            rows.add(List.copyOf(row));
        }
        return List.copyOf(rows);
    }

    /** Look up the private hand in the public card catalog.
     * @return held cards with known definitions
     */
    private List<Card> cardsInHand() {
        return localHand().stream().map(cardCatalog::get).filter(Objects::nonNull).toList();
    }

    /** Deliver an event to objects implementing its interface.
     * @param eventType interface for this event
     * @param callback method to call on each matching object
     */
    private <T extends IClientEvents> void passToUICallback(Class<T> eventType, Consumer<T> callback) {
        for (IClientEvents listener : listeners) {
            if (eventType.isInstance(listener)) {
                callback.accept(eventType.cast(listener));
            }
        }
    }

    /** Give the views detached User copies for this roster update. */
    private void emitPlayers() {
        if (!listeners.isEmpty()) {
            List<User> players = playerRows();
            passToUICallback(IPlayerEvents.class, listener -> listener.onPlayersChanged(clientId, players));
        }
    }

    /** Notify subscribers with one shared copy after a board change. */
    private void emitBoard() {
        if (!listeners.isEmpty()) {
            List<List<Integer>> cells = boardRows();
            passToUICallback(IGameBoardEvents.class, listener -> listener.onBoardChanged(cells));
        }
    }

    /** Notify subscribers after received hand or card definitions change. */
    private void emitHand() {
        if (!listeners.isEmpty()) {
            List<Card> cards = cardsInHand();
            passToUICallback(IGameBoardEvents.class, listener -> listener.onHandChanged(cards));
        }
    }

    /** Open streams in header-safe order and start a background receiver. */
    private synchronized boolean connect(String host, int port) throws IOException {
        if (isConnected()) {
            showCommandReply("Already connected. Use /disconnect first");
            return false;
        }
        Socket candidate = new Socket();
        try {
            candidate.connect(new InetSocketAddress(host, port), Constants.SETUP_TIMEOUT_MS);
            candidate.setSoTimeout(Constants.SETUP_TIMEOUT_MS);
            ObjectOutputStream output = new ObjectOutputStream(candidate.getOutputStream());
            output.flush();
            ObjectInputStream input = new ObjectInputStream(candidate.getInputStream());
            candidate.setSoTimeout(0);
            server = candidate;
            out = output;
            new Thread(() -> listenToServer(candidate, input)).start();
            LoggerUtil.INSTANCE.info("Connection opened");
            return true;
        } catch (IOException e) {
            try {
                candidate.close();
            } catch (IOException closeError) {
                LoggerUtil.INSTANCE.info("Could not close failed connection: " + closeError.getMessage());
            }
            throw e;
        }
    }

    /** Handle a recognized slash command and leave ordinary chat text to the caller. */
    private boolean processClientCommand(String text) throws IOException {
        String[] parts = text.strip().split("\\s+", 2);
        Command command = Command.fromText(parts[0]);
        if (command == null) {
            return false;
        }
        String arguments = parts.length == 2 ? parts[1] : "";
        switch (command) {
            case CONNECT:
                if (clientName == null || clientName.isBlank()) {
                    showCommandReply("Set a name with /name <name> before connecting");
                    return true;
                }
                String[] endpoint = arguments.split(":", -1);
                if (endpoint.length != 2 || endpoint[0].isBlank()) {
                    showCommandReply("Use /connect <host>:<port>");
                    return true;
                }
                try {
                    int port = Integer.parseInt(endpoint[1]);
                    if (port < Constants.MIN_PORT || port > Constants.MAX_PORT) {
                        showCommandReply("Port must be between " + Constants.MIN_PORT + " and " + Constants.MAX_PORT);
                    } else {
                        if (connect(endpoint[0], port)) {
                            sendConnectionData();
                        }
                    }
                } catch (NumberFormatException e) {
                    showCommandReply("Port must be a whole number");
                } catch (IOException e) {
                    showCommandReply("Connection failed: " + e.getMessage());
                    closeServerConnection(server);
                }
                return true;
            case SET_NAME:
                if (isConnected()) {
                    showCommandReply("Disconnect before changing your name");
                } else if (arguments.isBlank()) {
                    showCommandReply("Use /name <name>");
                } else {
                    clientName = arguments;
                    showCommandReply("Name set to " + arguments);
                }
                return true;
            case USERS:
                StringBuilder builder = new StringBuilder("Known clients:\n");
                knownUsers.values().forEach(user -> builder.append(
                        user.getDisplayName() + (user.isReady() ? " [ready]" : " [not ready]")
                                + (user.isMyTurn() ? " [current turn]" : "")
                                + (user.isSubmitted() ? " [submitted]" : " [not submitted]")
                                + " points: " + user.getPoints()
                                + " cards: " + user.getHand().size() + "\n"));
                showCommandReply(builder.toString());
                return true;
            case REVERSE:
                sendReverse(arguments);
                return true;
            case READY:
                sendReady();
                return true;
            case RESET:
                sendReset();
                return true;
            case CARD:
                String[] values = arguments.trim().split("\\s+");
                if (values.length != 3) {
                    showCommandReply("Use /card <cardId> <x> <y>");
                    return true;
                }
                try {
                    sendCardAction(Integer.parseInt(values[0]), Integer.parseInt(values[1]),
                            Integer.parseInt(values[2]));
                } catch (NumberFormatException e) {
                    showCommandReply("Use whole numbers for /card");
                }
                return true;
            case HAND:
                showHand();
                return true;
            case SHOW_GRID:
                showGrid();
                return true;
            case DISCONNECT:
                sendDisconnect();
                return true;
            case QUIT:
                isRunning = false;
                closeServerConnection(server);
                return true;
            default:
                return false;
        }
    }

    /**
     * Send this client's READY intent; only the server confirms readiness.
     * Called by the terminal command or the matching Swing button.
     * @throws IOException if the request cannot be written to the server
     */
    public void sendReady() throws IOException {
        sendAction(PayloadType.READY, null);
    }

    /**
     * Send the value requested from the roster button. The server confirms the change.
     * @param away true to go away, false to return
     * @throws IOException if the request cannot be written
     */
    public void sendAway(boolean away) throws IOException {
        BoolPayload payload = new BoolPayload();
        payload.setPayloadType(PayloadType.AWAY);
        payload.setValue(away);
        sendToServer(payload);
    }

    /**
     * Send this client's RESET intent; GameServer checks participant eligibility.
     * Called by processClientCommand() for the matching slash command.
     * @throws IOException if the request cannot be written to the server
     */
    private void sendReset() throws IOException {
        sendAction(PayloadType.RESET, null);
    }

    /**
     * Called during connection setup after both object streams are ready.
     * Bundles the chosen name as CLIENT_CONNECT so the server can register this client.
     *
     * @throws IOException if writing the connection request fails
     */
    private void sendConnectionData() throws IOException {
        ConnectionPayload payload = new ConnectionPayload();
        payload.setPayloadType(PayloadType.CLIENT_CONNECT);
        payload.setClientName(clientName);
        sendToServer(payload);
    }

    /**
     * Called by keyboard-input handling for text that is not a slash command.
     * Uses sendAction() to bundle a MESSAGE request.
     *
     * @param message the text entered by the user
     * @throws IOException if writing to the server fails
     */
    private void sendMessage(String message) throws IOException {
        sendAction(PayloadType.MESSAGE, message);
    }

    /**
     * Called by command handling for /reverse.
     * Sends a REVERSE request; the server performs the reversal.
     *
     * @param message the text following the command
     * @throws IOException if writing to the server fails
     */
    private void sendReverse(String message) throws IOException {
        sendAction(PayloadType.REVERSE, message);
    }

    /**
     * Called by command handling for /disconnect.
     * Sends a disconnect request without ending keyboard input, allowing reconnect.
     *
     * @throws IOException if writing the request fails
     */
    private void sendDisconnect() throws IOException {
        sendAction(PayloadType.DISCONNECT, null);
    }

    /**
     * Shared bundling method for simple chat and command requests.
     * Called by command handling and the action-specific send methods.
     *
     * @param type the action the server should process
     * @param message the action's text, or null when no text is needed
     * @throws IOException if writing the request fails
     */
    private void sendAction(PayloadType type, String message) throws IOException {
        Payload payload = new Payload();
        payload.setPayloadType(type);
        payload.setMessage(message);
        sendToServer(payload);
    }

    /**
     * Shared transport method called after a send method bundles a payload.
     * Serializes writes on the current connection; when disconnected, prints
     * connection guidance and returns without sending.
     *
     * @param payload the already bundled request
     * @throws IOException if writing to an established connection fails
     */
    private synchronized void sendToServer(Payload payload) throws IOException {
        if (!isConnected()) {
            LoggerUtil.INSTANCE.info("Not connected; use /connect <host>:<port>");
            return;
        }
        out.writeObject(payload);
        out.flush();
        out.reset();
    }

    /** Receive data for this socket until it closes or reading fails. */
    private void listenToServer(Socket connection, ObjectInputStream input) {
        try (input) {
            while (!connection.isClosed()) {
                try {
                    Payload payload = (Payload) input.readObject();
                    synchronized (this) {
                        if (server == connection && !connection.isClosed()) {
                            processPayload(payload);
                        }
                    }
                } catch (ClassCastException e) {
                    LoggerUtil.INSTANCE.info("Ignoring an invalid server payload");
                }
            }
        } catch (IOException | ClassNotFoundException e) {
            if (!connection.isClosed()) {
                LoggerUtil.INSTANCE.info("Connection ended: " + e.getMessage());
            }
        } finally {
            // A finished old receiver cannot clear a subsequently opened connection.
            closeServerConnection(connection);
        }
    }

    /** Route each incoming payload to its matching process method. */
    private void processPayload(Payload payload) {
        if (Constants.LOG_PAYLOADS && payload != null
                && payload.getPayloadType() != PayloadType.TIMER_SYNC) {
            LoggerUtil.INSTANCE.info(payload);
        }
        if (payload == null || payload.getPayloadType() == null) {
            LoggerUtil.INSTANCE.info("Ignoring an invalid server payload");
            return;
        }
        switch (payload.getPayloadType()) {
            case SERVER_SYNC:
                processServerSync((UserListPayload) payload);
                break;
            case CLIENT_ID:
                processClientId((ConnectionPayload) payload);
                break;
            case SERVER_JOIN:
                processServerJoin((ConnectionPayload) payload);
                break;
            case SERVER_LEAVE:
                processServerLeave(payload);
                break;
            case MESSAGE:
                processMessage(payload);
                break;
            case REVERSE:
                processReverse(payload);
                break;
            case GAME_PHASE_SYNC:
                processGamePhase(payload);
                break;
            case PLAYER_READY_STATUS:
                processPlayerReadyStatus((BoolPayload) payload);
                break;
            case PLAYER_AWAY_STATUS:
                processPlayerAwayStatus((BoolPayload) payload);
                break;
            case TURN_STATUS:
                processTurnStatus((BoolPayload) payload);
                break;
            case GRID_SEED_SYNC:
                processGridSeed((GridSeedPayload) payload);
                break;
            case GRID_CELL_SYNC:
                processGridCell((GridCellPayload) payload);
                break;
            case CARD_CATALOG_SYNC:
                processCardCatalog((CardCatalogPayload) payload);
                break;
            case CARD_HAND_SYNC:
                processCardHand((CardHandPayload) payload);
                break;
            case CARD_COUNT_SYNC:
                processCardCount((IntPayload) payload);
                break;
            case TIMER_SYNC:
                processTimerSync((IntPayload) payload);
                break;
            case POINTS:
                processPoints((IntPayload) payload);
                break;
            case ROUND_SYNC:
                processRound((IntPayload) payload);
                break;
            case CURRENT_TURN:
                processCurrentTurn(payload);
                break;
            case DISCONNECT:
                processDisconnect();
                break;
            default:
                break;
        }
    }

    /**
     * Apply the authoritative phase before notifying views. INACTIVE clears the
     * session, while EVALUATION closes the turn and leaves scores visible.
     * @param payload the public phase update
     */
    private void processGamePhase(Payload payload) {
        Phase phase = Phase.valueOf(payload.getMessage());
        if (phase == Phase.INACTIVE) {
            clearSession();
        } else if (phase == Phase.EVALUATION) {
            knownUsers.values().forEach(user -> user.setMyTurn(false));
        }
        LoggerUtil.INSTANCE.info("Game phase: " + phase);
        passToUICallback(IGameFlowEvents.class, listener -> listener.onPhaseChanged(phase));
        if (phase == Phase.INACTIVE || phase == Phase.EVALUATION) {
            emitPlayers();
        }
    }

    /** Clear game data while keeping connected users and their identities available for chat. */
    private void clearSession() {
        roundNumber = 0;
        grid = null;
        cardCatalog.clear();
        for (User user : knownUsers.values()) {
            user.setReady(false);
            user.setMyTurn(false);
            user.setSubmitted(false);
            user.setPoints(0);
            user.setHand(List.of());
        }
    }

    /**
     * Apply the server's readiness update to the local User used by /users; sending /ready alone does not mark it ready.
     * @param payload the participant ID and authoritative readiness value
     */
    private void processPlayerReadyStatus(BoolPayload payload) {
        User user = knownUsers.get(payload.getClientId());
        if (user != null) {
            user.setReady(payload.getValue());
            LoggerUtil.INSTANCE.info(user.getDisplayName()
                    + (user.isReady() ? " ready" : " not ready"));
            emitPlayers();
        }
    }

    /**
     * Apply the server's accepted Away status and refresh the views.
     * @param payload the affected user ID and accepted status
     */
    private void processPlayerAwayStatus(BoolPayload payload) {
        User user = knownUsers.get(payload.getClientId());
        if (user != null) {
            user.setAway(payload.getValue());
            emitPlayers();
        }
    }

    /**
     * Apply a GameServer-owned public score to the local User.
     * @param payload the participant ID and authoritative total
     */
    private void processPoints(IntPayload payload) {
        User user = knownUsers.get(payload.getClientId());
        if (user != null) {
            user.setPoints(payload.getValue());
            LoggerUtil.INSTANCE.info(user.getDisplayName()
                    + " points: " + user.getPoints());
            emitPlayers();
        }
    }

    /**
     * Called by processPayload() for SERVER_SYNC.
     * Refresh the public user records while retaining hands added by card messages.
     *
     * @param userList the public user records received from the server
     */
    private void processServerSync(UserListPayload userList) {
        for (User user : userList.getUsers()) {
            User previous = knownUsers.get(user.getClientId());
            if (previous != null) {
                user.setHand(previous.getHand());
            }
            knownUsers.put(user.getClientId(), user);
        }
        emitPlayers();
    }

    /**
     * Called by processPayload() for CLIENT_ID, the registration confirmation.
     * Records the assigned identity and tells the UI the accepted name.
     *
     * @param confirmation the accepted name and assigned positive ID
     */
    private void processClientId(ConnectionPayload confirmation) {
        clientId = confirmation.getClientId();
        knownUsers.put(clientId, new User(clientId, confirmation.getClientName()));
        LoggerUtil.INSTANCE.info(TextFX.colorize(
                "Connected as " + confirmation.getClientName() + "#" + clientId, TextFX.Color.GREEN));
        passToUICallback(IConnectionEvents.class,
                listener -> listener.onConnectionChanged(true, confirmation.getClientName()));
        emitPlayers();
    }

    /**
     * Called by processPayload() for SERVER_JOIN.
     * Adds the user to the roster and sends the join notice to chat.
     *
     * @param connection the identity of the user who joined
     */
    private void processServerJoin(ConnectionPayload connection) {
        User user = new User(connection.getClientId(), connection.getClientName());
        knownUsers.putIfAbsent(user.getClientId(), user);
        String message = user.getDisplayName() + " joined";
        LoggerUtil.INSTANCE.info(TextFX.colorize(message, TextFX.Color.GREEN));
        passToUICallback(IMessageEvents.class, listener -> listener.onMessage(message, true));
        emitPlayers();
    }

    /**
     * Called by processPayload() for SERVER_LEAVE.
     * Removes the user from the roster and sends the leave notice to chat.
     *
     * @param payload the ID of the user who left; the name is already stored locally
     */
    private void processServerLeave(Payload payload) {
        User user = knownUsers.remove(payload.getClientId());
        if (user != null) {
            String message = user.getDisplayName() + " left";
            LoggerUtil.INSTANCE.info(TextFX.colorize(message, TextFX.Color.YELLOW));
            passToUICallback(IMessageEvents.class, listener -> listener.onMessage(message, true));
            emitPlayers();
        }
    }

    /**
     * Show the reverse-command reply in Chat and in the terminal log.
     * @param payload the completed reverse-command result
     */
    private void processReverse(Payload payload) {
        LoggerUtil.INSTANCE.info(TextFX.colorize(payload.getMessage(), TextFX.Color.CYAN));
        String message = payload.getMessage();
        if (message != null) {
            passToUICallback(IMessageEvents.class, listener -> listener.onMessage(message, true));
        }
    }

    /**
     * Called by processPayload() for MESSAGE responses.
     * Displays ordinary chat or a server-authored notice; reverse results have their own handler.
     *
     * @param payload the server message containing display text
     */
    private void processMessage(Payload payload) {
        String message = payload.getMessage();
        if (message == null) {
            return;
        }
        boolean chat = payload.getClientId() != Constants.DEFAULT_CLIENT_ID;
        LoggerUtil.INSTANCE.info(chat ? message : TextFX.colorize(message, TextFX.Color.CYAN));
        passToUICallback(IMessageEvents.class, listener -> listener.onMessage(message, chat));
    }

    /** Store approximate remaining time for display; only Server expires turns.
     * @param payload nonnegative remaining milliseconds
     */
    private void processTimerSync(IntPayload payload) {
        int milliseconds = Math.max(0, payload.getValue());
        passToUICallback(IGameTimerEvents.class, listener -> listener.onTimerChanged(milliseconds));
    }

    /**
     * Called by processPayload() if the server sends a DISCONNECT response.
     * Closes this connection while leaving keyboard input available for reconnect.
     */
    private void processDisconnect() {
        closeServerConnection(server);
    }

    /** Close this socket and clear shared fields only if it is still current. */
    private synchronized void closeServerConnection(Socket connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (IOException e) {
            LoggerUtil.INSTANCE.info("Could not close connection: " + e.getMessage());
        }
        if (server == connection) {
            server = null;
            out = null;
            clientId = Constants.DEFAULT_CLIENT_ID;
            knownUsers.clear();
            clearSession();
            LoggerUtil.INSTANCE.info(TextFX.colorize("Disconnected", TextFX.Color.YELLOW));
            passToUICallback(IConnectionEvents.class, listener -> listener.onConnectionChanged(false, ""));
        }
    }

    /** Read keyboard input until quit or end-of-input, then close the connection. */
    public void start() {
        try (Scanner input = new Scanner(System.in)) {
            while (isRunning && input.hasNextLine()) {
                try {
                    String text = input.nextLine();
                    if (!processClientCommand(text)) {
                        sendMessage(text);
                    }
                } catch (IOException e) {
                    LoggerUtil.INSTANCE.info("Send failed: " + e.getMessage());
                    closeServerConnection(server);
                }
            }
        } finally {
            closeServerConnection(server);
        }
    }

    /**
     * Send a card play from the terminal or Swing. GameServer validates the card and target.
     * @param cardId card ID from this client's private hand
     * @param x target column
     * @param y target row
     * @throws IOException when the local write fails
     */
    public void sendCardAction(int cardId, int x, int y) throws IOException {
        CardActionPayload payload = new CardActionPayload();
        payload.setPayloadType(PayloadType.CARD_ACTION);
        payload.setCardId(cardId);
        payload.setX(x);
        payload.setY(y);
        sendToServer(payload);
    }

    /** Read the owner-only IDs stored on this client’s User.
     * @return actual local card IDs, or an empty hand before registration
     */
    private List<Integer> localHand() {
        User user = knownUsers.get(clientId);
        return user == null ? List.of() : user.getHand();
    }

    /** Send a local slash command reply to the terminal and Swing chat. */
    private void showCommandReply(String message) {
        LoggerUtil.INSTANCE.info(message);
        passToUICallback(IMessageEvents.class, listener -> listener.onMessage(message, true));
    }

    /** Show the local player's private hand in a single command reply. */
    private synchronized void showHand() {
        List<Integer> hand = localHand();
        StringBuilder message = new StringBuilder("Your hand: ");
        message.append(hand);
        for (int id : hand) {
            message.append(System.lineSeparator()).append(cardCatalog.get(id));
        }
        showCommandReply(message.toString());
    }

    /** Show the latest server-confirmed grid as a command reply. */
    private synchronized void showGrid() {
        showCommandReply(grid == null ? "No active grid" : grid.toString());
    }

    /** Apply a public acted flag to the local User used by /users.
     * @param payload participant ID and server-confirmed flag
     */
    private void processTurnStatus(BoolPayload payload) {
        User user = knownUsers.get(payload.getClientId());
        if (user != null) {
            user.setSubmitted(payload.getValue());
            LoggerUtil.INSTANCE.info(user.getDisplayName()
                    + (user.isSubmitted() ? " has acted" : " has not acted"));
            emitPlayers();
        }
    }

    /** Rebuild the starting board and notify the view. A zero-size seed from Cards still clears it.
     * @param payload authoritative dimensions and seed
     */
    private void processGridSeed(GridSeedPayload payload) {
        if (payload.getWidth() == 0 && payload.getHeight() == 0) {
            grid = null;
            emitBoard();
        } else if (payload.getWidth() > 0 && payload.getHeight() > 0
                && payload.getWidth() <= 100 && payload.getHeight() <= 100) {
            grid = new Grid(payload.getWidth(), payload.getHeight(), payload.getSeed());
            emitBoard();
        }
    }

    /** Apply one authoritative cell update.
     * @param payload cell coordinate and value sent by the server
     */
    private void processGridCell(GridCellPayload payload) {
        if (grid != null && grid.contains(payload.getX(), payload.getY())) {
            grid.setValue(payload.getX(), payload.getY(), payload.getValue());
            emitBoard();
        }
    }

    /** Replace the public card definitions used to display held card IDs.
     * @param payload catalog sent to all clients
     */
    private void processCardCatalog(CardCatalogPayload payload) {
        cardCatalog.clear();
        for (Card card : payload.getCards()) {
            cardCatalog.put(card.getId(), card);
        }
        emitHand();
    }

    /** Replace this connection's private hand.
     * @param payload owner-only card IDs
     */
    private void processCardHand(CardHandPayload payload) {
        User owner = knownUsers.get(clientId);
        if (owner != null) {
            owner.setHand(payload.getCardIds());
            LoggerUtil.INSTANCE.info("Your hand: " + owner.getHand());
            emitHand();
            emitPlayers();
        }
    }

    /** Store one placeholder per card on another player for the public roster.
     * @param payload participant ID and card count
     */
    private void processCardCount(IntPayload payload) {
        User player = knownUsers.get(payload.getClientId());
        if (player != null && player.getClientId() != clientId) {
            // Real card IDs are positive. Zero stands for an unknown card.
            player.setHand(Collections.nCopies(payload.getValue(), HIDDEN_CARD_ID));
        }
        LoggerUtil.INSTANCE.info("Player " + payload.getClientId()
                + " has " + payload.getValue() + " cards");
        emitPlayers();
    }

    /** Start the course's terminal client. */
    public static void main(String[] args) {
        Client.INSTANCE.start();
    }

    /**
     * Display the first known round without changing the roster received at login.
     * Clear acted flags when an established session advances to a new round.
     * @param payload the authoritative round number
     */
    private void processRound(IntPayload payload) {
        int round = payload.getValue();
        boolean nextRound = roundNumber > 0 && round > roundNumber;
        roundNumber = round;
        if (nextRound) {
            knownUsers.values().forEach(user -> user.setSubmitted(false));
            emitPlayers();
        }
        LoggerUtil.INSTANCE.info("Round " + round);
        passToUICallback(IGameFlowEvents.class, listener -> listener.onRoundChanged(round));
    }

    /**
     * Apply the public turn owner to each known User for terminal and UI display.
     * GameServer still validates actions against the selected turn.
     * @param payload the owner ID selected by GameServer
     */
    private void processCurrentTurn(Payload payload) {
        for (User user : knownUsers.values()) {
            user.setMyTurn(user.getClientId() == payload.getClientId());
        }
        LoggerUtil.INSTANCE.info("Current turn: " + payload.getClientId());
        emitPlayers();
    }
}
