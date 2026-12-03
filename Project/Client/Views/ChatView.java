package Project.Client.Views;

import Project.Client.Interfaces.IMessageEvents;
import java.awt.BorderLayout;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

/** Chat history and input, following the controls built in Swing UI Foundations. */
public final class ChatView extends JPanel implements IMessageEvents {
    private final Consumer<Runnable> updateView;
    private final JTextArea messages = new JTextArea();
    private final JTextField input = new JTextField();

    /** Forward nonblank text to the action supplied by ClientUI. */
    public ChatView(Consumer<Runnable> updateView, Consumer<String> send) {
        super(new BorderLayout(6, 6));
        this.updateView = updateView;
        setBorder(BorderFactory.createTitledBorder("Chat"));
        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);
        add(new JScrollPane(messages), BorderLayout.CENTER);
        JPanel entry = new JPanel(new BorderLayout(6, 0));
        JButton button = new JButton("Send");
        button.addActionListener(event -> submit(send));
        input.addActionListener(event -> submit(send));
        entry.add(input, BorderLayout.CENTER);
        entry.add(button, BorderLayout.EAST);
        add(entry, BorderLayout.SOUTH);
    }

    /** Read and clear the input on the EDT before passing text to the worker. */
    private void submit(Consumer<String> send) {
        String text = input.getText();
        if (!text.isBlank()) {
            input.setText("");
            send.accept(text);
        }
    }

    /** Append player messages, command replies, and presence notices on the EDT. */
    @Override
    public void onMessage(String message, boolean showInChat) {
        if (showInChat) {
            updateView.accept(() -> append(message));
        }
    }

    /** Display received chat and scroll to the latest line. */
    private void append(String message) {
        messages.append(message + System.lineSeparator());
        messages.setCaretPosition(messages.getDocument().getLength());
    }

    /** Clear chat when the connection ends. */
    public void clear() { messages.setText(""); }
}
