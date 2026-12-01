package local.k98;

import android.media.AudioTrack;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAudioTrack;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** Execute the real GameScreen loop; only the native core and audio device are simulated. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w800dp-h360dp-land-mdpi",
        shadows={GamePacingTest.Core.class,GamePacingTest.Files.class,GamePacingTest.Audio.class})
public class GamePacingTest {
    static final AtomicInteger frames=new AtomicInteger(),writes=new AtomicInteger(),plays=new AtomicInteger(),blocking=new AtomicInteger();
    static volatile int limit;
    static volatile GameScreen current;
    static volatile CountDownLatch closed;
    static final AtomicReference<Throwable> failure=new AtomicReference<>();
    @Implements(value=Bridge.class,isInAndroidSdk=false)
    public static class Core {
        @Implementation protected static void __staticInitializer__(){}
        @Implementation protected static int openMode(String a,String b,String c,String d){return 0;}
        @Implementation protected static int stateSize(){return 64;}
        @Implementation protected static boolean state(byte[] bytes,boolean writing){return true;}
        @Implementation protected static double fps(){return 60;}
        @Implementation protected static int rate(){return 48000;}
        @Implementation protected static int frame(int keys,int[] rgb,short[] pcm,int[] geometry){
            int f=frames.incrementAndGet();geometry[0]=304;geometry[1]=224;rgb[0]=f;
            if(f>=limit)current.shutdown();return 800;
        }
        @Implementation protected static void close(){closed.countDown();}
    }
    @Implements(value=ModeFiles.class,isInAndroidSdk=false)
    public static class Files {@Implementation protected static File prepare(File root,NeoMode mode){return root;}}
    @Implements(AudioTrack.class)
    public static class Audio extends ShadowAudioTrack {
        @Implementation protected void play(){plays.incrementAndGet();}
        @Implementation protected int write(short[] data,int offset,int size,int mode){
            if(mode!=AudioTrack.WRITE_NON_BLOCKING){blocking.incrementAndGet();return -1;}
            int call=writes.incrementAndGet();return call%2==0?0:size/2;
        }
    }
    @Before public void reset(){frames.set(0);writes.set(0);plays.set(0);blocking.set(0);failure.set(null);closed=new CountDownLatch(1);limit=61;}
    private GameScreen start(Main main)throws Exception{
        ReflectionHelpers.callInstanceMethod(main,"releaseLoading");
        DuelRound[] r=new DuelRound[1];
        r[0]=new DuelRound(1,false,true,false,new DuelRound.Wire(){
            public void input(int round,int frame,int mask)throws IOException{r[0].receive(frame,0);}
            public void snapshot(int round,byte[] data){}
        });
        r[0].receiveState(DuelRound.pack(new byte[64]));
        current=new GameScreen(main,main.getFilesDir(),NeoMode.AES_EUR,DisplayOptions.DEFAULT,r[0]);
        ReflectionHelpers.setField(main,"game",current);
        current.layout(0,0,800,360);ReflectionHelpers.setField(current,"surface",true);current.active(true);
        return current;
    }
    private static void reach(int count)throws Exception{
        long end=System.nanoTime()+4_000_000_000L;
        while(frames.get()<count&&System.nanoTime()<end)Thread.sleep(5);
        assertTrue("game loop reached frame "+count,frames.get()>=count);
    }
    @Test public void fullAndPartialAudioBuffersDoNotRetryOrStopTheLinkedGameLoop()throws Exception{
        try(ActivityController<Main> activity=Robolectric.buildActivity(Main.class).setup()){
            GameScreen game=start(activity.get());
            try{
                assertTrue("core completed while every audio write was short or zero",closed.await(5,TimeUnit.SECONDS));
                assertEquals(61,frames.get());assertEquals(0,blocking.get());
                assertTrue(writes.get()>=50);assertTrue("no spinning on full audio buffer",writes.get()<=61);
                assertEquals("full buffer does not destroy audio output",1,plays.get());
            }finally{game.shutdown();}
        }
    }
    @Test public void briefBackgroundAndResumeRecreateAudioAndContinueTheSameRound()throws Exception{
        limit=10000;
        try(ActivityController<Main> activity=Robolectric.buildActivity(Main.class).setup()){
            Main main=activity.get();GameScreen game=start(main);
            try{
                reach(8);main.onPause();Thread.sleep(60);int paused=frames.get();Thread.sleep(80);
                assertEquals("no game frames while inactive",paused,frames.get());
                main.onResume();reach(paused+12);
                assertEquals(0,blocking.get());assertEquals("audio recreated after suspension",2,plays.get());
            }finally{game.shutdown();assertTrue(closed.await(3,TimeUnit.SECONDS));}
        }
    }
}
