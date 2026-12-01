package local.k98;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class FramePresenterTest {
    static void await(CountDownLatch latch)throws Exception{if(!latch.await(3,TimeUnit.SECONDS))throw new AssertionError("timeout");}
    static void hold(CountDownLatch latch){try{await(latch);}catch(Exception e){throw new RuntimeException(e);}}
    static Thread start(FramePresenter presenter){Thread t=new Thread(presenter);t.setDaemon(true);t.start();return t;}
    static void stopped(Thread t)throws Exception{t.join(3000);if(t.isAlive())throw new AssertionError("presenter leaked");}
    static void offer(FramePresenter p,int number){p.offer(new int[]{number,number+1},2,1,number,.25f,-.5f,number,number+10);}
    public static void main(String[] args)throws Exception{
        CountDownLatch drawing=new CountDownLatch(1),release=new CountDownLatch(1),latest=new CountDownLatch(1);
        List<Integer> seen=Collections.synchronizedList(new ArrayList<>());AtomicReference<Throwable> failure=new AtomicReference<>();
        FramePresenter p=new FramePresenter(f->{
            int number=f.number;
            if(number==0){drawing.countDown();hold(release);}
            if(f.pixels[0]!=number||f.pixels[1]!=number+1||f.keys!=number||f.pollId!=number+10||f.x!=.25f||f.y!=-.5f)
                throw new IllegalStateException("frame was overwritten while drawing");
            seen.add(number);if(number==5000)latest.countDown();
        },failure::set);
        Thread worker=start(p);ExecutorService producer=Executors.newSingleThreadExecutor();
        try{
            offer(p,0);await(drawing);
            producer.submit(()->{for(int i=1;i<=5000;i++)offer(p,i);}).get(3,TimeUnit.SECONDS);
            if(!seen.isEmpty())throw new AssertionError("renderer should still be blocked");
            release.countDown();await(latest);p.close();stopped(worker);
            if(!seen.equals(Arrays.asList(0,5000))||failure.get()!=null)throw new AssertionError("unbounded/stale/torn pictures: "+seen,failure.get());
        }finally{release.countDown();p.close();producer.shutdownNow();stopped(worker);}
        System.out.println("PASS stalled renderer: 5000 offers never block producer; only latest intact picture follows");

        CountDownLatch first=new CountDownLatch(1),finish=new CountDownLatch(1),fresh=new CountDownLatch(1);
        seen.clear();FramePresenter resumed=new FramePresenter(f->{if(f.number==0){first.countDown();hold(finish);}seen.add(f.number);if(f.number==2)fresh.countDown();},failure::set);
        worker=start(resumed);
        try{offer(resumed,0);await(first);offer(resumed,1);resumed.clear();offer(resumed,2);finish.countDown();await(fresh);}
        finally{finish.countDown();resumed.close();stopped(worker);}
        if(!seen.equals(Arrays.asList(0,2)))throw new AssertionError("background left stale frame queued");
        System.out.println("PASS pause clears queued picture, resume displays fresh picture");
        for(int i=0;i<30;i++){
            FramePresenter idle=new FramePresenter(f->{throw new IllegalStateException("closed presenter rendered");},failure::set);
            Thread idleWorker=start(idle);idle.close();offer(idle,1);stopped(idleWorker);
        }
        if(failure.get()!=null)throw new AssertionError(failure.get());
        System.out.println("PASS 30 shutdown/restart cycles leave no presenter thread running");
        CountDownLatch failed=new CountDownLatch(1);AtomicInteger errors=new AtomicInteger();
        FramePresenter broken=new FramePresenter(f->{throw new IllegalStateException("surface lost");},e->{errors.incrementAndGet();failed.countDown();});
        worker=start(broken);offer(broken,1);await(failed);stopped(worker);offer(broken,2);
        if(errors.get()!=1)throw new AssertionError("render failure not closed");
        System.out.println("PASS render failure stops worker and is reported once");
    }
}
