import java.rmi.AlreadyBoundException;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class RemoteServer extends UnicastRemoteObject implements IRemoteServer {
    private static final String DATABASE_URL = "jdbc:sqlite:server.db";

    public RemoteServer() throws RemoteException {
    }

    @Override
    public boolean login(String username, String password, IPeer stub) throws RemoteException {
        if (username == null || password == null || stub == null) {
            return false;
        }

        // buscamos user en base de datos y comparamos la contraseña
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT password FROM users WHERE username = ?")) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next() || !password.equals(result.getString("password"))) {
                    return false;
                }
            }
        } catch (SQLException e) {
            return false;
        }

        // usuario autenticado: publicamos su stub en registry
        try {
            LocateRegistry.getRegistry(1099).rebind(username, stub);
        } catch (RemoteException e) {
            return false;
        }
        notifyFriendsOfPresence(username, true);
        return true;
    }

    @Override
    public void logout(String username) throws Exception {

        LocateRegistry.getRegistry(1099).unbind(username);
        notifyFriendsOfPresence(username, false);
    }

    private void notifyFriendsOfPresence(String username, boolean online) {
        List<String> friends;
        Registry registry;
        try {
            friends = getFriends(username);
            registry = LocateRegistry.getRegistry(1099);
        } catch (RemoteException e) {
            System.err.println("No se pudo notificar el estado de " + username + ": " + e);
            return;
        }
        for (String friend : friends) {
            try {
                if (registry.lookup(friend) instanceof IPeer peer) {
                    peer.friendNotification(username, online);
                }
            } catch (NotBoundException | RemoteException e) {
                // Un amigo desconectado no impide avisar a los demás.
            }
        }
    }

    @Override
    public boolean register(String username, String password, IPeer stub) throws RemoteException {
        if (username == null || password == null || stub == null) {
            return false;
        }

        // registramos nombre en la base de datos
        try (Connection connection = DriverManager.getConnection(DATABASE_URL)) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO users (username, password) VALUES (?, ?)")) {
                statement.setString(1, username);
                statement.setString(2, password);
                statement.executeUpdate();
            }

            Registry registry = LocateRegistry.getRegistry(1099);
            registry.bind(username, stub);
            // bind y commit a la vez para evitar estados conflictivos
            try {
                connection.commit();
            } catch (SQLException e) {
                try {
                    registry.unbind(username);
                } catch (Exception e2) {
                    e.addSuppressed(e2);
                }
                throw e;
            }
            return true; // usuario registrado no tiene amigos, no es necesario avisar
        } catch (Exception e) {
            return false;
        }
    }

    // devuelve la lista de amigos para el usuario
    @Override
    public List<String> getFriends(String username) throws RemoteException {
        List<String> friends = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT user_one, user_two FROM friendships WHERE user_one = ? OR user_two = ?")) {
            statement.setString(1, username);
            statement.setString(2, username);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    String userOne = result.getString("user_one");
                    friends.add(userOne.equals(username) ? result.getString("user_two") : userOne);
                }
            }
        } catch (SQLException e) {
            throw new RemoteException("No se pudo consultar la lista de amigos.", e);
        }
        return friends;
    }

    // devuelve la lista de peticiones entrantes de amistad
    @Override
    public List<String> getIncomingFriendRequests(String username) throws RemoteException {
        List<String> senders = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT sender FROM friend_requests WHERE recipient = ?")) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    senders.add(result.getString("sender"));
                }
            }
        } catch (SQLException e) {
            throw new RemoteException("No se pudieron consultar las solicitudes de amistad.", e);
        }
        return senders;
    }

    // devuelve la lista de peticiones salientes de amistad
    @Override
    public List<String> getOutgoingFriendRequests(String username) throws RemoteException {
        List<String> recipients = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT recipient FROM friend_requests WHERE sender = ?")) {
            statement.setString(1, username);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    recipients.add(result.getString("recipient"));
                }
            }
        } catch (SQLException e) {
            throw new RemoteException("No se pudieron consultar las solicitudes de amistad enviadas.", e);
        }
        return recipients;
    }

    @Override
    public void sendFriendRequest(String sender, String recipient) throws RemoteException {
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             Statement settings = connection.createStatement();
             PreparedStatement insert = connection.prepareStatement(
                     "INSERT INTO friend_requests (sender, recipient) VALUES (?, ?)")) {
            settings.execute("PRAGMA foreign_keys = ON");
            insert.setString(1, sender);
            insert.setString(2, recipient);
            insert.executeUpdate();
        } catch (SQLException e) {
            throw new RemoteException("No se pudo enviar la solicitud de amistad.", e);
        }
        notifyFriendRequestChange(recipient);
    }

    @Override
    public void respondFriendRequest(String sender, String recipient, boolean accepted) throws RemoteException {
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             Statement settings = connection.createStatement()) {
            settings.execute("PRAGMA foreign_keys = ON");
            connection.setAutoCommit(false);
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM friend_requests WHERE sender = ? AND recipient = ?")) {
                delete.setString(1, sender);
                delete.setString(2, recipient);
                if (delete.executeUpdate() == 0) {
                    throw new RemoteException("La solicitud de amistad ya no está pendiente.");
                }
            }
            if (accepted) {
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO friendships (user_one, user_two)
                        VALUES (min(?1, ?2), max(?1, ?2))
                        ON CONFLICT (user_one, user_two) DO NOTHING
                        """)) {
                    insert.setString(1, sender);
                    insert.setString(2, recipient);
                    insert.executeUpdate();
                }
            }
            connection.commit();
        } catch (SQLException e) {
            throw new RemoteException("No se pudo responder a la solicitud de amistad.", e);
        }
        notifyFriendRequestChange(sender);
    }

    private void notifyFriendRequestChange(String username) {
        try {
            if (LocateRegistry.getRegistry(1099).lookup(username) instanceof IPeer peer) {
                peer.updateFriendRequests();
            }
        } catch (NotBoundException | RemoteException e) {
            // usuario no esta en linea, la peticion persiste en SQL
        }
    }
}
