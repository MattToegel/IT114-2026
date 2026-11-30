package Project.Client.Views;

import Project.Common.Constants;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** First screen. Collect the server address and let ClientUI advance the cards. */
public final class ConnectionView extends JPanel {
    private final JTextField host = new JTextField("localhost", 16);
    private final JTextField port = new JTextField(String.valueOf(Constants.DEFAULT_PORT), 6);
    private final JLabel status = new JLabel("Choose a server");

    /** Build the address form and register its Next action.
     * @param next action supplied by ClientUI
     */
    public ConnectionView(Runnable next) {
        super(new GridBagLayout());
        JPanel form = new JPanel(new GridLayout(3, 2, 8, 8));
        form.setBorder(BorderFactory.createTitledBorder("Server"));
        form.add(new JLabel("Host"));
        form.add(host);
        form.add(new JLabel("Port"));
        form.add(port);
        JButton button = new JButton("Next");
        button.addActionListener(event -> next.run());
        form.add(button);
        form.add(status);
        add(form);
    }

    /** Return the address entered on this screen. */
    public String getHost() { return host.getText().trim(); }

    /** Return the port text so ClientUI can validate it. */
    public String getPort() { return port.getText().trim(); }

    /** Display a validation message or connection status on the EDT. */
    public void showStatus(String message) { status.setText(message); }
}
