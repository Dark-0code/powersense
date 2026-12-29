package com.powersense.mobile;

import android.bluetooth.*;
import android.content.Context;
import android.os.*;
import java.util.*;
import java.util.function.Consumer;

/** Receive-only BLE UART transport. Serial UUIDs informed by Kai Morich's MIT-licensed
 * SimpleBluetoothLeTerminal. See THIRD_PARTY_NOTICES.md. */
final class BleSerial {
    interface ProfilePicker { void choose(String[] options, Consumer<Integer> pick); }
    private static UUID u(String s){return UUID.fromString(s);}
    private static final UUID CCCD=u("00002902-0000-1000-8000-00805f9b34fb");
    private static final UUID FFE0=u("0000ffe0-0000-1000-8000-00805f9b34fb"), FFE1=u("0000ffe1-0000-1000-8000-00805f9b34fb");
    private static final UUID NUS=u("6e400001-b5a3-f393-e0a9-e50e24dcca9e"), NUS2=u("6e400002-b5a3-f393-e0a9-e50e24dcca9e"), NUS3=u("6e400003-b5a3-f393-e0a9-e50e24dcca9e");
    private static final UUID MICRO=u("49535343-fe7d-4ae5-8fa9-9fafd205e455"), MICRO_RX=u("49535343-1e4d-4bd9-ba61-23c647249616");
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx;
    private BluetoothSerial.Listener listener;
    private ProfilePicker picker;
    private ReadingParser parser;
    private Runnable timer;
    private int generation;
    BleSerial(Context context){this.context=context;}
    void disconnect(){
        generation++;cancelTimeout();BluetoothGatt old=gatt;gatt=null;rx=null;listener=null;picker=null;
        if(old!=null){try{old.disconnect();}catch(RuntimeException ignored){}try{old.close();}catch(RuntimeException ignored){}}
    }
    private void cancelTimeout(){if(timer!=null){main.removeCallbacks(timer);timer=null;}}
    private void timeout(String step,int token){
        cancelTimeout();timer=()->{if(token==generation)fail("BLE timeout during "+step+". Disconnect the other terminal app and retry.");};main.postDelayed(timer,22000);
    }
    private void fail(String message){
        BluetoothSerial.Listener l=listener;disconnect();if(l!=null)l.state(message,false,false);
    }
    private boolean live(BluetoothGatt g,int token){return generation==token&&gatt==g&&listener!=null;}
    private void state(String s){if(listener!=null)listener.state(s,false,true);}
    void connect(BluetoothDevice device,BluetoothSerial.Listener l,ProfilePicker p){
        disconnect();listener=l;picker=p;parser=new ReadingParser();int token=generation;
        state("BLE: opening GATT connection...");timeout("connection",token);
        try{
            gatt=device.connectGatt(context,false,new BluetoothGattCallback(){
                @Override public void onConnectionStateChange(BluetoothGatt g,int status,int newState){
                    main.post(()->{
                        if(!live(g,token))return;
                        if(status!=BluetoothGatt.GATT_SUCCESS||newState==BluetoothProfile.STATE_DISCONNECTED){fail("BLE GATT disconnected (status "+status+"). Check that the other serial terminal is disconnected.");return;}
                        if(newState==BluetoothProfile.STATE_CONNECTED){state("BLE connected; discovering UART services...");timeout("service discovery",token);
                            try{if(!g.discoverServices())fail("BLE service discovery could not start.");}catch(RuntimeException e){fail("BLE discovery: "+e.getMessage());}
                        }
                    });
                }
                @Override public void onServicesDiscovered(BluetoothGatt g,int status){main.post(()->{
                    if(!live(g,token))return;
                    if(status!=BluetoothGatt.GATT_SUCCESS){fail("BLE service discovery failed ("+status+").");return;}
                    findProfile(g,token);
                });}
                @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int status){main.post(()->{
                    if(!live(g,token)||rx==null||!d.getUuid().equals(CCCD)||!d.getCharacteristic().getUuid().equals(rx.getUuid())||!d.getCharacteristic().getService().getUuid().equals(rx.getService().getUuid()))return;
                    if(status!=BluetoothGatt.GATT_SUCCESS){fail("BLE UART subscription failed (GATT "+status+"). Pair the module in settings if required.");return;}
                    cancelTimeout();listener.state("BLE UART connected - waiting for readings",true,false);
                });}
                @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){byte[] v=c.getValue();if(v!=null)receive(g,c,v.clone(),token);}
                @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){if(value!=null)receive(g,c,value.clone(),token);}
            },BluetoothDevice.TRANSPORT_LE);
            if(gatt==null)fail("BLE GATT connection could not start.");
        }catch(RuntimeException e){fail("BLE connection error: "+e.getMessage());}
    }
    private void receive(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] bytes,int token){
        main.post(()->{if(live(g,token)&&rx!=null&&rx.getUuid().equals(c.getUuid())&&rx.getService().getUuid().equals(c.getService().getUuid()))parser.accept(bytes,bytes.length,listener::reading);});
    }
    private boolean supported(BluetoothGattCharacteristic c){return c!=null&&(c.getProperties()&(BluetoothGattCharacteristic.PROPERTY_NOTIFY|BluetoothGattCharacteristic.PROPERTY_INDICATE))!=0&&c.getDescriptor(CCCD)!=null;}
    private BluetoothGattCharacteristic get(BluetoothGatt g,UUID service,UUID characteristic){BluetoothGattService s=g.getService(service);return s==null?null:s.getCharacteristic(characteristic);}
    private void findProfile(BluetoothGatt g,int token){
        BluetoothGattCharacteristic[] preferred={get(g,FFE0,FFE1),get(g,NUS,NUS3),get(g,NUS,NUS2),get(g,MICRO,MICRO_RX)};
        for(BluetoothGattCharacteristic c:preferred)if(supported(c)){subscribe(g,c,token);return;}
        List<BluetoothGattCharacteristic> options=new ArrayList<>();
        for(BluetoothGattService s:g.getServices()) {
            String uuid=s.getUuid().toString();
            // Exclude standard device services from the UART choice (battery, GAP, GATT etc.).
            if(uuid.startsWith("000018")&&uuid.endsWith("-0000-1000-8000-00805f9b34fb"))continue;
            for(BluetoothGattCharacteristic c:s.getCharacteristics())if(supported(c))options.add(c);
        }
        if(options.isEmpty()){fail("BLE connected, but no UART notify/indicate characteristic was discovered. Check the Terminal app's custom BLE profile.");return;}
        cancelTimeout();
        state("BLE: select the receive characteristic for this custom profile.");
        String[] labels=new String[options.size()];
        for(int i=0;i<labels.length;i++){BluetoothGattCharacteristic c=options.get(i);labels[i]="Service: "+c.getService().getUuid()+"\nReceive: "+c.getUuid();}
        picker.choose(labels,i->{if(live(g,token)&&i>=0&&i<options.size())subscribe(g,options.get(i),token);});
    }
    @SuppressWarnings("deprecation")
    private void subscribe(BluetoothGatt g,BluetoothGattCharacteristic c,int token){
        if(!live(g,token))return;
        rx=c;state("BLE UART found: "+c.getUuid()+"; subscribing...");timeout("UART subscription",token);
        try{
            if(!g.setCharacteristicNotification(c,true)){fail("BLE could not enable local notifications.");return;}
            BluetoothGattDescriptor descriptor=c.getDescriptor(CCCD);
            if(descriptor==null){fail("BLE characteristic has no notification descriptor.");return;}
            byte[] enable=(c.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)!=0?BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE:BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            boolean ok;
            if(Build.VERSION.SDK_INT>=33)ok=g.writeDescriptor(descriptor,enable)==BluetoothStatusCodes.SUCCESS;
            else{descriptor.setValue(enable);ok=g.writeDescriptor(descriptor);}
            if(!ok)fail("BLE could not start UART descriptor write.");
        }catch(RuntimeException e){fail("BLE notification setup: "+e.getMessage());}
    }
}
