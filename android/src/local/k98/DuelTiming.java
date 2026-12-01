package local.k98;

import java.util.Arrays;

/** A round keeps one input delay; only a new round may choose a different value. */
final class DuelTiming {
    final int delay,samples;
    final long rttNs,jitterNs;
    private DuelTiming(int delay,int samples,long rttNs,long jitterNs){
        this.delay=delay;this.samples=samples;this.rttNs=rttNs;this.jitterNs=jitterNs;
    }
    static DuelTiming measure(long[] values){
        if(values.length<12)return new DuelTiming(4,values.length,0,0);
        long[] sorted=values.clone();Arrays.sort(sorted);
        long low=sorted[(sorted.length-1)/10],high=sorted[(sorted.length-1)*9/10];
        long jitter=Math.max(0,high-low);
        // RTT/2 estimates propagation; the margin also covers asymmetry and scheduling variation.
        long budget=high/2+Math.max(8_000_000L,jitter/2);
        int delay=(int)Math.max(2,Math.min(4,(budget+16_666_666L)/16_666_667L));
        return new DuelTiming(delay,values.length,high,jitter);
    }
}
