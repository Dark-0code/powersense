package com.powersense.mobile;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.io.*;
import java.util.*;

final class ReadingStore extends SQLiteOpenHelper {
    static final class Summary {
        long count;double kwh,seconds,avg,peak;
    }
    private long previousTime=0;
    private double previousAmps=0;
    ReadingStore(Context context){super(context,"powersense_readings.db",null,1);setWriteAheadLoggingEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE readings(t INTEGER PRIMARY KEY, amps REAL NOT NULL, est_w REAL NOT NULL, kwh REAL NOT NULL, seconds REAL NOT NULL)");
    }
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}
    void newSession(){previousTime=0;}
    void record(long t,double a,double v,double pf){
        double seconds=EnergyMath.seconds(previousTime,t);
        double kwh=EnergyMath.increment(previousAmps,a,v,pf,seconds);
        ContentValues values=new ContentValues();values.put("t",t);values.put("amps",a);values.put("est_w",EnergyMath.estimatedWatts(a,v,pf));values.put("kwh",kwh);values.put("seconds",seconds);
        getWritableDatabase().insertWithOnConflict("readings",null,values,SQLiteDatabase.CONFLICT_IGNORE);
        previousTime=t;previousAmps=a;
    }
    Summary summary(long start){
        Summary r=new Summary();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT COUNT(*),COALESCE(SUM(kwh),0),COALESCE(SUM(seconds),0),COALESCE(AVG(amps),0),COALESCE(MAX(amps),0) FROM readings WHERE t>=?",new String[]{Long.toString(start)})){
            if(c.moveToFirst()){r.count=c.getLong(0);r.kwh=c.getDouble(1);r.seconds=c.getDouble(2);r.avg=c.getDouble(3);r.peak=c.getDouble(4);}
        }return r;
    }
    JSONArray recent(long after)throws JSONException {
        JSONArray r=new JSONArray();try(Cursor c=getReadableDatabase().rawQuery("SELECT t,amps FROM (SELECT t,amps FROM readings WHERE t>=? ORDER BY t DESC LIMIT 600) ORDER BY t ASC",new String[]{Long.toString(after)})){
            while(c.moveToNext()){JSONObject o=new JSONObject();o.put("t",c.getLong(0));o.put("a",c.getDouble(1));r.put(o);}
        }return r;
    }
    JSONArray hourly(long start)throws JSONException {
        JSONArray r=new JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT (t/3600000)*3600000 AS bucket,SUM(kwh),SUM(seconds),AVG(amps),MAX(amps) FROM readings WHERE t>=? GROUP BY bucket ORDER BY bucket DESC LIMIT 168",new String[]{Long.toString(start)})){
            while(c.moveToNext()){JSONObject o=new JSONObject();o.put("t",c.getLong(0));o.put("kwh",c.getDouble(1));o.put("seconds",Math.min(3600,c.getDouble(2)));o.put("avg",c.getDouble(3));o.put("peak",c.getDouble(4));r.put(o);}
        }
        JSONArray chronological=new JSONArray();for(int i=r.length()-1;i>=0;i--)chronological.put(r.get(i));return chronological;
    }
    void export(OutputStream out)throws IOException{
        try(BufferedWriter w=new BufferedWriter(new OutputStreamWriter(out,java.nio.charset.StandardCharsets.UTF_8));Cursor c=getReadableDatabase().rawQuery("SELECT t,amps,est_w,kwh,seconds FROM readings ORDER BY t",null)){
            w.write("timestamp_ms,rms_amps,estimated_watts,estimated_kwh,covered_seconds\n");
            while(c.moveToNext())w.write(String.format(Locale.US,"%d,%.4f,%.4f,%.8f,%.3f\n",c.getLong(0),c.getDouble(1),c.getDouble(2),c.getDouble(3),c.getDouble(4)));
        }
    }
}
