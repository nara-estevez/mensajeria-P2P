import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

public class RemoteServer extends UnicastRemoteObject implements IRemoteServer {
    public RemoteServer() throws RemoteException {
    }

    @Override
    public boolean login(String username, String password, IPeer stub) throws RemoteException {
        return false;
    }

    @Override
    public void logout(String username) throws RemoteException {

    }

    @Override
    public boolean register(String username, String password) throws RemoteException {
        return false;
    }
}
