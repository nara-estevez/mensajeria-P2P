import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

public class Peer extends UnicastRemoteObject implements IPeer {
    public Peer() throws RemoteException {
    }

    @Override
    public void send(String message) throws RemoteException {

    }
}
