package com.powersense.mobile;
public final class EnergyMathTest {
    static void near(double a,double b){if(Math.abs(a-b)>1e-9)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        near(EnergyMath.seconds(1000,2000),1);near(EnergyMath.seconds(1000,6000),0);near(EnergyMath.seconds(0,1000),0);
        near(EnergyMath.estimatedWatts(2,230,.8),368);
        near(EnergyMath.increment(2,2,230,1,1),460/3600000.0);
        near(EnergyMath.increment(2,4,230,1,2),690*2/3600000.0);
        near(EnergyMath.increment(2,2,230,1,4),0);
        System.out.println("EnergyMath tests passed");
    }
}
