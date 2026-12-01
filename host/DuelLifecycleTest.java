package local.k98;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Preserve the exact input sequence across readiness races and repeated suspensions. */
public final class DuelLifecycleTest {
    static final class Pair implements AutoCloseable {
        final DuelRound[] round=new DuelRound[2];
        final List<Integer>[] sent=new List[]{Collections.synchronizedList(new ArrayList<>()),Collections.synchronizedList(new ArrayList<>())};
        final ExecutorService work=Executors.newFixedThreadPool(2);
        Pair(int delay){
            for(int side=0;side<2;side++){
                final int p=side;
                round[p]=new DuelRound(1,false,p==0,p==0,new DuelRound.Wire(){
                    public boolean lifecycle(){return true;}
                    public void input(int id,int frame,int mask)throws IOException{sent[p].add(mask);round[1-p].receive(frame,mask);}
                    public void snapshot(int id,byte[] bytes){}
                    public void control(int id,int action,int epoch,int echo,int frame){
                        try{round[1-p].control(action,epoch,echo,frame);}catch(IOException e){throw new RuntimeException(e);}
                    }
                },delay,10_000_000L);
                round[p].enableLifecycle();
            }
        }
        void ready()throws Exception{
            round[0].active(true);round[1].active(true);
            Future<Long> a=work.submit(()->round[0].prepareAndAwait()),b=work.submit(()->round[1].prepareAndAwait());
            a.get(2,TimeUnit.SECONDS);b.get(2,TimeUnit.SECONDS);
        }
        void frame(int f)throws Exception{
            Future<Integer> a=work.submit(()->round[0].exchange(f,mask(0,f)));
            Future<Integer> b=work.submit(()->round[1].exchange(f,mask(1,f)));
            int expected=f<round[0].delay?0:mask(0,f-round[0].delay)|(mask(1,f-round[0].delay)<<16);
            if(a.get(2,TimeUnit.SECONDS)!=expected||b.get(2,TimeUnit.SECONDS)!=expected)throw new AssertionError("input changed: "+f);
            round[0].advanced(f+1);round[1].advanced(f+1);
        }
        public void close(){round[0].end();round[1].end();work.shutdownNow();}
    }
    static int mask(int side,int f){
        // Both double quarter-circle directions plus A+B+C (MAX).
        int[] directions=side==0?new int[]{32,160,128,32,160,128,259,0}:new int[]{32,96,64,32,96,64,259,0};
        return directions[f%directions.length];
    }
    static void suspended(Future<?> future)throws Exception{
        try{future.get(2,TimeUnit.SECONDS);throw new AssertionError("did not suspend");}
        catch(ExecutionException ex){if(!(ex.getCause() instanceof DuelRound.Suspended))throw ex;}
    }
    static void repeated(int delay)throws Exception{
        try(Pair p=new Pair(delay)){
            p.ready();
            for(int f=0;f<240;f++){
                if(f%12==0){
                    int side=(f/12)%2;p.round[side].active(false);
                    Future<Long> waiting=p.work.submit(()->p.round[1-side].prepareAndAwait());
                    Thread.sleep(3);if(waiting.isDone())throw new AssertionError("peer ran while paused");
                    p.round[side].active(true);p.round[side].prepareAndAwait();waiting.get(2,TimeUnit.SECONDS);
                }
                if(f%25==0){
                    p.round[0].active(false);p.round[1].active(false);
                    p.round[0].control(DuelRound.ACK,0,0,0);p.round[1].control(DuelRound.READY,0,0,0);
                    p.ready();
                }
                p.frame(f);
            }
            for(int side=0;side<2;side++){
                if(p.sent[side].size()!=240)throw new AssertionError("duplicate/missing sends");
                for(int f=0;f<240;f++)if(p.sent[side].get(f)!=mask(side,f))throw new AssertionError("touch order");
            }
        }
        System.out.println("PASS delay="+delay+" repeated/both-peer pause, stale control rejection, 480 exact combo/MAX frames");
    }
    static void pendingFrame()throws Exception{
        try(Pair p=new Pair(2)){
            p.ready();
            for(int f=0;f<2;f++){p.round[0].exchange(f,mask(0,f));p.round[0].advanced(f+1);}
            Future<Integer> pending=p.work.submit(()->p.round[0].exchange(2,mask(0,2)));
            DuelLinkTest.until(()->p.sent[0].size()==3);
            p.round[0].active(false);suspended(pending);p.ready();
            // A retry may pass a newer UI value; the already-sent input must never be rewritten.
            Future<Integer> retry=p.work.submit(()->p.round[0].exchange(2,999));
            for(int f=0;f<3;f++){
                int result=p.round[1].exchange(f,mask(1,f));
                int expected=f<2?0:mask(0,0)|(mask(1,0)<<16);
                if(result!=expected)throw new AssertionError("guest sequence after retry");
                p.round[1].advanced(f+1);
            }
            if(retry.get(2,TimeUnit.SECONDS)!=(mask(0,0)|(mask(1,0)<<16)))throw new AssertionError("host retry");
            p.round[0].advanced(3);
            for(int f=3;f<30;f++)p.frame(f);
            if(p.sent[0].size()!=30||p.sent[0].get(2)!=mask(0,2))throw new AssertionError("pending input resent/replaced");
        }
        System.out.println("PASS suspend inside input wait retains original mask, no duplicate packet or skipped frame");
    }
    static void timing(){
        for(long[] values:new long[][]{fill(10),fill(56),fill(110),new long[]{1,2}}){
            int expected=values.length<12?4:values[0]==10_000_000L?2:values[0]==56_000_000L?3:4;
            if(DuelTiming.measure(values).delay!=expected)throw new AssertionError("delay selection");
        }
        long[] varying=fill(10);for(int i=0;i<10;i++)varying[i]=100_000_000L;
        if(DuelTiming.measure(varying).delay!=4)throw new AssertionError("jitter selection");
        System.out.println("PASS measured stable/moderate/slow/jitter/insufficient probes select bounded 2/3/4 frames");
    }
    static long[] fill(long ms){long[] a=new long[28];Arrays.fill(a,ms*1_000_000L);return a;}
    public static void main(String[] args)throws Exception{
        timing();for(int delay=2;delay<=4;delay++)repeated(delay);pendingFrame();
        try(Pair p=new Pair(2)){
            p.ready();p.round[0].active(false);
            Future<Long> blocked=p.work.submit(()->p.round[1].prepareAndAwait());p.round[1].end();
            try{blocked.get(2,TimeUnit.SECONDS);throw new AssertionError("closed wait returned");}
            catch(ExecutionException expected){if(!(expected.getCause() instanceof IOException))throw expected;}
        }
        System.out.println("PASS close wakes paused peer without leaking a waiting game thread");
    }
}
