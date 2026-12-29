package com.powersense.mobile;
final class EnergyMath {
    private EnergyMath(){}
    static double seconds(long previous,long now){long elapsed=now-previous;return previous>0&&elapsed>0&&elapsed<=3000?elapsed/1000.0:0;}
    static double estimatedWatts(double amps,double voltage,double pf){return amps*voltage*pf;}
    static double increment(double previous,double current,double voltage,double pf,double seconds){
        if(seconds<=0||seconds>3)return 0;
        return estimatedWatts((previous+current)/2,voltage,pf)*seconds/3600000.0;
    }
}
