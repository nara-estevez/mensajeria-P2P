import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Client {
    private static final ExecutorService messageTasks = Executors.newSingleThreadExecutor(task -> {
        Thread worker = new Thread(task, "pending-messages");
        worker.setDaemon(true);
        return worker;
    });
    private static IRemoteServer server;
    private static String username;
    private static Registry registry;
    private static Peer clientStub;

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

    private static void conectarServidor(String name, JPasswordField password, JLabel status, boolean registering) throws Exception {
        char[] characters = password.getPassword();
        String secret = new String(characters);
        Arrays.fill(characters, '\0');
        if (name.isEmpty() || secret.isEmpty()) {
            status.setText("Introduce el usuario y la contraseña.");
            return;
        }

        registry = LocateRegistry.getRegistry("localhost", 1099);
        server = (IRemoteServer) registry.lookup("servidor");
        clientStub = new Peer(); // stub propio del cliente
        boolean success = registering
                ? server.register(name, secret, clientStub)
                : server.login(name, secret, clientStub);
        if (!success) {
            UnicastRemoteObject.unexportObject(clientStub, true);
            return;
        }
        username = name;
        ventanaPrincipal();
        SwingUtilities.getWindowAncestor(status).dispose();
    }

    private static void ventanaPrincipal() throws RemoteException {
        JFrame ventana = new JFrame("Cliente - " + username);
        JLabel status = new JLabel("");

        // llamada RMI notifica y intenta reenviar mensajes pendientes
        PendingMessages pending = new PendingMessages(username, registry);
        clientStub.setFriendNotificationHandler((friend, online) -> {
            status.setText(friend + (online ? " se ha conectado." : " se ha desconectado."));
            if (online) {
                messageTasks.execute(() -> retryPending(pending, friend, status));
            }
        });

        DefaultListModel<String> friends = new DefaultListModel<>();
        List<String> friendsList = server.getFriends(username);
        for (String friend : friendsList) friends.addElement(friend);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Chat", crearPanelChat(friends, status, pending));
        tabs.addTab("Amigos", crearPanelAmigos(friends, status));

        status.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        ventana.add(tabs, BorderLayout.CENTER);
        ventana.add(status, BorderLayout.SOUTH);
        ventana.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        ventana.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                try {
                    server.logout(username);
                } catch (Exception e) {
                    System.err.println("No se pudo cerrar la sesión: " + e);
                }
            }
        });

        ventana.pack();
        ventana.setLocationRelativeTo(null);
        ventana.setVisible(true);
        messageTasks.execute(() -> retryPending(pending, null, status));
    }

    private static void retryPending(PendingMessages pending, String recipient, JLabel status) {
        try {
            pending.retry(recipient);
        } catch (SQLException e) {
            SwingUtilities.invokeLater(() ->
                    status.setText("No se pudieron reenviar los mensajes pendientes."));
        }
    }

    private static JPanel crearPanelChat(DefaultListModel<String> friends, JLabel status, PendingMessages pending) {
        JTextArea messages = new JTextArea(18, 45);
        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);
        JScrollPane conversation = new JScrollPane(messages);
        conversation.setBorder(BorderFactory.createTitledBorder("Chat"));

        JTextField message = new JTextField();
        message.getAccessibleContext().setAccessibleName("Mensaje");
        JList<String> contacts = new JList<>(friends);
        Map<String, String> conversations = new HashMap<>();
        contacts.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                messages.setText(conversations.getOrDefault(contacts.getSelectedValue(), ""));
            }
        });

        // llamada RMI se redirige a este consumidor
        clientStub.setMessageHandler((sender, text) -> {
            String history = conversations.merge(sender, sender + ": " + text + "\n", String::concat);
            if (sender.equals(contacts.getSelectedValue())) {
                messages.setText(history);
                messages.setCaretPosition(messages.getDocument().getLength());
            }
            status.setText("Mensaje recibido de " + sender + ".");
        });

        JButton send = new JButton("Send");
        send.addActionListener(event -> {
            String recipient = contacts.getSelectedValue();
            String text = message.getText().strip();
            if (recipient == null || text.isEmpty()) {
                status.setText(recipient == null ? "Selecciona un amigo." : "Escribe un mensaje.");
                return;
            }
            send.setEnabled(false);
            message.setEnabled(false);
            messageTasks.execute(() -> {
                try {
                    pending.enqueue(recipient, text);
                } catch (SQLException e) {
                    SwingUtilities.invokeLater(() -> {
                        send.setEnabled(true);
                        message.setEnabled(true);
                        status.setText("No se pudo guardar el mensaje.");
                    });
                    return;
                }

                String result = "Mensaje guardado para reenviar.";
                try {
                    if (pending.retry(recipient)) {
                        result = "Mensaje enviado";
                    }
                } catch (SQLException e) {
                    System.err.println("No se pudo reenviar el mensaje: " + e);
                }
                String deliveryStatus = result;
                SwingUtilities.invokeLater(() -> {
                    String history = conversations.merge(recipient, "Tú: " + text + "\n", String::concat);
                    if (recipient.equals(contacts.getSelectedValue())) {
                        messages.setText(history);
                        messages.setCaretPosition(messages.getDocument().getLength());
                    }
                    message.setText("");
                    message.setEnabled(true);
                    send.setEnabled(true);
                    status.setText(deliveryStatus);
                });
            });
        });
        JPanel composer = new JPanel(new BorderLayout(8, 0));
        composer.add(message, BorderLayout.CENTER);
        composer.add(send, BorderLayout.EAST);

        JPanel chat = new JPanel(new BorderLayout(8, 8));
        chat.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        chat.add(conversation, BorderLayout.CENTER);
        chat.add(crearLista(contacts, "Amigos", 18), BorderLayout.EAST);
        chat.add(composer, BorderLayout.SOUTH);
        return chat;
    }

    private static JPanel crearPanelAmigos(DefaultListModel<String> friends, JLabel status) throws RemoteException {
        DefaultListModel<String> received = new DefaultListModel<>();
        List<String> incomingFriendRequests = server.getIncomingFriendRequests(username);
        for (String friendRequest : incomingFriendRequests) received.addElement(friendRequest);

        DefaultListModel<String> sent = new DefaultListModel<>();
        List<String> outgoingFriendRequests = server.getOutgoingFriendRequests(username);
        for (String friendRequest : outgoingFriendRequests) sent.addElement(friendRequest);

        // llamada RMI de actualizaciones de lista de amigos y peticiones de amistad
        clientStub.setFriendRequestsHandler(() -> {
            try {
                List<String> updatedFriends = server.getFriends(username);
                List<String> updatedIncoming = server.getIncomingFriendRequests(username);
                List<String> updatedOutgoing = server.getOutgoingFriendRequests(username);
                actualizarLista(friends, updatedFriends);
                actualizarLista(received, updatedIncoming);
                actualizarLista(sent, updatedOutgoing);
                status.setText("Se han actualizado tus solicitudes de amistad.");
            } catch (RemoteException e) {
                status.setText("No se pudieron actualizar las solicitudes de amistad.");
            }
        });

        JList<String> incomingRequests = new JList<>(received);

        JButton accept = new JButton("Aceptar");
        accept.addActionListener(event -> resolverSolicitud(incomingRequests, received, friends, status, true));
        JButton reject = new JButton("Rechazar");
        reject.addActionListener(event -> resolverSolicitud(incomingRequests, received, friends, status, false));
        JPanel decisions = new JPanel(new GridLayout(1, 2, 8, 0));
        decisions.add(accept);
        decisions.add(reject);

        JPanel incoming = new JPanel(new BorderLayout(0, 4));
        incoming.add(crearLista(incomingRequests, "Solicitudes recibidas", 6), BorderLayout.CENTER);
        incoming.add(decisions, BorderLayout.SOUTH);

        JPanel lists = new JPanel(new GridLayout(3, 1, 0, 8));
        lists.add(crearLista(new JList<>(friends), "Amigos actuales", 6));
        lists.add(incoming);
        lists.add(crearLista(new JList<>(sent), "Solicitudes enviadas", 6));

        JTextField recipientField = new JTextField();
        JLabel usernameLabel = new JLabel("Usuario");
        usernameLabel.setLabelFor(recipientField);
        JPanel request = new JPanel(new BorderLayout(8, 0));
        request.add(usernameLabel, BorderLayout.WEST);
        request.add(recipientField, BorderLayout.CENTER);

        JButton sendRequest = new JButton("Enviar solicitud");
        sendRequest.addActionListener(event -> {
            String recipient = recipientField.getText().strip();
            if (recipient.isEmpty()) {
                status.setText("Escribe un nombre de usuario.");
                return;
            }
            if (friends.contains(recipient) || received.contains(recipient) || sent.contains(recipient)) {
                status.setText("Ya tienes una amistad o solicitud con " + recipient + ".");
                return;
            }

            try {
                server.sendFriendRequest(username, recipient);
            } catch (RemoteException e) {
                status.setText("No se pudo enviar la solicitud a " + recipient + ".");
                return;
            }
            sent.addElement(recipient);
            recipientField.setText("");
            status.setText("Solicitud enviada a " + recipient + ".");
        });
        request.add(sendRequest, BorderLayout.EAST);

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        panel.add(lists, BorderLayout.CENTER);
        panel.add(request, BorderLayout.SOUTH);
        return panel;
    }

    private static void resolverSolicitud(JList<String> requests, DefaultListModel<String> received,
                                          DefaultListModel<String> friends, JLabel status, boolean accepted) {
        int selected = requests.getSelectedIndex();
        if (selected < 0) {
            status.setText("Selecciona una solicitud recibida.");
            return;
        }

        String sender = received.getElementAt(selected);
        try {
            server.respondFriendRequest(sender, username, accepted);
        } catch (RemoteException e) {
            status.setText("No se pudo responder a la solicitud de " + sender + ".");
            return;
        }
        received.remove(selected);

        if (accepted && !friends.contains(sender)) {
            friends.addElement(sender);
        }
        status.setText("Solicitud de " + sender + (accepted ? " aceptada." : " rechazada."));
    }

    private static void actualizarLista(DefaultListModel<String> model, List<String> entries) {
        if (!Collections.list(model.elements()).equals(entries)) {
            model.clear();
            model.addAll(entries);
        }
    }

    private static JScrollPane crearLista(JList<String> list, String title, int visibleRows) {
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(visibleRows);
        list.setPrototypeCellValue("XXXXXXXXXXXXXXXX");
        list.getAccessibleContext().setAccessibleName(title);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createTitledBorder(title));
        return scroll;
    }
}
