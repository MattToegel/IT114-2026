package Project.Client.Views;

import Project.Client.Interfaces.IGameFlowEvents;
import Project.Client.Interfaces.IGameTimerEvents;
import Project.Client.Interfaces.IMessageEvents;
import Project.Common.Phase;
import java.awt.BorderLayout;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;

/** Display game notices and the countdown below the game controls. */
public final class GameEventsView extends JPanel implements IMessageEvents, IGameFlowEvents, IGameTimerEvents {
    private static final int REFRESH_MS = 250;
    private static final long NANOS_PER_MILLISECOND = 1_000_000L;
    private static final long MILLIS_PER_SECOND = 1_000L;
    private static final long NO_END_TIME = 0L;
    private static final String NO_TIME_LABEL = "Time: --";

    private final Consumer<Runnable> updateView;
    private Phase lastPhase = Phase.INACTIVE;
    private final JTextArea messages = new JTextArea(5, 20);
    private final JLabel timerLabel = new JLabel(NO_TIME_LABEL);
    private final Timer displayTimer = new Timer(REFRESH_MS, event -> updateTimerLabel());
    private long endTimeNanos = NO_END_TIME;

    /** Build the timer and scrolling game log on the EDT. */
    public GameEventsView(Consumer<Runnable> updateView) {
        super(new BorderLayout());
        this.updateView = updateView;
        setBorder(BorderFactory.createTitledBorder("Game events"));
        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);
        add(timerLabel, BorderLayout.NORTH);
        add(new JScrollPane(messages), BorderLayout.CENTER);
    }

    /** Display notices and replies on the EDT. */
    @Override
    public void onMessage(String message, boolean showInChat) {
        if (!showInChat) {
            updateView.accept(() -> append(message));
        }
    }

    /** Announce phase changes and clear the countdown when play stops. */
    @Override
    public void onPhaseChanged(Phase phase) {
        updateView.accept(() -> {
            if (phase != lastPhase) {
                append("Phase: " + phase);
                lastPhase = phase;
            }
            if (phase == Phase.INACTIVE || phase == Phase.EVALUATION) {
                showTime(0);
            }
        });
    }

    /** Refresh the local countdown from the server's remaining time on the EDT. */
    @Override
    public void onTimerChanged(int remainingMillis) {
        updateView.accept(() -> showTime(remainingMillis));
    }

    /** Display a notice and scroll to the latest line. */
    private void append(String message) {
        messages.append(message + System.lineSeparator());
        messages.setCaretPosition(messages.getDocument().getLength());
    }

    /** Reset or restart just the visual countdown from the server's remaining time. */
    public void showTime(int remainingMillis) {
        if (remainingMillis <= 0) {
            endTimeNanos = NO_END_TIME;
            displayTimer.stop();
        } else {
            endTimeNanos = System.nanoTime() + remainingMillis * NANOS_PER_MILLISECOND;
            displayTimer.start();
        }
        updateTimerLabel();
    }

    /** Clear the notices and stop the timer when leaving the connection. */
    public void clear() {
        lastPhase = Phase.INACTIVE;
        messages.setText("");
        showTime(0);
    }

    /** Refresh the local approximation without sending a network message. */
    private void updateTimerLabel() {
        if (endTimeNanos == NO_END_TIME) {
            timerLabel.setText(NO_TIME_LABEL);
            return;
        }
        long left = Math.max(0, (endTimeNanos - System.nanoTime()) / NANOS_PER_MILLISECOND);
        timerLabel.setText("Time: " + ((left + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND) + "s approx.");
        if (left == 0) {
            displayTimer.stop();
        }
    }
}
