package com.powersense.mobile;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.util.concurrent.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=0xffeaf1f2, CARD=0xfffcfdfc, TEXT=0xff183344,
        MUTED=0xff627a84, ACCENT=0xff176d55, BORDER=0xffd8e4e5, AMBER=0xffa55b19, NAVY=0xff16364c;
    private final BluetoothSerial serial=new BluetoothSerial();
    private BluetoothAdapter adapter;
    private BleSerial ble;
    private boolean pendingBle;
    private BluetoothLeScanner scanner;
    private ScanCallback activeScan;
    private AlertDialog scanDialog;
    private TextView status, deviceLabel, value, updated, raw, summary;
    private Button connect, disconnect;
    private Chart chart;
    private long lastReading=0;
    private double lastAmps=0;
    private ReadingStore dataStore;
    private final ExecutorService dbWorker=Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private double voltage=230,pf=1,tariff=0,budget=0,alertAmps=0;
    private JSONArray profiles=new JSONArray();
    private JSONArray training=new JSONArray();
    private TextView trainingList;
    private TextView watts,alert,dayEnergy,dayCost,dayStatus,budgetText,historyTotal,historyRows,cloudStatus,forecast,appliances,recommendations,profileList,connectionBadge;
    private ProgressBar budgetProgress;
    private HistoryBars historyBars;
    private Button requestInsights;
    private ScrollView[] pages=new ScrollView[4];
    private Button[] tabs=new Button[4];
    private int selectedTab=0,historyDays=1;
    private boolean statsBusy=false,cloudBusy=false,trainingBusy=false;
    private long lastStatsRefresh=0;
    private boolean connected=false;
    private int session=0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayDeque<Double> samples=new ArrayDeque<>();
    private final ArrayDeque<String> events=new ArrayDeque<>();
    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if(connected && lastReading>0 && SystemClock.elapsedRealtime()-lastReading>3000) {
                updated.setText("Signal stale - no recent reading"); value.setText("-- A");watts.setText("Estimated power -- W");
            }
            if(SystemClock.elapsedRealtime()-lastStatsRefresh>5000)refreshStats();
            handler.postDelayed(this,1000);
        }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(CARD);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        BluetoothManager mgr=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        adapter=mgr==null?null:mgr.getAdapter();
        ble=new BleSerial(getApplicationContext());
        prefs=getSharedPreferences("energy_settings",MODE_PRIVATE);
        voltage=prefs.getFloat("voltage",230);pf=prefs.getFloat("pf",1);tariff=prefs.getFloat("tariff",0);budget=prefs.getFloat("budget",0);alertAmps=prefs.getFloat("alert_amps",0);
        try{profiles=new JSONArray(prefs.getString("profiles","[]"));training=new JSONArray(prefs.getString("training","[]"));}catch(JSONException ignored){}
        dataStore=new ReadingStore(getApplicationContext());
        render();refreshStats();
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
        LinearLayout l=column(); l.setPadding(dp(18),dp(18),dp(18),dp(18)); l.setBackground(tileBackground(CARD,16)); add(root,l,14); return l;
    }
    private Button button(String label, boolean primary) {
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(primary?Color.WHITE:TEXT);
        b.setBackground(primary?round(NAVY,12):tileBackground(CARD,12)); b.setMinHeight(dp(48));return b;
    }
    private GradientDrawable tileBackground(int color,int radius) {
        GradientDrawable d=round(color,radius);d.setStroke(dp(1),BORDER);return d;
    }
    private void bold(TextView v){v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));}
    private TextView metric(LinearLayout container,String label,String initial,int color) {
        TextView l=text(label,11,MUTED);bold(l);add(container,l,8);
        TextView n=text(initial,25,color);bold(n);add(container,n,0);return n;
    }
    private LinearLayout horizontal(){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);return row;}
    private LinearLayout flexTile(LinearLayout row,boolean right){
        LinearLayout v=column();v.setPadding(dp(15),dp(15),dp(15),dp(15));v.setBackground(tileBackground(CARD,18));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);if(right)p.leftMargin=dp(10);row.addView(v,p);return v;
    }
    private LinearLayout makePage(int index,FrameLayout frame){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);
        LinearLayout root=column();root.setPadding(dp(18),dp(6),dp(18),dp(18));scroll.addView(root);
        pages[index]=scroll;frame.addView(scroll,new FrameLayout.LayoutParams(-1,-1));return root;
    }
    private void render() {
        LinearLayout shell=column();shell.setBackgroundColor(BG);
        LinearLayout header=column();header.setPadding(dp(20),dp(12),dp(20),dp(11));add(shell,header,0);
        LinearLayout top=horizontal();top.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo=text("PowerSense",26,TEXT);bold(logo);top.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        connectionBadge=text("Not connected",12,MUTED);bold(connectionBadge);connectionBadge.setPadding(dp(12),dp(7),dp(12),dp(7));connectionBadge.setBackground(round(CARD,16));top.addView(connectionBadge);add(header,top,3);
        add(header,text("Household energy monitor",13,MUTED),0);
        FrameLayout frame=new FrameLayout(this);shell.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout live=makePage(0,frame);buildLive(live);
        LinearLayout history=makePage(1,frame);buildHistory(history);
        LinearLayout insights=makePage(2,frame);buildInsights(insights);
        LinearLayout settings=makePage(3,frame);buildSettings(settings);
        LinearLayout nav=horizontal();nav.setPadding(dp(7),dp(6),dp(7),dp(9));nav.setBackgroundColor(CARD);
        String[] names={"Overview","Usage","Insights","Manage"};
        for(int i=0;i<names.length;i++){final int index=i;Button b=button(names[i],false);b.setTextSize(11);b.setPadding(0,dp(4),0,dp(3));b.setGravity(Gravity.CENTER);b.setCompoundDrawablePadding(dp(1));tabs[i]=b;LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(54),1);p.setMargins(dp(3),0,dp(3),0);nav.addView(b,p);b.setOnClickListener(v->showTab(index));}
        shell.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        setContentView(shell);showTab(0);
    }
    private void showTab(int index){
        selectedTab=index;
        for(int i=0;i<pages.length;i++){pages[i].setVisibility(i==index?View.VISIBLE:View.GONE);tabs[i].setTextColor(i==index?NAVY:MUTED);tabs[i].setBackground(round(i==index?0xffe3edef:CARD,12));NavGlyph glyph=new NavGlyph(i,i==index?NAVY:MUTED);glyph.setBounds(0,0,dp(22),dp(22));tabs[i].setCompoundDrawables(null,glyph,null,null);}
        if(index==1||index==0)refreshStats();
        if(index==2||index==3)refreshProfiles();
    }
    private void buildLive(LinearLayout root){
        LinearLayout sectionHeader=horizontal();sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView pageTitle=text("Energy overview",25,TEXT);bold(pageTitle);sectionHeader.addView(pageTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView date=text(new java.text.SimpleDateFormat("d MMM",Locale.getDefault()).format(new Date()),13,MUTED);sectionHeader.addView(date);add(root,sectionHeader,12);
        LinearLayout hero=column();hero.setPadding(dp(18),dp(18),dp(18),dp(15));hero.setBackground(tileBackground(CARD,17));add(root,hero,12);
        LinearLayout title=horizontal();title.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=text("Current consumption",16,TEXT);bold(heading);title.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView badge=text("RMS",11,MUTED);badge.setPadding(dp(10),dp(5),dp(10),dp(5));badge.setBackground(round(BG,12));title.addView(badge);add(hero,title,10);
        value=text("-- A",51,NAVY);value.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));add(hero,value,0);
        watts=text("Estimated power -- W",15,ACCENT);bold(watts);add(hero,watts,2);
        updated=text("Waiting for a sensor reading",12,MUTED);add(hero,updated,14);
        chart=new Chart();hero.addView(chart,new LinearLayout.LayoutParams(-1,dp(126)));
        summary=text("The latest 120 readings",12,MUTED);add(hero,summary,0);
        LinearLayout link=card(root);
        TextView cn=text("Sensor",17,TEXT);bold(cn);add(link,cn,4);
        status=text("Not connected",14,MUTED);add(link,status,3);deviceLabel=text("Bluetooth Classic or LE",12,MUTED);add(link,deviceLabel,9);
        LinearLayout buttons=horizontal();connect=button("Connect",true);disconnect=button("Disconnect",false);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(44),1);cp.rightMargin=dp(8);buttons.addView(connect,cp);buttons.addView(disconnect,new LinearLayout.LayoutParams(0,dp(44),1));add(link,buttons,0);
        connect.setOnClickListener(v->choose());disconnect.setEnabled(false);disconnect.setOnClickListener(v->stop());
        TextView report=text("Today's report",20,TEXT);bold(report);add(root,report,10);
        LinearLayout reportBox=column();reportBox.setBackground(tileBackground(CARD,16));reportBox.setPadding(dp(15),dp(15),dp(15),dp(15));add(root,reportBox,10);
        dayEnergy=reportRow(reportBox,0,"Estimated energy","0.000 kWh");
        separator(reportBox);
        dayCost=reportRow(reportBox,1,"Estimated cost","Set tariff");
        separator(reportBox);
        dayStatus=text("Only recorded monitoring time counts.",12,MUTED);add(reportBox,dayStatus,0);
        LinearLayout budgetCard=card(root);
        TextView bl=text("Monthly budget",17,TEXT);bold(bl);add(budgetCard,bl,8);
        budgetText=text("Set a tariff and budget in Manage",16,NAVY);bold(budgetText);add(budgetCard,budgetText,10);
        budgetProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);budgetProgress.setMax(100);budgetProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));budgetCard.addView(budgetProgress,new LinearLayout.LayoutParams(-1,dp(9)));add(budgetCard,text("Estimates use recorded current and your settings.",11,MUTED),0);
        alert=text("Readings and estimates are informational only.",12,MUTED);add(root,alert,12);
        LinearLayout rawCard=card(root);Button rawToggle=button("Show serial diagnostics",false);add(rawCard,rawToggle,0);
        raw=text("No incoming lines",12,TEXT);raw.setTypeface(Typeface.MONOSPACE);raw.setVisibility(View.GONE);add(rawCard,raw,0);
        rawToggle.setOnClickListener(v->{boolean visible=raw.getVisibility()==View.VISIBLE;raw.setVisibility(visible?View.GONE:View.VISIBLE);rawToggle.setText(visible?"Show serial diagnostics":"Hide serial diagnostics");});
    }
    private void separator(LinearLayout l){View line=new View(this);line.setBackgroundColor(BORDER);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));p.setMargins(0,dp(12),0,dp(12));l.addView(line,p);}
    private TextView reportRow(LinearLayout parent,int kind,String label,String amount){
        LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon=text(kind==0?"kWh":"₦",kind==0?13:27,kind==0?ACCENT:NAVY);icon.setGravity(Gravity.CENTER);icon.setBackground(round(kind==0?0xffe4f1e8:0xffe3ebf2,13));row.addView(icon,new LinearLayout.LayoutParams(dp(43),dp(43)));
        LinearLayout col=column();col.setPadding(dp(12),0,0,0);TextView l=text(label,13,MUTED);col.addView(l);TextView val=text(amount,23,TEXT);bold(val);col.addView(val);row.addView(col,new LinearLayout.LayoutParams(0,-2,1));add(parent,row,0);return val;
    }
    private void buildHistory(LinearLayout root){
        TextView heading=text("Your energy history",25,TEXT);bold(heading);add(root,heading,3);
        add(root,text("Readings are stored on this phone, even after closing the app.",13,MUTED),14);
        LinearLayout filters=horizontal();String[] names={"Today","7 days","30 days"};int[] days={1,7,30};
        for(int i=0;i<3;i++){final int n=days[i];Button x=button(names[i],i==0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(44),1);p.setMargins(0,0,dp(5),0);filters.addView(x,p);x.setOnClickListener(v->{historyDays=n;for(int k=0;k<3;k++){Button f=(Button)filters.getChildAt(k);boolean is=days[k]==n;f.setBackground(round(is?NAVY:CARD,12));f.setTextColor(is?Color.WHITE:TEXT);}refreshStats();});}add(root,filters,14);
        LinearLayout card=card(root);
        historyTotal=text("No saved readings",18,TEXT);bold(historyTotal);add(card,historyTotal,10);
        historyBars=new HistoryBars();card.addView(historyBars,new LinearLayout.LayoutParams(-1,dp(150)));
        add(card,text("Hourly recorded energy estimates (kWh)",12,MUTED),0);
        LinearLayout detail=card(root);add(detail,text("RECENT HOURLY TOTALS",12,ACCENT),8);historyRows=text("No readings yet",13,TEXT);add(detail,historyRows,0);
        Button export=button("Export all readings as CSV",true);add(root,export,8);export.setOnClickListener(v->exportReadings());
        add(root,text("Unmonitored gaps are not counted as energy use. Reopen the app and reconnect to resume collection.",12,MUTED),0);
    }
    private void buildInsights(LinearLayout root){
        TextView title=text("Energy intelligence",25,TEXT);bold(title);add(root,title,3);
        add(root,text("Personalized models run privately on your phone.",14,MUTED),14);
        LinearLayout c=card(root);TextView badge=text("ON-DEVICE MACHINE LEARNING",12,ACCENT);bold(badge);add(c,badge,8);
        cloudStatus=text("Ready to analyze saved sensor data. No network required.",14,MUTED);add(c,cloudStatus,12);
        requestInsights=button("Run AI analysis",true);add(c,requestInsights,8);requestInsights.setOnClickListener(v->requestLocal());
        add(c,text("The forecast is fitted to recent current readings and checked against a simple baseline.",12,MUTED),0);
        LinearLayout fc=card(root);add(fc,text("USAGE FORECAST",12,ACCENT),8);
        forecast=text("Collect at least 30 consecutive seconds of live readings to train a forecast.",15,TEXT);add(fc,forecast,0);
        LinearLayout ac=card(root);add(ac,text("POSSIBLE APPLIANCES",12,ACCENT),8);appliances=text("Train the classifier with known single-load examples in Manage. Current alone cannot identify every appliance.",15,TEXT);add(ac,appliances,8);
        Button train=button("Train an appliance",false);add(ac,train,0);train.setOnClickListener(v->trainDialog());
        LinearLayout rec=card(root);add(rec,text("MANAGEMENT TIPS",12,ACCENT),8);recommendations=text("Compare recorded energy against your budget and switch off unnecessary loads.",14,TEXT);add(rec,recommendations,0);
    }
    private EditText field(LinearLayout l,String label,String content,boolean number) {
        TextView lab=text(label,12,MUTED);add(l,lab,3);EditText e=new EditText(this);e.setText(content);e.setTextSize(15);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setSingleLine(true);
        e.setInputType(number?android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL:android.text.InputType.TYPE_CLASS_TEXT);
        e.setPadding(dp(12),dp(10),dp(12),dp(10));e.setBackground(tileBackground(0xfff4f8f8,9));add(l,e,10);return e;
    }
    private void buildSettings(LinearLayout root){
        TextView title=text("Manage your electricity",24,TEXT);bold(title);add(root,title,3);add(root,text("Set assumptions, cost goals and device profiles.",13,MUTED),14);
        LinearLayout c=card(root);
        add(c,text("ENERGY ESTIMATE SETTINGS",12,ACCENT),10);
        EditText ev=field(c,"Nominal voltage (V)",String.format(Locale.US,"%.0f",voltage),true);
        EditText ep=field(c,"Assumed power factor (0.1 - 1)",String.format(Locale.US,"%.2f",pf),true);
        EditText et=field(c,"Actual tariff (NGN / kWh; 0 = unset)",String.format(Locale.US,"%.2f",tariff),true);
        EditText eb=field(c,"Monthly budget (NGN; 0 = unset)",String.format(Locale.US,"%.2f",budget),true);
        EditText ea=field(c,"Current reminder threshold (A; 0 = off)",String.format(Locale.US,"%.2f",alertAmps),true);
        Button save=button("Save energy settings",true);add(c,save,8);save.setOnClickListener(v->{try{
            double nv=num(ev,100,260),np=num(ep,.1,1),nt=num(et,0,100000),nb=num(eb,0,1000000000),na=num(ea,0,100);
            voltage=nv;pf=np;tariff=nt;budget=nb;alertAmps=na;dbWorker.execute(()->dataStore.newSession());
            prefs.edit().putFloat("voltage",(float)nv).putFloat("pf",(float)np).putFloat("tariff",(float)nt).putFloat("budget",(float)nb).putFloat("alert_amps",(float)na).apply();
            refreshStats();Toast.makeText(this,"Settings saved",Toast.LENGTH_SHORT).show();
        }catch(IllegalArgumentException ex){Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}});
        add(c,text("Power and kWh are estimates from current, assumed voltage and power factor. Changes apply to future recordings.",12,MUTED),0);
        LinearLayout devices=card(root);add(devices,text("APPLIANCE PROFILES",12,ACCENT),8);profileList=text("No profiles yet.",13,TEXT);add(devices,profileList,10);
        Button addProfile=button("Add known appliance",true);add(devices,addProfile,8);addProfile.setOnClickListener(v->profileDialog());
        Button remove=button("Remove a profile",false);add(devices,remove,0);remove.setOnClickListener(v->removeProfile());
        LinearLayout ml=card(root);add(ml,text("TRAIN APPLIANCE CLASSIFIER",12,ACCENT),8);
        add(ml,text("Label an uninterrupted window when a known appliance is the only monitored load. No data leaves this phone.",13,MUTED),10);
        trainingList=text("No training examples saved.",13,TEXT);add(ml,trainingList,10);
        Button learn=button("Learn from live readings",true);add(ml,learn,8);learn.setOnClickListener(v->trainDialog());
        Button forget=button("Remove a training example",false);add(ml,forget,0);forget.setOnClickListener(v->removeTraining());
        add(root,text("PowerSense is an informational prototype, not a certified electricity meter or safety monitor.",12,MUTED),0);
    }
    private double num(EditText e,double low,double high) {
        try{double x=Double.parseDouble(e.getText().toString().trim());if(Double.isFinite(x)&&x>=low&&x<=high)return x;}catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("Check the settings values and permitted ranges.");
    }
    private void refreshProfiles(){
        if(profileList==null)return;
        StringBuilder s=new StringBuilder();
        for(int i=0;i<profiles.length();i++){JSONObject p=profiles.optJSONObject(i);if(p!=null)s.append(p.optString("name")).append("  •  ").append(String.format(Locale.US,"%.2f A",p.optDouble("amps"))).append("\n");}
        profileList.setText(s.length()==0?"No profiles yet.":s.toString().trim());
        refreshTraining();
    }
    private void profileDialog(){
        if(profiles.length()>=30){Toast.makeText(this,"Maximum 30 profiles",Toast.LENGTH_SHORT).show();return;}
        LinearLayout l=column();l.setPadding(dp(16),dp(10),dp(16),dp(4));EditText name=field(l,"Appliance name","",false);
        EditText amps=field(l,"Known single-appliance RMS current (A)",connected&&lastReading>0?String.format(Locale.US,"%.2f",lastAmps):"",true);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Add appliance profile").setView(l).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{String n=name.getText().toString().trim();if(n.isEmpty()||n.length()>50)throw new IllegalArgumentException("Enter a short appliance name");double a=num(amps,.01,100);JSONObject p=new JSONObject();p.put("name",n);p.put("amps",a);profiles.put(p);prefs.edit().putString("profiles",profiles.toString()).apply();refreshProfiles();d.dismiss();}catch(Exception ex){amps.setError(ex.getMessage());}}));d.show();
    }
    private void removeProfile(){
        if(profiles.length()==0)return;
        String[] labels=new String[profiles.length()];for(int i=0;i<labels.length;i++)labels[i]=profiles.optJSONObject(i).optString("name");
        new AlertDialog.Builder(this).setTitle("Remove profile").setItems(labels,(d,w)->{profiles.remove(w);prefs.edit().putString("profiles",profiles.toString()).apply();refreshProfiles();}).setNegativeButton("Cancel",null).show();
    }
    private long dayStart(int days){Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);c.add(Calendar.DAY_OF_YEAR,1-days);return c.getTimeInMillis();}
    private long monthStart(){Calendar c=Calendar.getInstance();c.set(Calendar.DAY_OF_MONTH,1);c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);return c.getTimeInMillis();}
    private String money(double cost){return String.format(Locale.US,"NGN %,.2f",cost);}
    private void refreshStats(){
        if(dataStore==null||statsBusy||isFinishing())return;statsBusy=true;lastStatsRefresh=SystemClock.elapsedRealtime();
        int days=historyDays;long today=dayStart(1),month=monthStart(),range=dayStart(days);
        dbWorker.execute(()->{try{
            ReadingStore.Summary d=dataStore.summary(today),m=dataStore.summary(month),h=dataStore.summary(range);
            JSONArray hourly=dataStore.hourly(Math.max(range,System.currentTimeMillis()-168L*3600000));
            runOnUiThread(()->{statsBusy=false;if(isFinishing())return;
                dayEnergy.setText(String.format(Locale.US,"%.3f kWh",d.kwh));dayCost.setText(tariff>0?money(d.kwh*tariff):"Set tariff");
                dayStatus.setText(String.format(Locale.US,"%,d readings today • %.1f min monitored",d.count,d.seconds/60));
                double cost=m.kwh*tariff;budgetText.setText(tariff>0?(budget>0?money(cost)+" / "+money(budget):money(cost)+" this month • Set a budget"): "Set a tariff and budget in Manage");budgetProgress.setProgress(budget>0&&tariff>0?(int)Math.min(100,cost*100/budget):0);
                historyTotal.setText(String.format(Locale.US,"%.3f kWh   •   %,d readings\n%.1f h monitored   •   Peak %.2f A",h.kwh,h.count,h.seconds/3600,h.peak));
                historyBars.update(hourly);
                StringBuilder rows=new StringBuilder();java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("dd MMM HH:mm",Locale.getDefault());
                for(int i=hourly.length()-1;i>=0&&i>=hourly.length()-8;i--){JSONObject o=hourly.optJSONObject(i);rows.append(fmt.format(new Date(o.optLong("t")))).append("  •  ").append(String.format(Locale.US,"%.3f kWh  /  %.2f A avg",o.optDouble("kwh"),o.optDouble("avg"))).append("\n");}
                historyRows.setText(rows.length()==0?"No saved readings yet.":rows.toString().trim());if(historyDays!=days)refreshStats();
            });
        }catch(Exception e){runOnUiThread(()->{statsBusy=false;dayStatus.setText("Reading history unavailable: "+e.getClass().getSimpleName());});}});
    }
    private void exportReadings(){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("text/csv");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,"PowerSense_readings.csv");startActivityForResult(i,73);
    }
    private void exportTo(Uri uri){
        dbWorker.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Cannot open file");dataStore.export(out);runOnUiThread(()->Toast.makeText(this,"CSV saved",Toast.LENGTH_SHORT).show());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Export failed: "+e.getMessage(),Toast.LENGTH_LONG).show());}});
    }
    private static final class Window {
        final double[] readings;final long start,end;
        Window(double[] readings,long start,long end){this.readings=readings;this.start=start;this.end=end;}
    }
    // Aggregate to a regular 1 Hz series; do not bridge missing seconds.
    private Window window(JSONArray points,int maxSamples){
        TreeMap<Long,double[]> grouped=new TreeMap<>();
        for(int i=0;i<points.length();i++){
            JSONObject p=points.optJSONObject(i);if(p==null)continue;long time=p.optLong("t")/1000;double x=p.optDouble("a");
            if(!Double.isFinite(x)||x<0||x>100)continue;
            double[] bin=grouped.computeIfAbsent(time,k->new double[2]);bin[0]+=x;bin[1]++;
        }
        List<Double> samples=new ArrayList<>();long last=-1;
        for(Map.Entry<Long,double[]> e:grouped.entrySet()){
            if(last>=0&&e.getKey()!=last+1)samples.clear();
            samples.add(e.getValue()[0]/e.getValue()[1]);last=e.getKey();
        }
        int count=Math.min(maxSamples,samples.size());double[] series=new double[count];
        for(int i=0;i<count;i++)series[i]=samples.get(samples.size()-count+i);
        return new Window(series,(last-count+1)*1000,last*1000+999);
    }
    private List<LocalModels.Example> trainingExamples(JSONArray items){
        ArrayList<LocalModels.Example> list=new ArrayList<>();
        for(int i=0;i<items.length();i++){
            JSONObject o=items.optJSONObject(i);if(o==null)continue;JSONArray arr=o.optJSONArray("features");if(arr==null||arr.length()!=LocalModels.FEATURES)continue;
            double[] v=new double[arr.length()];boolean valid=true;for(int k=0;k<v.length;k++){v[k]=arr.optDouble(k,Double.NaN);valid&=Double.isFinite(v[k]);}
            if(valid)list.add(new LocalModels.Example(o.optString("name"),v));
        }return list;
    }
    private void refreshTraining(){
        if(trainingList==null)return;
        Map<String,Integer> counts=new TreeMap<>();for(int i=0;i<training.length();i++){JSONObject o=training.optJSONObject(i);if(o!=null)counts.merge(o.optString("name"),1,Integer::sum);}
        StringBuilder b=new StringBuilder();for(Map.Entry<String,Integer> e:counts.entrySet())b.append(e.getKey()).append("  •  ").append(e.getValue()).append(" labeled windows\n");
        trainingList.setText(b.length()==0?"No labeled examples. Aim for two or more windows per appliance and at least two appliances.":b.toString().trim()+"\n\nTwo appliances with two or more windows each are needed to classify.");
    }
    private void trainDialog(){
        if(trainingBusy)return;
        if(!connected||lastReading==0||SystemClock.elapsedRealtime()-lastReading>3000){Toast.makeText(this,"Connect the sensor and collect live readings first.",Toast.LENGTH_LONG).show();return;}
        if(training.length()>=200){Toast.makeText(this,"Remove an older example before adding more.",Toast.LENGTH_LONG).show();return;}
        LinearLayout layout=column();layout.setPadding(dp(16),dp(10),dp(16),dp(6));
        add(layout,text("With the existing safe measurement setup, let one known appliance run for at least 20 consecutive seconds. Use a new time window for every example.",14,MUTED),8);
        EditText input=field(layout,"Appliance label (same name for repeat samples)","",false);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Learn a current signature").setView(layout).setPositiveButton("Capture recent readings",null).setNegativeButton("Cancel",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String name=input.getText().toString().trim();if(name.isEmpty()||name.length()>50){input.setError("Enter a label (1-50 characters)");return;}d.dismiss();captureTraining(name);}));
        d.show();
    }
    private void captureTraining(String name){
        if(trainingBusy)return;trainingBusy=true;long latestEnd=0;
        for(int i=0;i<training.length();i++){JSONObject q=training.optJSONObject(i);if(q!=null)latestEnd=Math.max(latestEnd,q.optLong("end",0));}
        final long after=Math.max(latestEnd+1,System.currentTimeMillis()-31000);
        dbWorker.execute(()->{try{
            Window w=window(dataStore.recent(after),20);
            if(w.readings.length<20||System.currentTimeMillis()-w.end>3000)throw new IllegalArgumentException("Collect at least 20 new, uninterrupted seconds before labeling another window.");
            if(LocalModels.mean(w.readings)<.05)throw new IllegalArgumentException("Current is near idle; wait for a known measurable load.");
            double[] f=LocalModels.features(w.readings);JSONObject item=new JSONObject();JSONArray arr=new JSONArray();
            for(double v:f)arr.put(v);item.put("name",name.trim());item.put("start",w.start);item.put("end",w.end);item.put("features",arr);
            runOnUiThread(()->{trainingBusy=false;if(isFinishing())return;training.put(item);prefs.edit().putString("training",training.toString()).apply();refreshTraining();Toast.makeText(this,"Training example saved for "+name,Toast.LENGTH_LONG).show();});
        }catch(Exception ex){runOnUiThread(()->{trainingBusy=false;if(!isFinishing())Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();});}});
    }
    private void removeTraining(){
        if(training.length()==0)return;String[] options=new String[training.length()];
        for(int i=0;i<options.length;i++){JSONObject q=training.optJSONObject(i);options[i]=q.optString("name")+" • "+new java.text.SimpleDateFormat("dd MMM HH:mm",Locale.getDefault()).format(new Date(q.optLong("end")));}
        new AlertDialog.Builder(this).setTitle("Remove a labeled example").setItems(options,(d,w)->{training.remove(w);prefs.edit().putString("training",training.toString()).apply();refreshTraining();}).setNegativeButton("Cancel",null).show();
    }
    private void requestLocal(){
        if(cloudBusy)return;
        final double v=voltage,p=pf,t=tariff;final String examples=training.toString();
        cloudBusy=true;requestInsights.setEnabled(false);cloudStatus.setText("Fitting and validating models on your phone...");
        dbWorker.execute(()->{try{
            Window w=window(dataStore.recent(System.currentTimeMillis()-10*60*1000),600);
            LocalModels.Forecast fit=LocalModels.forecast(w.readings,1);
            double[] current=Arrays.copyOfRange(w.readings,Math.max(0,w.readings.length-20),w.readings.length);
            LocalModels.Classification match=LocalModels.classify(current,trainingExamples(new JSONArray(examples)));
            JSONArray hourly=dataStore.hourly(System.currentTimeMillis()-24L*3600000);
            double covered=0,kwh=0;
            for(int i=0;i<hourly.length();i++){JSONObject o=hourly.optJSONObject(i);covered+=o.optDouble("seconds",0);kwh+=o.optDouble("kwh",0);}
            final double hours=covered/3600,daily=hours>=18?kwh/hours*24:Double.NaN;
            final boolean stale=w.readings.length>0&&System.currentTimeMillis()-w.end>3000;
            runOnUiThread(()->showLocal(fit,match,hours,daily,v,p,t,stale));
        }catch(Exception ex){runOnUiThread(()->{cloudBusy=false;requestInsights.setEnabled(true);cloudStatus.setText("Analysis unavailable: "+ex.getMessage());});}});
    }
    private void showLocal(LocalModels.Forecast f,LocalModels.Classification cls,double hours,double daily,double v,double p,double tariff,boolean stale){
        cloudBusy=false;requestInsights.setEnabled(true);cloudStatus.setText("Analyzed on this device • "+new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date())+(stale?" • last recorded samples":""));
        String prediction=f==null?"Need 30 consecutive seconds of readings to fit and validate the time-series model.":String.format(Locale.US,"%s\nNext reading: %.2f A\nNext-minute mean: %.2f A\nValidation MAE: %.3f A (baseline %.3f A)\n%d recent 1-second samples.",f.method,f.nextA,f.minuteA,f.mae,f.baselineMae,f.n);
        if(f!=null){double est=f.minuteA*v*p/1000;prediction+=String.format(Locale.US,"\nIf the predicted mean is sustained: %.3f kWh over one hour.",est);if(tariff>0)prediction+="\nConditional hour cost: "+money(est*tariff);}
        prediction+="\n\n"+(Double.isNaN(daily)?String.format(Locale.US,"Tomorrow baseline: %.1f of 18 monitored hours needed.",hours):String.format(Locale.US,"Tomorrow baseline: %.3f kWh if observed loads continue (coverage-adjusted historical estimate).",daily));if(!Double.isNaN(daily)&&tariff>0)prediction+="\nEstimated day cost: "+money(daily*tariff);
        forecast.setText(prediction+"\nNot a guaranteed future bill.");
        appliances.setText(cls.label==null?cls.reason:"Possible match: "+cls.label+"\nWeighted k-nearest neighbors: "+cls.matches+" of "+cls.k+" nearest training windows.\n"+cls.reason+(stale?" (last recorded load, not live).":""));
        String tips="• Check recent history for avoidable sustained loads.\n\n";
        if(f==null)tips+="• Keep recording to train the time-series forecast.\n\n";
        if(cls.label==null)tips+="• Label more independent single-appliance windows; similar or combined loads remain ambiguous.\n\n";
        if(tariff<=0)tips+="• Enter your actual electricity tariff to calculate cost estimates.\n\n";
        tips+="• Estimates depend on voltage and power-factor assumptions. Use a rated meter for billing or safety decisions.";
        recommendations.setText(tips);
    }
    private boolean permitted(boolean le) {
        ArrayList<String> missing=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=31) {
            if(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            if(checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)!=PackageManager.PERMISSION_GRANTED)
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
        } else if(le && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if(!missing.isEmpty()) { pendingBle=le; requestPermissions(missing.toArray(new String[0]),71); return false; }
        return true;
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==71) {
            boolean all=grants.length>0;
            for(int result:grants) all &= result==PackageManager.PERMISSION_GRANTED;
            if(all) chooseMode(pendingBle);
            else status.setText("Allow Bluetooth/Nearby devices; Android 8-11 also needs location permission for BLE scanning.");
        }
    }
    private void choose() {
        if(adapter==null){status.setText("Bluetooth unavailable on this device.");return;}
        new AlertDialog.Builder(this).setTitle("Connection type")
            .setItems(new String[]{"Bluetooth Classic (HC-05 / HC-06)","Bluetooth LE (HM-10 / BLE UART)"},(d,w)->chooseMode(w==1))
            .setNegativeButton("Cancel",null).show();
    }
    private void chooseMode(boolean le) {
        pendingBle=le;
        if(!permitted(le))return;
        try {
            if(!adapter.isEnabled()){startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),72);return;}
            if(le) scanBle(); else chooseClassic();
        } catch(SecurityException e){status.setText("Bluetooth permission denied: "+e.getMessage());}
    }
    private void chooseClassic() {
        List<BluetoothDevice> devices=new ArrayList<>();
        for(BluetoothDevice d:adapter.getBondedDevices())if(d.getType()!=BluetoothDevice.DEVICE_TYPE_LE)devices.add(d);
        devices.sort(Comparator.comparing(d->label(d)));
        if(devices.isEmpty()){
            new AlertDialog.Builder(this).setTitle("Pair your Classic module first")
                .setMessage("Pair HC-05 or HC-06 in Android Bluetooth settings. For a BLE module, choose Bluetooth LE instead.")
                .setPositiveButton("Bluetooth settings",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                .setNegativeButton("Cancel",null).show();return;
        }
        String[] names=new String[devices.size()];
        for(int i=0;i<names.length;i++)names[i]=label(devices.get(i))+"\n"+devices.get(i).getAddress();
        new AlertDialog.Builder(this).setTitle("Select paired Classic device")
            .setItems(names,(d,w)->begin(devices.get(w),false))
            .setNeutralButton("Pair another",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
            .setNegativeButton("Cancel",null).show();
    }
    private void stopScan() {
        ScanCallback cb=activeScan;activeScan=null;
        if(scanner!=null&&cb!=null)try{scanner.stopScan(cb);}catch(SecurityException ignored){}
        scanner=null;
    }
    private void scanBle() {
        stopScan();
        scanner=adapter.getBluetoothLeScanner();
        if(scanner==null){status.setText("BLE scanner unavailable.");return;}
        List<BluetoothDevice> devices=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        List<String> names=new ArrayList<>();
        ArrayAdapter<String> rows=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,names);
        for(BluetoothDevice d:adapter.getBondedDevices()) {
            if(d.getType()!=BluetoothDevice.DEVICE_TYPE_CLASSIC && seen.add(d.getAddress())){
                devices.add(d);rows.add(label(d)+" [paired]\n"+d.getAddress());
            }
        }
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Scanning nearby BLE devices...")
            .setAdapter(rows,(d,w)->{if(w<devices.size()){stopScan();begin(devices.get(w),true);}})
            .setNegativeButton("Cancel",null).create();
        scanDialog=dialog;
        dialog.setOnDismissListener(d->{if(scanDialog==dialog){scanDialog=null;stopScan();}});
        activeScan=new ScanCallback(){
            @Override public void onScanResult(int type,ScanResult result){runOnUiThread(()->{
                if(scanDialog!=dialog||activeScan!=this||isFinishing())return;
                BluetoothDevice d=result.getDevice();
                if(seen.add(d.getAddress())){
                    devices.add(d);
                    String name=result.getScanRecord()==null?null:result.getScanRecord().getDeviceName();
                    rows.add((name==null?label(d):name)+"\n"+d.getAddress()+"  •  "+result.getRssi()+" dBm");
                }
            });}
            @Override public void onScanFailed(int code){runOnUiThread(()->{
                if(scanDialog==dialog){stopScan();dialog.setTitle("BLE scan failed: "+code);}
            });}
        };
        dialog.show();
        try {scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),activeScan);}
        catch(RuntimeException e){stopScan();dialog.setTitle("BLE scan could not start");status.setText(String.valueOf(e.getMessage()));}
        handler.postDelayed(()->{if(scanDialog==dialog){stopScan();dialog.setTitle(devices.isEmpty()?"No BLE devices found - retry or enable Location on Android 8-11":"Select nearby BLE module");}},12000);
    }
    private String label(BluetoothDevice d){
        try{String n=d.getName();return n==null?"Unnamed Bluetooth device":n;}catch(SecurityException e){return "Bluetooth device";}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);if(request==72 && result==RESULT_OK) chooseMode(pendingBle);
        if(request==73&&result==RESULT_OK&&data!=null&&data.getData()!=null)exportTo(data.getData());
    }
    private void begin(BluetoothDevice d,boolean le) {
        final int id=++session;
        serial.disconnect();ble.disconnect();stopScan();dbWorker.execute(()->dataStore.newSession());
        try{adapter.cancelDiscovery();}catch(SecurityException ignored){}
        samples.clear();events.clear();chart.invalidate();raw.setText("Waiting for serial data...");
        summary.setText("No measurements yet");value.setText("-- A");watts.setText("Estimated power -- W");lastReading=0;
        updated.setText("Waiting for a sensor reading");
        deviceLabel.setText(label(d)+"  /  "+(le?"BLE":"Classic")+"  /  "+d.getAddress());
        BluetoothSerial.Listener listener=new BluetoothSerial.Listener(){
            public void state(String s,boolean linked,boolean busy){runOnUiThread(()->{
                if(session!=id||isFinishing())return;
                connected=linked;
                connectionBadge.setText(linked?"Connected":busy?"Connecting":"Not connected");connectionBadge.setTextColor(linked?ACCENT:MUTED);
                if(!linked&&!busy)dbWorker.execute(()->dataStore.newSession());
                status.setText(s);connect.setEnabled(!busy&&!linked);disconnect.setEnabled(busy||linked);
                if(!linked&&!busy){value.setText("-- A");watts.setText("Estimated power -- W");updated.setText("Not receiving readings");}
            });}
            public void reading(String line){runOnUiThread(()->{if(session==id&&!isFinishing()) display(line);});}
        };
        if(le) ble.connect(d,listener,(options,select)->{
            if(session!=id||isFinishing())return;
            new AlertDialog.Builder(this).setTitle("Choose BLE receive characteristic")

                .setItems(options,(dlg,w)->select.accept(w))
                .setOnCancelListener(dlg->stop()).setNegativeButton("Cancel",(dlg,w)->stop()).show();
        }); else serial.connect(d,listener);
    }
    private void display(String line) {
        if(events.size()==6)events.removeFirst();events.addLast(line);raw.setText(String.join("\n",events));
        Double amps=ReadingParser.current(line);
        if(amps==null){updated.setText("Invalid or clipped reading: "+line);value.setText("-- A");watts.setText("Estimated power -- W");dbWorker.execute(()->dataStore.newSession());return;}
        lastReading=SystemClock.elapsedRealtime();lastAmps=amps;
        final long timestamp=System.currentTimeMillis();final double v=voltage,p=pf,a=amps;dbWorker.execute(()->{try{dataStore.record(timestamp,a,v,p);}catch(Exception e){runOnUiThread(()->dayStatus.setText("Could not save reading: "+e.getClass().getSimpleName()));}});
        watts.setText(String.format(Locale.US,"Estimated power %.0f W",EnergyMath.estimatedWatts(amps,voltage,pf)));
        alert.setText(alertAmps>0&&amps>=alertAmps?"Current is above your chosen reminder threshold.":"Readings and estimates are informational only.");alert.setTextColor(alertAmps>0&&amps>=alertAmps?AMBER:MUTED);
        status.setText("Connected - receiving data");
        value.setText(String.format(Locale.US,"%.2f A",amps));
        updated.setText("Live  •  "+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date()));
        if(samples.size()==120)samples.removeFirst();samples.addLast(amps);chart.invalidate();
        double max=0,sum=0;for(double x:samples){max=Math.max(max,x);sum+=x;}
        summary.setText(String.format(Locale.US,"Avg %.2f A   •   Peak %.2f A   •   %d samples",sum/samples.size(),max,samples.size()));
    }
    private void stop() {
        session++;serial.disconnect();ble.disconnect();stopScan();dbWorker.execute(()->dataStore.newSession());connected=false;lastReading=0;
        connectionBadge.setText("Not connected");connectionBadge.setTextColor(MUTED);watts.setText("Estimated power -- W");
        status.setText("Disconnected");connect.setEnabled(true);disconnect.setEnabled(false);
        value.setText("-- A");updated.setText("Not receiving readings");
    }
    @Override protected void onDestroy(){session++;stopScan();serial.disconnect();if(ble!=null)ble.disconnect();handler.removeCallbacksAndMessages(null);dbWorker.execute(()->dataStore.close());dbWorker.shutdown();super.onDestroy();}
    private final class Chart extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Chart(){super(MainActivity.this);}
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);float w=getWidth(),h=getHeight(),top=dp(10),bottom=h-dp(20);
            paint.setColor(BORDER);paint.setStrokeWidth(dp(1));paint.setStyle(Paint.Style.STROKE);
            for(int i=0;i<4;i++){float y=top+(bottom-top)*i/3;canvas.drawLine(0,y,w,y,paint);}
            if(samples.isEmpty())return;
            double max=0.1;for(double n:samples)max=Math.max(max,n);
            paint.setColor(MUTED);paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
            canvas.drawText(String.format(Locale.US,"%.2f A",max),0,dp(9),paint);
            Path path=new Path();int i=0,n=samples.size();
            for(double x:samples){float px=n==1?w/2:w*i/(n-1),py=bottom-(float)(x/max)*(bottom-top);if(i++==0)path.moveTo(px,py);else path.lineTo(px,py);}
            Path fill=new Path(path);if(n>1){fill.lineTo(w,bottom);fill.lineTo(0,bottom);fill.close();paint.setColor(0xffe3f2eb);paint.setStyle(Paint.Style.FILL);canvas.drawPath(fill,paint);}
            paint.setColor(NAVY);paint.setStrokeWidth(dp(2.4f));paint.setStyle(Paint.Style.STROKE);
            canvas.drawPath(path,paint);if(n==1){paint.setStyle(Paint.Style.FILL);canvas.drawCircle(w/2,bottom-(float)(samples.peek()/max)*(bottom-top),dp(3),paint);}
        }
    }
    private final class HistoryBars extends View {
        private JSONArray values=new JSONArray();private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        HistoryBars(){super(MainActivity.this);}
        void update(JSONArray data){values=data;invalidate();}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float w=getWidth(),h=getHeight(),top=dp(15),bottom=h-dp(20);
            paint.setColor(BORDER);paint.setStrokeWidth(dp(1));for(int k=0;k<4;k++){float y=top+(bottom-top)*k/3;canvas.drawLine(0,y,w,y,paint);}
            if(values.length()==0){paint.setColor(MUTED);paint.setTextSize(dp(13));canvas.drawText("No saved data yet",dp(8),h/2,paint);return;}
            int count=Math.min(24,values.length()),start=values.length()-count;double max=.001;
            for(int i=start;i<values.length();i++)max=Math.max(max,values.optJSONObject(i).optDouble("kwh"));
            float slot=w/count;
            for(int i=0;i<count;i++){double x=values.optJSONObject(start+i).optDouble("kwh");float height=(float)(x/max)*(bottom-top);paint.setColor(i==count-1?ACCENT:NAVY);canvas.drawRoundRect(slot*i+dp(2),bottom-height,slot*(i+1)-dp(2),bottom,dp(3),dp(3),paint);}
            paint.setColor(MUTED);paint.setTextSize(dp(10));canvas.drawText(String.format(Locale.US,"%.3f kWh",max),0,dp(10),paint);
        }
    }

    private final class NavGlyph extends android.graphics.drawable.Drawable {
        final int kind,color;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        NavGlyph(int type,int tint){kind=type;color=tint;}
        @Override public void draw(Canvas c){
            Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            Path q=new Path();
            if(kind==0){q.moveTo(3,11);q.lineTo(12,3);q.lineTo(21,11);q.moveTo(6,10);q.lineTo(6,21);q.lineTo(18,21);q.lineTo(18,10);q.moveTo(10,21);q.lineTo(10,15);q.lineTo(14,15);q.lineTo(14,21);c.drawPath(q,p);}
            else if(kind==1){c.drawRoundRect(4,13,8,21,1,1,p);c.drawRoundRect(10,8,14,21,1,1,p);c.drawRoundRect(16,3,20,21,1,1,p);}
            else if(kind==2){c.drawCircle(12,12,9,p);q.moveTo(5,13);q.lineTo(9,13);q.lineTo(11,8);q.lineTo(14,16);q.lineTo(16,12);q.lineTo(19,12);c.drawPath(q,p);}
            else{c.drawLine(4,6,20,6,p);c.drawLine(4,12,20,12,p);c.drawLine(4,18,20,18,p);p.setStyle(Paint.Style.FILL);c.drawCircle(9,6,2.4f,p);c.drawCircle(16,12,2.4f,p);c.drawCircle(11,18,2.4f,p);}
            c.restore();
        }
        @Override public void setAlpha(int a){p.setAlpha(a);}
        @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

}
