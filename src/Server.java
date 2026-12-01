import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class Server {
    private static final String DATABASE_URL = "jdbc:sqlite:server.db";

    public static void main(String[] args) throws Exception {
        initializeDatabase();
        Registry registry = LocateRegistry.createRegistry(1099);
        IRemoteServer serverStub = new RemoteServer();
        registry.rebind("servidor", serverStub);
        System.out.println("Servidor central activo");
    }

    private static void initializeDatabase() throws SQLException {
        try (Connection connection = DriverManager.getConnection(DATABASE_URL);
             Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            connection.setAutoCommit(false);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS users (
                        username TEXT NOT NULL PRIMARY KEY,
                        password TEXT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS "friend-requests" (
                        sender TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
                        recipient TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
                        PRIMARY KEY (sender, recipient),
                        CHECK (sender <> recipient)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS friendships (
                        user_one TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
                        user_two TEXT NOT NULL REFERENCES users(username) ON DELETE CASCADE,
                        PRIMARY KEY (user_one, user_two),
                        CHECK (user_one < user_two)
                    )
                    """);
            connection.commit();
        }
    }
}
