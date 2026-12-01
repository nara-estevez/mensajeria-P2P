import java.rmi.Remote;
import java.rmi.RemoteException;

public interface IRemoteServer extends Remote {
    boolean login(String username, String password, IPeer stub) throws RemoteException;
    void logout(String username) throws RemoteException;
    boolean register(String username, String password) throws RemoteException;
}
