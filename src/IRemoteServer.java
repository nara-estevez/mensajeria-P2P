import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

public interface IRemoteServer extends Remote {
    boolean login(String username, String password, IPeer stub) throws RemoteException;
    void logout(String username) throws Exception;
    boolean register(String username, String password, IPeer stub) throws RemoteException;
    List<String> getFriends(String username) throws RemoteException;
    List<String> getIncomingFriendRequests(String username) throws RemoteException;
    List<String> getOutgoingFriendRequests(String username) throws RemoteException;
    void sendFriendRequest(String sender, String recipient) throws RemoteException;
    void respondFriendRequest(String sender, String recipient, boolean accepted) throws RemoteException;
}
