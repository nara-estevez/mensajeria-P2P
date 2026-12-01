import java.rmi.Remote;
import java.rmi.RemoteException;

public interface IPeer extends Remote {
    void send(String sender, String message) throws RemoteException;
    void updateFriendRequests() throws RemoteException;
    void friendNotification(String friend, boolean online) throws RemoteException;
}
