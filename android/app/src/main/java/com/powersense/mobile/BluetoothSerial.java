package com.powersense.mobile;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

final class BluetoothSerial {
    private static final UUID SPP=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    interface Listener {
        void state(String text, boolean connected, boolean busy);
        void reading(String text);
    }
    private BluetoothSocket socket;
    private int generation;
    synchronized void disconnect() {
        generation++;
        close(socket);
        socket=null;
    }
    synchronized void connect(BluetoothDevice device, Listener listener) {
        disconnect();
        final int token=generation;
        listener.state("Connecting...",false,true);
        new Thread(() -> run(device,listener,token),"PowerSense-Bluetooth").start();
    }
    private synchronized boolean install(BluetoothSocket s,int token) {
        if (generation!=token) { close(s); return false; }
        socket=s; return true;
    }
    private synchronized boolean valid(int token) { return token==generation; }
    private void run(BluetoothDevice device,Listener listener,int token) {
        BluetoothSocket s=null;
        try {
            s=device.createRfcommSocketToServiceRecord(SPP);
            if (!install(s,token)) return;
            try { s.connect(); }
            catch(IOException first) {
                close(s);
                if (!valid(token)) return;
                s=device.createInsecureRfcommSocketToServiceRecord(SPP);
                if (!install(s,token)) return;
                s.connect();
            }
            if (!valid(token)) return;
            listener.state("Connected - waiting for readings",true,false);
            try(InputStream in=s.getInputStream()) {
                ReadingParser parser=new ReadingParser();
                byte[] data=new byte[512];
                while(valid(token)) {
                    int n=in.read(data);
                    if(n<0) break;
                    parser.accept(data,n,line -> { if(valid(token)) listener.reading(line); });
                }
            }
            if(valid(token)) listener.state("Disconnected - connection ended",false,false);
        } catch(IOException | SecurityException e) {
            if(valid(token)) listener.state("Connection failed - close other Bluetooth terminal apps and try again.",false,false);
        } finally {
            close(s);
            synchronized(this) { if(generation==token) socket=null; }
        }
    }
    private static void close(BluetoothSocket s) {
        if(s!=null) try { s.close(); } catch(IOException ignored) {}
    }
}
