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
import java.util.ArrayList;
import java.util.List;

public class RemoteServer extends UnicastRemoteObject implements IRemoteServer {
    private static final String DATABASE_URL = "jdbc:sqlite:server.db";

    public RemoteServer() throws RemoteException {
    }

    @Override
    public boolean login(String username, String password, IPeer stub) throws RemoteException {
        // TODO login notifica a amigos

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
            return true;
        } catch (RemoteException e) {
            return false;
        }
    }

    @Override
    public void logout(String username) throws Exception {

        // TODO logout notifica a amigos
        try {
            LocateRegistry.getRegistry(1099).unbind(username);
        } catch (Exception e) {
            throw new Exception();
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
                     "SELECT sender FROM \"friend-requests\" WHERE recipient = ?")) {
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
                     "SELECT recipient FROM \"friend-requests\" WHERE sender = ?")) {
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
        
    }


}
