package Project.Client.Views;

import Project.Client.Interfaces.IPlayerEvents;
import Project.Common.User;
import java.awt.BorderLayout;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/** Display public names, turn status, points and hand sizes. */
public final class UserListView extends JPanel implements IPlayerEvents {
    private final Consumer<Runnable> updateView;
    private final DefaultListModel<User> rows = new DefaultListModel<>();
    private final JButton awayButton = new JButton("Mark Away");
    private boolean away;

    /**
     * Build the roster and wire its button to the local user's Away request.
     * @param updateView runs component changes on Swing's EDT
     * @param requestAway sends the requested presence value
     */
    public UserListView(Consumer<Runnable> updateView, Consumer<Boolean> requestAway) {
        super(new BorderLayout());
        this.updateView = updateView;
        setBorder(BorderFactory.createTitledBorder("Users"));
        JList<User> list = new JList<>(rows);
        list.setCellRenderer(new UserListItem());
        list.setToolTipText("Indicators from left: current turn, ready, acted, away. Filled means active.");
        add(new JScrollPane(list), BorderLayout.CENTER);
        awayButton.setEnabled(false);
        awayButton.addActionListener(event -> requestAway.accept(!away));
        add(awayButton, BorderLayout.SOUTH);
    }

    /** Redraw the roster from the public User copies on the EDT. */
    @Override
    public void onPlayersChanged(long clientId, List<User> players) {
        updateView.accept(() -> showPlayers(clientId, players));
    }

    /**
     * Render accepted public values on the EDT and update the local user's button.
     * @param clientId the local connection ID
     * @param players the public roster, or an empty list after disconnect
     */
    public void showPlayers(long clientId, List<User> players) {
        rows.clear();
        rows.addAll(players);
        away = false;
        awayButton.setEnabled(false);
        for (User player : players) {
            if (player.getClientId() == clientId) {
                away = player.isAway();
                awayButton.setEnabled(true);
                break;
            }
        }
        awayButton.setText(away ? "Return" : "Mark Away");
    }
}
