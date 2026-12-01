package io.taghaven.protect;
final class Commitment {
    static long remaining(long duration,long elapsedDeadline,int storedBoot,int boot,long now){
        if(duration<=0)return 0;
        return storedBoot==boot?Math.min(duration,Math.max(0,elapsedDeadline-now)):duration;
    }
    static int cell(long ms){long m=Math.max(ms,0)/60000;return m==0?0:m<60?1:m<180?2:m<300?3:4;}
}
