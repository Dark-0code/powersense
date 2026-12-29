package com.powersense.mobile;

import java.util.*;

/** Small, deterministic models fitted to the owner's real sensor history on-device. */
final class LocalModels {
    private LocalModels(){}
    static final int FEATURES=5, LAGS=3;
    static final class Forecast {
        final String method;final double nextA,minuteA,mae,baselineMae;final int n,steps;
        Forecast(String method,double next,double minute,double mae,double baselineMae,int n,int steps){
            this.method=method;nextA=next;minuteA=minute;this.mae=mae;this.baselineMae=baselineMae;this.n=n;this.steps=steps;
        }
    }
    static final class Example {
        final String label;final double[] features;
        Example(String label,double[] f){this.label=label;features=f.clone();}
    }
    static final class Classification {
        final String label,reason;final double similarity;final int matches,k;
        Classification(String label,String reason,double similarity,int matches,int k){this.label=label;this.reason=reason;this.similarity=similarity;this.matches=matches;this.k=k;}
    }
    static double mean(double[] a){double s=0;for(double x:a)s+=x;return s/a.length;}
    static double deviation(double[] a,double avg){double s=0;for(double x:a)s+=(x-avg)*(x-avg);return Math.sqrt(s/a.length);}
    static double median(double[] a){double[] copy=a.clone();Arrays.sort(copy);int m=copy.length/2;return copy.length%2==0?(copy[m-1]+copy[m])/2:copy[m];}
    static double[] features(double[] a){
        if(a.length<20)throw new IllegalArgumentException("At least 20 readings required.");
        double avg=mean(a),lo=Double.POSITIVE_INFINITY,hi=0,delta=0;
        for(int i=0;i<a.length;i++){double x=a[i];lo=Math.min(lo,x);hi=Math.max(hi,x);if(i>0)delta+=Math.abs(x-a[i-1]);}
        return new double[]{avg,deviation(a,avg),hi-lo,delta/(a.length-1),median(a)};
    }
    private static final class AR {
        final double avg,scale;final double[] coefficients;
        AR(double avg,double scale,double[] coefficients){this.avg=avg;this.scale=scale;this.coefficients=coefficients;}
        double estimate(double a,double b,double c){return avg+scale*(coefficients[0]+coefficients[1]*(a-avg)/scale+coefficients[2]*(b-avg)/scale+coefficients[3]*(c-avg)/scale);}
    }
    private static AR fit(double[] train){
        double avg=mean(train),scale=Math.max(.02,deviation(train,avg));
        double[][] lhs=new double[4][4];double[] rhs=new double[4];
        for(int i=LAGS;i<train.length;i++){
            double[] x={1,(train[i-1]-avg)/scale,(train[i-2]-avg)/scale,(train[i-3]-avg)/scale};double y=(train[i]-avg)/scale;
            for(int j=0;j<4;j++){rhs[j]+=x[j]*y;for(int k=0;k<4;k++)lhs[j][k]+=x[j]*x[k];}
        }
        for(int i=1;i<4;i++)lhs[i][i]+=.8;
        lhs[0][0]+=1e-8;
        double[] model=solve(lhs,rhs);
        return new AR(avg,scale,model);
    }
    private static double[] solve(double[][] a,double[] b){
        int n=b.length;double[][] matrix=new double[n][n+1];
        for(int i=0;i<n;i++){System.arraycopy(a[i],0,matrix[i],0,n);matrix[i][n]=b[i];}
        for(int i=0;i<n;i++){
            int pivot=i;for(int j=i+1;j<n;j++)if(Math.abs(matrix[j][i])>Math.abs(matrix[pivot][i]))pivot=j;
            double[] row=matrix[i];matrix[i]=matrix[pivot];matrix[pivot]=row;
            double scale=matrix[i][i];if(Math.abs(scale)<1e-12)throw new IllegalArgumentException("Insufficient model variation.");
            for(int j=i;j<=n;j++)matrix[i][j]/=scale;
            for(int j=0;j<n;j++)if(j!=i){double weight=matrix[j][i];for(int k=i;k<=n;k++)matrix[j][k]-=weight*matrix[i][k];}
        }
        double[] result=new double[n];for(int i=0;i<n;i++)result[i]=matrix[i][n];return result;
    }
    static Forecast forecast(double[] readings,double cadenceSeconds){
        if(readings.length<30||cadenceSeconds<=0||cadenceSeconds>3)return null;
        int n=readings.length,split=Math.max(20,(int)(n*.7));if(n-split<5)return null;
        AR model=fit(Arrays.copyOf(readings,split));double ar=0,baseline=0,max=0;
        for(double x:readings)max=Math.max(max,x);
        double ceiling=Math.min(100,Math.max(.5,max*1.5+.1));
        for(int i=split;i<n;i++){
            double prediction=clamp(model.estimate(readings[i-1],readings[i-2],readings[i-3]),ceiling);
            ar+=Math.abs(prediction-readings[i]);baseline+=Math.abs(readings[i-1]-readings[i]);
        }
        ar/=(n-split);baseline/=(n-split);
        boolean useModel=ar<baseline*.98; // don't force ML when persistence performs better
        AR full=useModel?fit(readings):null;
        double a=readings[n-1],b=readings[n-2],c=readings[n-3];
        int steps=Math.min(180,Math.max(1,(int)Math.round(60/cadenceSeconds)));
        double next=0,sum=0;for(int i=0;i<steps;i++){
            double p=useModel?clamp(full.estimate(a,b,c),ceiling):a;
            if(i==0)next=p;sum+=p;c=b;b=a;a=p;
        }
        return new Forecast(useModel?"Ridge autoregression (AR-3)":"Persistence baseline (AR-3 validation compared)",next,sum/steps,useModel?ar:baseline,baseline,n,steps);
    }
    private static double clamp(double x,double max){return Math.max(0,Math.min(max,x));}
    static Classification classify(double[] readings,List<Example> examples){
        if(readings.length<20)return new Classification(null,"Collect at least 20 live samples.",0,0,0);
        double[] input=features(readings);
        if(input[0]<.05)return new Classification(null,"Current is near the sensor's idle level.",0,0,0);
        Map<String,Integer> counts=new HashMap<>();for(Example e:examples)counts.merge(e.label,1,Integer::sum);
        List<Example> eligible=new ArrayList<>();for(Example e:examples)if(counts.get(e.label)>=2)eligible.add(e);
        long distinct=counts.values().stream().filter(x->x>=2).count();
        if(distinct<2)return new Classification(null,"Train at least two separate windows for each of two appliances.",0,0,0);
        double[] scales=new double[FEATURES];
        for(int j=0;j<FEATURES;j++){
            double[] values=new double[eligible.size()];for(int i=0;i<values.length;i++)values[i]=eligible.get(i).features[j];
            // floor relative to current to avoid magnifying tiny ADC noise and constant features
            double floor=j==0||j==4?.10:.08;scales[j]=Math.max(floor,deviation(values,mean(values)));
        }
        List<double[]> distances=new ArrayList<>();
        for(int i=0;i<eligible.size();i++){
            double sum=0;for(int j=0;j<FEATURES;j++){double diff=(input[j]-eligible.get(i).features[j])/scales[j];sum+=diff*diff;}
            distances.add(new double[]{Math.sqrt(sum/FEATURES),i});
        }
        distances.sort(Comparator.comparingDouble(x->x[0]));
        int k=Math.min(3,distances.size());Map<String,Double> score=new HashMap<>();Map<String,Integer> votes=new HashMap<>();double total=0;
        for(int i=0;i<k;i++){double[] d=distances.get(i);String label=eligible.get((int)d[1]).label;double weight=1/(.15+d[0]);score.merge(label,weight,Double::sum);votes.merge(label,1,Integer::sum);total+=weight;}
        String winner=score.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
        double share=score.get(winner)/total;double nearest=distances.get(0)[0];
        if(nearest>1.5||share<.62||votes.get(winner)<2)return new Classification(null,"Unknown or ambiguous load; no reliable trained match.",share,votes.get(winner),k);
        return new Classification(winner,"Possible trained match, not a verified appliance identity.",share,votes.get(winner),k);
    }
}
