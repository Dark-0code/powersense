package com.powersense.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=0xff071e25, CARD=0xff102e36, TEXT=0xfff1faf7,
        MUTED=0xffa0c3c1, ACCENT=0xff55e5b6;
    private final BluetoothSerial serial=new BluetoothSerial();
    private BluetoothAdapter adapter;
    private TextView status, deviceLabel, value, updated, raw, summary;
    private Button connect, disconnect;
    private Chart chart;
    private long lastReading=0;
    private boolean connected=false;
    private int session=0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayDeque<Double> samples=new ArrayDeque<>();
    private final ArrayDeque<String> events=new ArrayDeque<>();
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(connected && lastReading>0 && SystemClock.elapsedRealtime()-lastReading>3000) {
                updated.setText("Signal stale - no recent reading"); value.setText("-- A");
            }
            handler.postDelayed(this,1000);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        BluetoothManager mgr=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter=mgr==null?null:mgr.getAdapter();
        render();
        handler.post(tick);
    }
    private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable round(int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String s,int size,int color) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void add(LinearLayout l,View v,int gap) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(gap);l.addView(v,p);
    }
    private LinearLayout card(LinearLayout root) {
        LinearLayout l=column(); l.setPadding(dp(18),dp(18),dp(18),dp(18)); l.setBackground(round(CARD,18)); add(root,l,14); return l;
    }
    private Button button(String label, boolean primary) {
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(primary?BG:TEXT);
        b.setBackground(round(primary?ACCENT:0xff20464d,12)); b.setMinHeight(dp(48));return b;
    }
    private void render() {
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout root=column();root.setPadding(dp(20),dp(20),dp(20),dp(24));scroll.addView(root);
        TextView header=text("PowerSense",30,TEXT);header.setTypeface(null,Typeface.BOLD);add(root,header,2);
        add(root,text("LIVE ENERGY MONITOR   /   BLUETOOTH",11,ACCENT),24);
        LinearLayout link=card(root);
        add(link,text("DEVICE CONNECTION",12,MUTED),10);
        status=text("Not connected",16,TEXT);add(link,status,4);
        deviceLabel=text("Select a paired HC-05 / HC-06 module",13,MUTED);add(link,deviceLabel,14);
        connect=button("Select Bluetooth device",true); add(link,connect,8);connect.setOnClickListener(v->choose());
        disconnect=button("Disconnect",false);add(link,disconnect,0);disconnect.setEnabled(false);disconnect.setOnClickListener(v->stop());
        LinearLayout readings=card(root);
        add(readings,text("AC CURRENT  /  RMS",12,MUTED),5);
        value=text("-- A",54,ACCENT);value.setTypeface(null,Typeface.BOLD);add(readings,value,4);
        updated=text("Waiting for a sensor reading",13,MUTED);add(readings,updated,16);
        chart=new Chart();readings.addView(chart,new LinearLayout.LayoutParams(-1,dp(135)));
        summary=text("No measurements yet",13,MUTED);add(readings,summary,0);
        LinearLayout logs=card(root);add(logs,text("SERIAL DATA",12,MUTED),10);
        raw=text("No incoming lines",13,TEXT);raw.setTypeface(Typeface.MONOSPACE);add(logs,raw,0);
        LinearLayout future=card(root);add(future,text("CLOUD INSIGHTS",12,ACCENT),7);
        add(future,text("Cloud forecasts are not connected in this prototype. Current readings are live sensor measurements, not energy or billing estimates.",14,MUTED),0);
        setContentView(scroll);
    }
    private boolean permitted() {
        if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},71);return false;
        }
        return true;
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==71 && grants.length>0 && grants[0]==PackageManager.PERMISSION_GRANTED) choose();
        else if(request==71) status.setText("Nearby devices permission is needed to connect.");
    }
    private void choose() {
        if(adapter==null){status.setText("Bluetooth unavailable on this device.");return;}
        if(!permitted())return;
        try {
            if(!adapter.isEnabled()){startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),72);return;}
            List<BluetoothDevice> devices=new ArrayList<>(adapter.getBondedDevices());
            devices.sort(Comparator.comparing(d->label(d)));
            if(devices.isEmpty()){
                new AlertDialog.Builder(this).setTitle("Pair your Bluetooth module first")
                    .setMessage("Pair your HC-05 or HC-06 in Android Bluetooth settings, then come back here.")
                    .setPositiveButton("Bluetooth settings",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setNegativeButton("Cancel",null).show();return;
            }
            String[] names=new String[devices.size()];
            for(int i=0;i<names.length;i++) names[i]=label(devices.get(i))+"\n"+devices.get(i).getAddress();
            new AlertDialog.Builder(this).setTitle("Select paired device").setItems(names,(d,w)->begin(devices.get(w)))
                .setNeutralButton("Pair another",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                .setNegativeButton("Cancel",null).show();
        } catch(SecurityException e){status.setText("Bluetooth permission was denied.");}
    }
    private String label(BluetoothDevice d){String n=d.getName();return n==null?"Unnamed Bluetooth device":n;}
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);if(request==72 && result==RESULT_OK) choose();
    }
    private void begin(BluetoothDevice d) {
        final int id=++session;
        samples.clear();events.clear();chart.invalidate();raw.setText("Waiting for serial data...");
        summary.setText("No measurements yet");value.setText("-- A");lastReading=0;
        updated.setText("Waiting for a sensor reading");
        deviceLabel.setText(label(d)+"  /  "+d.getAddress());
        serial.connect(d,new BluetoothSerial.Listener(){
            public void state(String s,boolean linked,boolean busy){runOnUiThread(()->{
                if(session!=id||isFinishing())return;
                connected=linked;
                status.setText(s);connect.setEnabled(!busy&&!linked);disconnect.setEnabled(busy||linked);
                if(!linked&&!busy){value.setText("-- A");updated.setText("Not receiving readings");}
            });}
            public void reading(String line){runOnUiThread(()->{if(session==id&&!isFinishing()) display(line);});}
        });
    }
    private void display(String line) {
        if(events.size()==6)events.removeFirst();events.addLast(line);raw.setText(String.join("\n",events));
        Double amps=ReadingParser.current(line);
        if(amps==null){updated.setText("Invalid or clipped reading: "+line);value.setText("-- A");return;}
        lastReading=SystemClock.elapsedRealtime();
        status.setText("Connected - receiving data");
        value.setText(String.format(Locale.US,"%.2f A",amps));
        updated.setText("Live  •  "+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date()));
        if(samples.size()==120)samples.removeFirst();samples.addLast(amps);chart.invalidate();
        double max=0,sum=0;for(double x:samples){max=Math.max(max,x);sum+=x;}
        summary.setText(String.format(Locale.US,"Avg %.2f A   •   Peak %.2f A   •   %d samples",sum/samples.size(),max,samples.size()));
    }
    private void stop() {
        session++;serial.disconnect();connected=false;lastReading=0;
        status.setText("Disconnected");connect.setEnabled(true);disconnect.setEnabled(false);
        value.setText("-- A");updated.setText("Not receiving readings");
    }
    @Override protected void onDestroy(){session++;serial.disconnect();handler.removeCallbacks(tick);super.onDestroy();}
    private final class Chart extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Chart(){super(MainActivity.this);}
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);float w=getWidth(),h=getHeight(),top=dp(10),bottom=h-dp(20);
            paint.setColor(0xff27505a);paint.setStrokeWidth(dp(1));paint.setStyle(Paint.Style.STROKE);
            for(int i=0;i<4;i++){float y=top+(bottom-top)*i/3;canvas.drawLine(0,y,w,y,paint);}
            if(samples.isEmpty())return;
            double max=0.1;for(double n:samples)max=Math.max(max,n);
            paint.setColor(MUTED);paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
            canvas.drawText(String.format(Locale.US,"%.2f A",max),0,dp(9),paint);
            Path path=new Path();int i=0,n=samples.size();
            for(double x:samples){float px=n==1?w/2:w*i/(n-1),py=bottom-(float)(x/max)*(bottom-top);if(i++==0)path.moveTo(px,py);else path.lineTo(px,py);}
            paint.setColor(ACCENT);paint.setStrokeWidth(dp(2));paint.setStyle(Paint.Style.STROKE);
            canvas.drawPath(path,paint);if(n==1){paint.setStyle(Paint.Style.FILL);canvas.drawCircle(w/2,bottom-(float)(samples.peek()/max)*(bottom-top),dp(3),paint);}
        }
    }
}
