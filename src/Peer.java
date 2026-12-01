import javax.swing.SwingUtilities;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.function.BiConsumer;

public class Peer extends UnicastRemoteObject implements IPeer {
    private BiConsumer<String, String> messageHandler;

    public Peer() throws RemoteException {
    }

    void setMessageHandler(BiConsumer<String, String> messageHandler) {
        this.messageHandler = messageHandler;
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
}
