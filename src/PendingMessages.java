import java.nio.file.Path;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.Registry;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PendingMessages {
    private record Message(long id, String recipient, String text) {}

    private final String sender;
    private final Registry registry;
    private final Path database;

    PendingMessages(String sender, Registry registry) {
        this.sender = sender;
        this.registry = registry;
        database = Path.of(sender + ".db");
    }

    void enqueue(String recipient, String text) throws SQLException {
        try (var connection = open();
             var insert = connection.prepareStatement(
                     "INSERT INTO pending_messages (recipient, message) VALUES (?, ?)")) {
            insert.setString(1, recipient);
            insert.setString(2, text);
            insert.executeUpdate();
        }
    }

    // A null recipient retries all conversations.
    boolean retry(String recipient) throws SQLException {
        List<Message> pending = new ArrayList<>();
        try (var connection = open();
             var query = connection.prepareStatement(
                     "SELECT id, recipient, message FROM pending_messages "
                             + "WHERE ? IS NULL OR recipient = ? ORDER BY id")) {
            query.setString(1, recipient);
            query.setString(2, recipient);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    pending.add(new Message(rows.getLong(1), rows.getString(2), rows.getString(3)));
                }
            }
        }
        Set<String> unavailable = new HashSet<>();
        for (Message message : pending) {
            if (!unavailable.contains(message.recipient()) && !deliver(message)) {
                unavailable.add(message.recipient());
            }
        }
        return unavailable.isEmpty();
    }

    private boolean deliver(Message message) throws SQLException {
        try {
            if (!(registry.lookup(message.recipient()) instanceof IPeer peer)) {
                return false;
            }
            try (var connection = open();
                 var delete = connection.prepareStatement("DELETE FROM pending_messages WHERE id = ?")) {
                connection.setAutoCommit(false);
                delete.setLong(1, message.id());
                if (delete.executeUpdate() == 1) {
                    peer.send(sender, message.text());
                }
                connection.commit();
            }
            return true;
        } catch (NotBoundException | RemoteException e) {
            // uncommited transaction = pending message is left in table to retry
            return false;
        }
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pending_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        recipient TEXT NOT NULL,
                        message TEXT NOT NULL
                    )
                    """);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }
}
