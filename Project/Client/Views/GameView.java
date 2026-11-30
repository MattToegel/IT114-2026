package Project.Client.Views;

import Project.Client.Interfaces.IGameBoardEvents;
import Project.Client.Interfaces.IGameFlowEvents;
import Project.Client.Interfaces.IPlayerEvents;
import Project.Common.User;
import Project.Common.Card;
import Project.Common.Phase;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Pick the ready or play controls from the current server phase. */
public final class GameView extends JPanel implements IGameFlowEvents, IPlayerEvents, IGameBoardEvents {
    private static final String READY_CARD = "ready";
    private static final String PLAY_CARD = "play";

    private record CardChoice(int id, int modifier) {
        @Override
        public String toString() {
            return "Card " + id + " (" + (modifier >= 0 ? "+" : "") + modifier + ")";
        }
    }

    /** The game screen sends card ID and board coordinates to ClientUI. */
    @FunctionalInterface
    public interface CardPlay {
        /** Request a play with the selected card and cell. */
        void play(int cardId, int x, int y);
    }

    private final Consumer<Runnable> updateView;
    private final CardPlay play;
    private final CardLayout phaseLayout = new CardLayout();
    private final JPanel phaseCards = new JPanel(phaseLayout);
    private final JLabel phaseLabel = new JLabel("Phase: INACTIVE");
    private final JLabel roundLabel = new JLabel("Round: 0");
    private final JLabel readyLabel = new JLabel("Ready: 0");
    private final JLabel turnLabel = new JLabel("Current turn: none");
    private final JButton readyButton = new JButton("Mark Ready");
    private final JButton resetButton = new JButton("Reset Session");
    private final JComboBox<CardChoice> handBox = new JComboBox<>();
    private final JPanel gridPanel = new JPanel();
    private JButton[][] cells = new JButton[0][0];
    private boolean ready;
    private boolean myTurn;
    private Phase phase = Phase.INACTIVE;

    /** Build the phase status, ready screen, and board controls on the EDT. */
    public GameView(Consumer<Runnable> updateView, Runnable markReady, Runnable reset, CardPlay play) {
        super(new BorderLayout(6, 6));
        this.updateView = updateView;
        this.play = play;
        setBorder(BorderFactory.createTitledBorder("Game"));
        JPanel status = new JPanel(new FlowLayout(FlowLayout.LEFT));
        status.add(phaseLabel);
        status.add(roundLabel);
        status.add(readyLabel);
        status.add(turnLabel);
        status.add(resetButton);
        add(status, BorderLayout.NORTH);

        JPanel readyView = new JPanel(new FlowLayout(FlowLayout.LEFT));
        readyView.add(readyButton);
        phaseCards.add(readyView, READY_CARD);
        JPanel playView = new JPanel(new BorderLayout(6, 6));
        playView.add(gridPanel, BorderLayout.CENTER);
        JPanel hand = new JPanel(new FlowLayout(FlowLayout.LEFT));
        hand.add(new JLabel("Your card"));
        handBox.setToolTipText("Select a card, then click a grid cell");
        hand.add(handBox);
        playView.add(hand, BorderLayout.SOUTH);
        phaseCards.add(playView, PLAY_CARD);
        add(phaseCards, BorderLayout.CENTER);

        readyButton.addActionListener(event -> markReady.run());
        resetButton.addActionListener(event -> reset.run());
        showPhase(Phase.INACTIVE);
    }

    /** Update the game card and controls on the EDT. */
    @Override
    public void onPhaseChanged(Phase phase) {
        updateView.accept(() -> showPhase(phase));
    }

    /** Show the current round on the EDT. */
    @Override
    public void onRoundChanged(int round) {
        updateView.accept(() -> showRound(round));
    }

    /** Refresh the controls using the local player's status. */
    @Override
    public void onPlayersChanged(long clientId, List<User> players) {
        updateView.accept(() -> showPlayers(clientId, players));
    }

    /** Render the accepted board on the EDT. */
    @Override
    public void onBoardChanged(List<List<Integer>> values) {
        updateView.accept(() -> showBoard(values));
    }

    /** Render the local hand on the EDT. */
    @Override
    public void onHandChanged(List<Card> cards) {
        updateView.accept(() -> showHand(cards));
    }

    /** Display the server phase and clear session widgets when the session ends. */
    public void showPhase(Phase phase) {
        this.phase = phase;
        phaseLabel.setText("Phase: " + phase);
        if (phase == Phase.INACTIVE) {
            ready = false;
            myTurn = false;
            showRound(0);
            readyLabel.setText("Ready: 0");
            turnLabel.setText("Current turn: none");
            handBox.removeAllItems();
            showBoard(List.of());
        }
        phaseLayout.show(phaseCards, phase == Phase.INACTIVE || phase == Phase.READY ? READY_CARD : PLAY_CARD);
        updateControls();
    }

    /** Show the current round in the game status. */
    private void showRound(int round) { roundLabel.setText("Round: " + round); }

    /** Update status labels and play controls from the public User copies. */
    private void showPlayers(long clientId, List<User> players) {
        ready = false;
        myTurn = false;
        String current = "none";
        int readyCount = 0;
        for (User player : players) {
            if (player.isReady()) {
                readyCount++;
            }
            if (player.isMyTurn()) {
                current = player.getDisplayName();
            }
            if (player.getClientId() == clientId) {
                ready = player.isReady();
                myTurn = player.isMyTurn();
            }
        }
        readyLabel.setText("Ready: " + readyCount);
        turnLabel.setText("Current turn: " + current);
        updateControls();
    }

    /** Replace the visible private hand while keeping the selected card if present. */
    private void showHand(List<Card> cards) {
        CardChoice selected = (CardChoice) handBox.getSelectedItem();
        handBox.removeAllItems();
        for (Card card : cards) {
            handBox.addItem(new CardChoice(card.getId(), card.getModifier()));
        }
        if (selected != null) {
            handBox.setSelectedItem(selected);
        }
        updateControls();
    }

    /** Enable local controls from the latest event values. The server validates requests. */
    private void updateControls() {
        readyButton.setEnabled(!ready
                && (phase == Phase.INACTIVE || phase == Phase.READY));
        resetButton.setEnabled(ready);
        handBox.setEnabled(canPlay());
        for (JButton[] row : cells) {
            for (JButton button : row) {
                button.setEnabled(canPlay());
            }
        }
    }

    /** Check whether the current view allows sending a card action.
     * @return true for this player's active turn with a held card
     */
    private boolean canPlay() {
        return phase == Phase.IN_PROGRESS && myTurn && handBox.getItemCount() > 0;
    }

    /** Refresh the grid from the latest accepted board.
     * @param values immutable board rows
     */
    private void showBoard(List<List<Integer>> values) {
        int height = values.size();
        int width = height == 0 ? 0 : values.get(0).size();
        if (cells.length != height || (height > 0 && cells[0].length != width)) {
            gridPanel.removeAll();
            cells = new JButton[height][width];
            gridPanel.setLayout(new GridLayout(Math.max(1, height), Math.max(1, width), 4, 4));
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    final int cellX = x;
                    final int cellY = y;
                    JButton button = new JButton();
                    button.addActionListener(event -> playAt(cellX, cellY));
                    cells[y][x] = button;
                    gridPanel.add(button);
                }
            }
            gridPanel.revalidate();
            gridPanel.repaint();
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                cells[y][x].setText(String.valueOf(values.get(y).get(x)));
                cells[y][x].setEnabled(canPlay());
            }
        }
    }

    /** Forward the selected card and board coordinate when play is available. */
    private void playAt(int x, int y) {
        CardChoice selected = (CardChoice) handBox.getSelectedItem();
        if (canPlay() && selected != null) {
            play.play(selected.id(), x, y);
        }
    }
}
