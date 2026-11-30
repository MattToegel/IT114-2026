package Project.Client.Views;

import java.awt.GridBagLayout;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Second screen. Collect a display name before ClientUI opens the connection. */
public final class UserDetailsView extends JPanel {
    private final JTextField name = new JTextField(14);
    private final JLabel status = new JLabel("Enter a name to join");
    private final JButton connect = new JButton("Connect");

    /** Build the name form and wire its navigation and submission actions. */
    public UserDetailsView(Runnable back, Runnable join) {
        super(new GridBagLayout());
        JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
        form.setBorder(BorderFactory.createTitledBorder("User details"));
        form.add(new JLabel("Name"));
        form.add(name);
        JButton previous = new JButton("Back");
        previous.addActionListener(event -> back.run());
        connect.addActionListener(event -> join.run());
        form.add(previous);
        form.add(connect);
        form.add(status);
        add(form);
    }

    /** Return the name to use for the connection request. */
    public String getUserName() { return name.getText().trim(); }

    /** Disable submission while the worker is connecting and report its status. */
    public void showStatus(String message, boolean connecting) {
        status.setText(message);
        connect.setEnabled(!connecting);
    }
}
