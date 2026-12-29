package com.powersense.mobile;
import java.util.*;
public final class LocalModelsTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static double[] samples(double base,double amplitude){double[] a=new double[80];for(int i=0;i<a.length;i++)a[i]=base+amplitude*Math.sin(i*.27);return a;}
    public static void main(String[] args){
        double[] wave=samples(2,.5);
        LocalModels.Forecast a=LocalModels.forecast(wave,1);
        check(a!=null&&a.mae<=a.baselineMae+1e-8&&Double.isFinite(a.minuteA));
        check(a.method.startsWith("Ridge"));System.out.println(a.method+" MAE "+a.mae+" vs "+a.baselineMae);
        LocalModels.Forecast flat=LocalModels.forecast(samples(2,0),1);check(flat!=null&&flat.method.startsWith("Persistence")&&Math.abs(flat.nextA-2)<1e-8);
        check(LocalModels.forecast(new double[10],1)==null);
        List<LocalModels.Example> examples=new ArrayList<>();
        for(double b:new double[]{.4,.42,.44})examples.add(new LocalModels.Example("fan",LocalModels.features(samples(b,.03))));
        for(double b:new double[]{2,2.05,1.97})examples.add(new LocalModels.Example("heater",LocalModels.features(samples(b,.02))));
        LocalModels.Classification result=LocalModels.classify(samples(.41,.025),examples);
        check("fan".equals(result.label));
        check(LocalModels.classify(samples(15,.03),examples).label==null);
        check(LocalModels.classify(samples(.4,.03),examples.subList(0,3)).label==null);
        System.out.println("LocalModels tests passed");
    }
}
