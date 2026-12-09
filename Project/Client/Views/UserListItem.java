package Project.Client.Views;

import Project.Common.User;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;

/** Draw one roster row from the User supplied by JList. */
public final class UserListItem extends JPanel implements ListCellRenderer<User> {
    private static final int INDICATOR_SIZE = 9;
    private static final Color TURN_COLOR = new Color(38, 110, 205);
    private static final Color READY_COLOR = new Color(27, 128, 77);
    private static final Color ACTED_COLOR = new Color(174, 102, 18);
    private static final Color AWAY_COLOR = new Color(132, 72, 161);

    private final JLabel name = new JLabel();
    private final JLabel totals = new JLabel();
    private final JPanel turn = createIndicator(TURN_COLOR);
    private final JPanel ready = createIndicator(READY_COLOR);
    private final JPanel acted = createIndicator(ACTED_COLOR);
    private final JPanel away = createIndicator(AWAY_COLOR);

    /** Lay out the name and indicators above the points and card count. */
    public UserListItem() {
        super(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));

        JPanel indicators = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 2));
        indicators.setOpaque(false);
        indicators.add(turn);
        indicators.add(ready);
        indicators.add(acted);
        indicators.add(away);

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(name, BorderLayout.CENTER);
        heading.add(indicators, BorderLayout.EAST);
        add(heading, BorderLayout.NORTH);
        add(totals, BorderLayout.SOUTH);
    }

    /** Configure the reusable row each time Swing draws a User. */
    @Override
    public Component getListCellRendererComponent(JList<? extends User> list, User user,
            int index, boolean selected, boolean hasFocus) {
        setBackground(selected ? list.getSelectionBackground() : list.getBackground());
        Color foreground = selected ? list.getSelectionForeground() : list.getForeground();
        name.setForeground(foreground);
        totals.setForeground(foreground);
        name.setText(user.getDisplayName());
        totals.setText(user.getPoints() + " pts · " + user.getHand().size() + " cards");

        turn.setOpaque(user.isMyTurn());
        ready.setOpaque(user.isReady());
        acted.setOpaque(user.isSubmitted());
        away.setOpaque(user.isAway());
        getAccessibleContext().setAccessibleName(name.getText() + ", " + totals.getText());
        getAccessibleContext().setAccessibleDescription("Current turn: " + user.isMyTurn()
                + ", ready: " + user.isReady() + ", acted: " + user.isSubmitted()
                + ", away: " + user.isAway());
        return this;
    }

    /** Make a colored outline that the renderer can fill when its status is active. */
    private static JPanel createIndicator(Color color) {
        JPanel indicator = new JPanel();
        indicator.setPreferredSize(new Dimension(INDICATOR_SIZE, INDICATOR_SIZE));
        indicator.setBackground(color);
        indicator.setBorder(BorderFactory.createLineBorder(color));
        return indicator;
    }
}
