import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Arrays;

public class Client {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(Client::abrirSesion);
    }

    private static void abrirSesion()
    {
        JFrame ventana = new JFrame("Cliente");
        JTextField username = new JTextField(24);
        JPasswordField password = new JPasswordField(24);
        JLabel status = new JLabel(" ");
        JButton login = new JButton("Iniciar sesión");
        JButton register = new JButton("Registrarse");

        JPanel fields = new JPanel(new GridLayout(0, 1, 0, 4));
        JLabel usernameLabel = new JLabel("Usuario");
        usernameLabel.setLabelFor(username);
        JLabel passwordLabel = new JLabel("Contraseña");
        passwordLabel.setLabelFor(password);
        fields.add(usernameLabel);
        fields.add(username);
        fields.add(passwordLabel);
        fields.add(password);

        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        buttons.add(login);
        buttons.add(register);

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(fields, BorderLayout.NORTH);
        content.add(buttons, BorderLayout.CENTER);
        content.add(status, BorderLayout.SOUTH);

        // intentamos login o register
        login.addActionListener(event -> {
            login.setEnabled(false);
            register.setEnabled(false);
            try {
                conectarServidor(username.getText().trim(), password, status, false);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            login.setEnabled(true);
            register.setEnabled(true);
        });
        register.addActionListener(event -> {
            login.setEnabled(false);
            register.setEnabled(false);
            try {
                conectarServidor(username.getText().trim(), password, status, true);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            login.setEnabled(true);
            register.setEnabled(true);
        });

        ventana.setContentPane(content);
        ventana.getRootPane().setDefaultButton(login);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.pack();
        ventana.setLocationRelativeTo(null);
        ventana.setVisible(true);
    }

    private static void conectarServidor(String username, JPasswordField password, JLabel status, boolean registering) throws Exception {
        char[] characters = password.getPassword();
        String secret = new String(characters);
        Arrays.fill(characters, '\0');
        if (username.isEmpty() || secret.isEmpty()) {
            status.setText("Introduce el usuario y la contraseña.");
            return;
        }

        Registry registry = LocateRegistry.getRegistry("localhost", 1099);
        IRemoteServer server = (IRemoteServer) registry.lookup("servidor");
        if (registering) {
            server.register(username, secret);
        } else {
            IPeer clientStub = new Peer();
            server.login(username, secret, clientStub);
        }
    }
}
