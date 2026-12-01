package local.k98;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Reproduce a display stall using the real two-peer protocol, without a radio or ROM. */
public final class DuelPacingTest {
    static final int FRAMES=360,STALL=90;
    static void scenario(boolean asynchronous,boolean stallHost)throws Exception{
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),latest=new CountDownLatch(1);
        AtomicBoolean blocked=new AtomicBoolean();AtomicReference<Throwable> renderFailure=new AtomicReference<>();
        FramePresenter.Renderer renderer=f->{
            if(f.number>=STALL&&blocked.compareAndSet(false,true)){entered.countDown();FramePresenterTest.hold(release);}
            if(f.pixels[0]!=f.number)throw new IllegalStateException("torn pixels");
            if(f.number==FRAMES-1)latest.countDown();
        };
        FramePresenter presenter=asynchronous?new FramePresenter(renderer,renderFailure::set):null;
        Thread video=presenter==null?null:FramePresenterTest.start(presenter);
        AtomicInteger[] count={new AtomicInteger(),new AtomicInteger()};
        ExecutorService games=Executors.newFixedThreadPool(2);
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress());
            Socket a=new Socket(server.getInetAddress(),server.getLocalPort());Socket b=server.accept()){
            a.setTcpNoDelay(true);b.setTcpNoDelay(true);
            DuelLinkTest.Peer host=new DuelLinkTest.Peer(),guest=new DuelLinkTest.Peer();
            try(DuelLink left=new DuelLink(a.getInputStream(),a.getOutputStream(),a,true,false,host);
                DuelLink right=new DuelLink(b.getInputStream(),b.getOutputStream(),b,false,false,guest)){
                DuelLinkTest.reader(left);DuelLinkTest.reader(right);DuelLinkTest.until(()->host.lobbies>0&&guest.lobbies>0);
                left.start();DuelLinkTest.until(()->right.round!=null);
                Future<?>[] futures=new Future<?>[2];
                for(int side=0;side<2;side++){
                    final int peer=side;final DuelRound round=side==0?left.round:right.round;
                    futures[side]=games.submit(()->{
                        for(int f=0;f<FRAMES;f++){
                            int keys=round.exchange(f,peer==0?f%17:(f+1)%13),inputFrame=f-round.delay;
                            int expected=inputFrame<0?0:inputFrame%17|(((inputFrame+1)%13)<<16);
                            if(keys!=expected)throw new AssertionError("input loss/reorder at "+f);
                            if((peer==0)==stallHost){
                                if(presenter!=null){
                                    presenter.offer(new int[]{f},1,1,keys,0,0,f,0);
                                    if(f==STALL)FramePresenterTest.await(entered);
                                }else{FramePresenter.Frame frame=new FramePresenter.Frame();frame.number=f;frame.pixels=new int[]{f};renderer.draw(frame);}
                            }
                            count[peer].incrementAndGet();
                        }return null;
                    });
                }
                FramePresenterTest.await(entered);
                if(asynchronous){
                    futures[0].get(3,TimeUnit.SECONDS);futures[1].get(3,TimeUnit.SECONDS);
                    if(count[0].get()!=FRAMES||count[1].get()!=FRAMES)throw new AssertionError("display blocked input");
                }else{
                    try{futures[stallHost?1:0].get(150,TimeUnit.MILLISECONDS);throw new AssertionError("legacy stall was not reproduced");}
                    catch(TimeoutException expected){}
                    if(count[0].get()>STALL+left.round.delay+1||count[1].get()>STALL+right.round.delay+1)
                        throw new AssertionError("legacy peer advanced beyond input window");
                }
                System.out.println("PASS "+(asynchronous?"fixed":"legacy")+" stalled="+(stallHost?"host":"guest")
                        +" framesWhileDisplayBlocked="+count[0]+","+count[1]);
                release.countDown();futures[0].get(3,TimeUnit.SECONDS);futures[1].get(3,TimeUnit.SECONDS);FramePresenterTest.await(latest);
                if(renderFailure.get()!=null)throw new AssertionError(renderFailure.get());
                right.returnToRoom();DuelLinkTest.until(()->left.round==null);
            }
        }finally{release.countDown();games.shutdownNow();if(presenter!=null){presenter.close();FramePresenterTest.stopped(video);}}
    }
    public static void main(String[] args)throws Exception{
        for(boolean host:new boolean[]{true,false}){scenario(false,host);scenario(true,host);}
        System.out.println("PASS two-peer stall isolation, input equality, recovery and return to room; 4 scenarios / 2880 peer-frames");
    }
}
