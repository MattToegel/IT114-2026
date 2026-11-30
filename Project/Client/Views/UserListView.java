package Project.Client.Views;

import Project.Client.Interfaces.IPlayerEvents;
import Project.Common.User;
import java.awt.BorderLayout;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/** Display public names, turn status, points and hand sizes. */
public final class UserListView extends JPanel implements IPlayerEvents {
    private final Consumer<Runnable> updateView;
    private final DefaultListModel<User> rows = new DefaultListModel<>();

    /** Build the scrolling player list. */
    public UserListView(Consumer<Runnable> updateView) {
        super(new BorderLayout());
        this.updateView = updateView;
        setBorder(BorderFactory.createTitledBorder("Users"));
        JList<User> list = new JList<>(rows);
        list.setCellRenderer(new UserListItem());
        list.setToolTipText("Indicators from left: current turn, ready, acted. Filled means active.");
        add(new JScrollPane(list), BorderLayout.CENTER);
    }

    /** Redraw the roster from the public User copies on the EDT. */
    @Override
    public void onPlayersChanged(long clientId, List<User> players) {
        updateView.accept(() -> showPlayers(players));
    }

    /** Render accepted public values on the EDT. Passing an empty list clears the view. */
    public void showPlayers(List<User> players) {
        rows.clear();
        rows.addAll(players);
    }
}
