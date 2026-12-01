import javax.swing.SwingUtilities;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.function.BiConsumer;

public class Peer extends UnicastRemoteObject implements IPeer {
    private BiConsumer<String, String> messageHandler;
    private Runnable friendRequestsHandler;
    private BiConsumer<String, Boolean> friendNotificationHandler;

    public Peer() throws RemoteException {
    }

    void setMessageHandler(BiConsumer<String, String> messageHandler) {
        this.messageHandler = messageHandler;
    }

    void setFriendRequestsHandler(Runnable friendRequestsHandler) {
        this.friendRequestsHandler = friendRequestsHandler;
    }

    void setFriendNotificationHandler(BiConsumer<String, Boolean> friendNotificationHandler) {
        this.friendNotificationHandler = friendNotificationHandler;
    }

    @Override
    public void send(String sender, String message) throws RemoteException {
        if (sender == null || sender.isBlank() || message == null || message.isBlank()) {
            throw new RemoteException("El remitente y el mensaje son obligatorios.");
        }
        SwingUtilities.invokeLater(() -> {
            if (messageHandler != null) {
                messageHandler.accept(sender, message);
            }
        });
    }

    @Override
    public void updateFriendRequests() throws RemoteException {
        SwingUtilities.invokeLater(() -> {
            if (friendRequestsHandler != null) {
                friendRequestsHandler.run();
            }
        });
    }

    @Override
    public void friendNotification(String friend, boolean online) throws RemoteException {
        SwingUtilities.invokeLater(() -> {
            if (friendNotificationHandler != null) {
                friendNotificationHandler.accept(friend, online);
            }
        });
    }
}
