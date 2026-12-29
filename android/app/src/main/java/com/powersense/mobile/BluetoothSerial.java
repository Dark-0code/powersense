package com.powersense.mobile;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.*;

final class BluetoothSerial {
    private static final UUID SPP=UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final ScheduledExecutorService TIMER=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"SPP-timeout");t.setDaemon(true);return t;});
    interface Listener {
        void state(String text, boolean connected, boolean busy);
        void reading(String text);
    }
    private BluetoothSocket socket;
    private int generation;
    synchronized void disconnect() { generation++;close(socket);socket=null; }
    synchronized void connect(BluetoothDevice device,Listener listener) {
        disconnect();int token=generation;
        listener.state("Classic: connecting securely...",false,true);
        new Thread(()->run(device,listener,token),"PowerSense-Bluetooth").start();
    }
    private synchronized boolean install(BluetoothSocket s,int token) {
        if(generation!=token){close(s);return false;}socket=s;return true;
    }
    private synchronized boolean valid(int token){return token==generation;}
    private static String detail(Throwable e){String s=e.getMessage();return e.getClass().getSimpleName()+(s==null?"":": "+s);}
    private void open(BluetoothSocket s)throws IOException {
        ScheduledFuture<?> timeout=TIMER.schedule(()->close(s),18,TimeUnit.SECONDS);
        try{s.connect();}finally{timeout.cancel(false);}
    }
    private void run(BluetoothDevice device,Listener listener,int token) {
        BluetoothSocket s=null;String firstError="";
        try{
            try{
                s=device.createRfcommSocketToServiceRecord(SPP);
                if(!install(s,token))return;
                open(s);
            }catch(IOException first){
                firstError=detail(first);close(s);
                if(!valid(token))return;
                listener.state("Classic secure failed: "+firstError+"; trying insecure SPP...",false,true);
                Thread.sleep(350);
                if(!valid(token))return;
                s=device.createInsecureRfcommSocketToServiceRecord(SPP);
                if(!install(s,token))return;open(s);
            }
            if(!valid(token))return;
            listener.state("Classic connected - waiting for readings",true,false);
            try(InputStream in=s.getInputStream()){
                ReadingParser parser=new ReadingParser();byte[] bytes=new byte[1024];
                while(valid(token)){int n=in.read(bytes);if(n<0)break;parser.accept(bytes,n,line->{if(valid(token))listener.reading(line);});}
            }
            if(valid(token))listener.state("Classic disconnected - serial stream ended",false,false);
        }catch(IOException|SecurityException|InterruptedException e){
            if(valid(token))listener.state("Classic failed: "+detail(e)+(firstError.isEmpty()?"":" | Secure attempt: "+firstError)+". Disconnect the other terminal app or choose BLE.",false,false);
        }finally{close(s);synchronized(this){if(generation==token)socket=null;}}
    }
    private static void close(BluetoothSocket s){if(s!=null)try{s.close();}catch(IOException ignored){}}
}
