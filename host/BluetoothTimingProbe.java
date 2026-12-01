package local.k98;

import android.app.AlertDialog;
import android.media.AudioTrack;
import android.os.Looper;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.LockSupport;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

/** One actual GameScreen per JVM, connected to another JVM through the actual DuelLink protocol.
 * Only the native core/audio hardware and propagation delay are simulated.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w800dp-h360dp-land-mdpi",
        shadows={BluetoothTimingProbe.Core.class,BluetoothTimingProbe.Files.class,BluetoothTimingProbe.Audio.class})
public class BluetoothTimingProbe {
    static final int LIMIT=360;
    static volatile int BUFFER=2;
    static final String[] CASES={"baseline","steady_medium","steady_slow","probed_jitter","menu_only",
        "pause_only","both_pause","audio_resume","radio_jitter","latency_change","core_slow","home_rematch"};
    static volatile Session session;
    static final class Session {
        final String name; final int side;
        final AtomicInteger frames=new AtomicInteger(),plays=new AtomicInteger();
        final CountDownLatch closed=new CountDownLatch(1);
        final List<String> core=Collections.synchronizedList(new ArrayList<>());
        final List<String> sent=Collections.synchronizedList(new ArrayList<>());
        final List<String> delivered=Collections.synchronizedList(new ArrayList<>());
        final List<String> events=Collections.synchronizedList(new ArrayList<>());
        volatile GameScreen game; volatile boolean running; int frameLimit=LIMIT;
        Session(String name,int side){this.name=name;this.side=side;}
        void event(String name){events.add(name+","+frames.get()+","+System.nanoTime());}
    }
    static void delay(long nanos) {
        long until=System.nanoTime()+nanos,left;
        while((left=until-System.nanoTime())>0&&!Thread.currentThread().isInterrupted())LockSupport.parkNanos(left);
    }
    static int mask(int side,int f){
        int[] seq=side==0?new int[]{32,160,128,32,160,128,259,0}:new int[]{32,96,64,32,96,64,259,0};
        return seq[f%seq.length];
    }
    static void work(long nanos){
        long until=System.nanoTime()+nanos;
        while(System.nanoTime()<until)Thread.onSpinWait();
    }
    @Implements(value=Bridge.class,isInAndroidSdk=false)
    public static class Core {
        @Implementation protected static void __staticInitializer__(){}
        @Implementation protected static int openMode(String a,String b,String c,String d){return 0;}
        @Implementation protected static int stateSize(){return 64;}
        @Implementation protected static boolean state(byte[] bytes,boolean writing){
            if(!writing)session.running=true;return true;
        }
        @Implementation protected static double fps(){return 60;}
        @Implementation protected static int rate(){return 48000;}
        @Implementation protected static int frame(int keys,int[] rgb,short[] pcm,int[] geometry){
            Session s=session;
            geometry[0]=304;geometry[1]=224;
            if(!s.running)return 800;
            int f=s.frames.getAndIncrement();
            long start=System.nanoTime(),cost=1_000_000L;
            if(s.side==0&&s.name.equals("core_once")&&f==90){cost=120_000_000L;s.event("core_stall");}
            if(s.side==0&&s.name.equals("core_slow")&&f>=90)cost=22_000_000L;
            work(cost);rgb[0]=f;
            s.core.add(f+","+keys+","+start+","+System.nanoTime());
            ReflectionHelpers.setField(s.game,"physical",mask(s.side,f+1));
            if(f+1>=s.frameLimit)s.game.shutdown();
            return 800;
        }
        @Implementation protected static void close(){session.closed.countDown();}
    }
    @Implements(value=ModeFiles.class,isInAndroidSdk=false)
    public static class Files {
        @Implementation protected static File prepare(File root,NeoMode mode){return root;}
    }
    @Implements(AudioTrack.class)
    public static class Audio extends ShadowAudioTrack {
        @Implementation protected void play(){
            Session s=session;int n=s.plays.incrementAndGet();
            if(s.side==0&&s.name.equals("audio_resume")&&n>1){
                s.event("audio_rebuild_start");delay(180_000_000L);s.event("audio_rebuild_end");
            }
        }
        @Implementation protected int write(short[] data,int offset,int size,int mode){
            assertEquals(AudioTrack.WRITE_NON_BLOCKING,mode);return size;
        }
    }
    static final class Packet {
        final byte[] bytes;final long due,queued;final int frame;
        Packet(byte[] bytes,long due,long queued,int frame){this.bytes=bytes;this.due=due;this.queued=queued;this.frame=frame;}
    }
    /** Delivery is pipelined: constant latency is NOT a per-packet bandwidth limit. */
    static final class DelayedOutput extends OutputStream {
        final BlockingQueue<Packet> queue=new LinkedBlockingQueue<>();
        final OutputStream wire;volatile Session s;final Thread worker;
        final AtomicReference<Throwable> error=new AtomicReference<>();
        volatile boolean closed;long previousDue;
        DelayedOutput(OutputStream wire,Session s){
            this.wire=wire;this.s=s;
            worker=new Thread(()->{
                try{
                    while(!closed){
                        Packet p=queue.take();delay(Math.max(0,p.due-System.nanoTime()));
                        if(closed)break;wire.write(p.bytes);wire.flush();
                        if(p.frame>=0)s.delivered.add(p.frame+","+p.queued+","+p.due+","+System.nanoTime());
                    }
                }catch(Throwable e){if(!closed)error.set(e);}
            },"simulated-radio");
            worker.setDaemon(true);worker.start();
        }
        @Override public void write(int value)throws IOException{write(new byte[]{(byte)value},0,1);}
        @Override public synchronized void write(byte[] data,int offset,int length)throws IOException{
            if(closed)throw new IOException("closed");
            byte[] bytes=Arrays.copyOfRange(data,offset,offset+length);long now=System.nanoTime(),latency=8_000_000L;
            int frame=-1,keys=0;
            if(s.name.equals("steady_medium"))latency=35_000_000L;
            if(s.name.equals("steady_slow"))latency=60_000_000L;
            if(s.name.equals("probed_jitter")&&length==17&&(bytes[0]==8||bytes[0]==9)){
                DataInputStream probe=new DataInputStream(new ByteArrayInputStream(bytes));
                probe.readByte();probe.readInt();if(probe.readInt()%8==0)latency+=80_000_000L;
            }
            if(length==11&&bytes[0]==2){
                DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes));
                in.readByte();in.readInt();frame=in.readInt();keys=in.readUnsignedShort();
                if(s.name.equals("radio_spike")&&s.side==0&&frame==90+BUFFER)latency+=120_000_000L;
                if((s.name.equals("radio_jitter")||s.name.equals("probed_jitter"))&&s.side==0&&frame>=90+BUFFER&&(frame-90-BUFFER)%45==0)latency+=80_000_000L;
                if(s.name.equals("latency_change")&&frame>=90+BUFFER)latency=60_000_000L;
            }
            long due=Math.max(previousDue,now+latency);previousDue=due;
            if(frame>=0)s.sent.add(frame+","+keys+","+now+","+due);
            queue.add(new Packet(bytes,due,now,frame));
        }
        @Override public void close()throws IOException{
            closed=true;worker.interrupt();
            try{worker.join(2000);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
        }
    }
    static final class Peer implements DuelLink.Events {
        volatile int lobbies;volatile String failure;
        public void lobby(){lobbies++;}
        public void playing(DuelRound r){}
        public void closed(String reason){failure=reason;}
    }
    static void until(java.util.function.BooleanSupplier condition,String label)throws Exception{
        long end=System.nanoTime()+20_000_000_000L;
        while(!condition.getAsBoolean()){
            if(System.nanoTime()>end)throw new AssertionError("timeout: "+label);
            Thread.sleep(2);
        }
    }
    static Socket connect(int side,int port)throws Exception{
        if(side==0){
            try(ServerSocket server=new ServerSocket()){
                server.setReuseAddress(true);server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(),port));
                server.setSoTimeout(30000);return server.accept();
            }
        }
        long end=System.nanoTime()+30_000_000_000L;
        while(true){
            try{return new Socket(InetAddress.getLoopbackAddress(),port);}
            catch(ConnectException e){if(System.nanoTime()>end)throw e;Thread.sleep(50);}
        }
    }
    static void barrier(Path output,String name,int side)throws Exception{
        java.nio.file.Files.writeString(output.resolve(name+"-"+side+".finished"),"done");
        until(()->java.nio.file.Files.exists(output.resolve(name+"-"+(1-side)+".finished")),"peer "+name);
    }
    void runCase(String name,int side,int port,Path output)throws Exception{
        Session first=new Session(name,side);session=first;
        System.out.println("START "+side+" "+name);
        try(ActivityController<Main> activity=Robolectric.buildActivity(Main.class).setup();
            Socket socket=connect(side,port);
            DelayedOutput wire=new DelayedOutput(socket.getOutputStream(),first)){
            socket.setTcpNoDelay(true);Main main=activity.get();
            ReflectionHelpers.callInstanceMethod(main,"releaseLoading");
            Peer peer=new Peer();
            try(DuelLink link=new DuelLink(socket.getInputStream(),wire,socket,side==0,false,peer)){
                Thread reader=new Thread(()->{try{link.run();}catch(IOException e){link.fail(e.getMessage());}},"peer-reader");
                reader.setDaemon(true);reader.start();
                until(()->peer.lobbies>0,"handshake");
                Object room=ReflectionHelpers.getField(main,"bluetooth");ReflectionHelpers.setField(room,"link",link);
                for(int iteration=0;iteration<(name.equals("home_rematch")?2:1);iteration++){
                    final boolean warmup=name.equals("home_rematch")&&iteration==0;
                    final Session s=iteration==0?first:new Session(name,side);
                    session=s;wire.s=s;if(warmup)s.frameLimit=10000;
                    String label=name+(warmup?"-warmup":"");
                    if(side==0)link.start();
                    until(()->link.round!=null,"round");
                    try{BUFFER=ReflectionHelpers.<Integer>getField(link.round,"delay");}
                    catch(RuntimeException oldVersion){BUFFER=2;}
                    java.nio.file.Files.writeString(output.resolve(label+"-"+side+"-delay.txt"),Integer.toString(BUFFER));
                    s.event("selected_delay_"+BUFFER);
                    GameScreen game=new GameScreen(main,main.getFilesDir(),NeoMode.AES_EUR,DisplayOptions.DEFAULT,link.round);
                    s.game=game;ReflectionHelpers.setField(main,"game",game);
                    game.layout(0,0,800,360);
                    ReflectionHelpers.setField(game,"surface",true);ReflectionHelpers.setField(game,"physical",mask(side,0));
                    game.active(true);
                    try{
                        if(warmup){
                            if(side==0){
                                until(()->s.frames.get()>=90,"home frame");
                                s.event("home_pause");main.onPause();main.onStop();s.event("home_stop");
                            }
                            until(()->link.round==null,"returned to lobby");
                            // Equivalent to BluetoothRoom's lobby UI callback; run the real shutdown.
                            main.stopDuel();assertTrue(s.closed.await(3,TimeUnit.SECONDS));
                            barrier(output,label,side);Thread.sleep(100);
                            if(side==0){ReflectionHelpers.callInstanceMethod(main,"onStart");main.onResume();s.event("home_resume");}
                            ReflectionHelpers.callInstanceMethod(main,"releaseLoading");
                        }else{
                            if(side==0&&name.equals("menu_only")){
                                for(int target:new int[]{90,120,150}){
                                    until(()->s.frames.get()>=target,"menu frame");s.event("menu_open");
                                    ReflectionHelpers.callInstanceMethod(main,"openSettings");
                                    AlertDialog menu=ShadowAlertDialog.getLatestAlertDialog();assertTrue(menu.isShowing());
                                    Thread.sleep(80);menu.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                                    Shadows.shadowOf(Looper.getMainLooper()).idle();s.event("menu_close");
                                }
                            }
                            if((side==0&&(name.equals("pause_only")||name.equals("audio_resume")))||name.equals("both_pause")){
                                until(()->s.frames.get()>=90,"pause frame");s.event("pause");main.onPause();
                                Thread.sleep((name.equals("pause_only")||name.equals("both_pause"))?150:50);
                                s.event("resume");main.onResume();
                            }
                            assertTrue("game loop completed "+name,s.closed.await(25,TimeUnit.SECONDS));
                            assertEquals(LIMIT,s.core.size());assertNull(wire.error.get());
                            barrier(output,label,side);
                        }
                    }finally{
                        game.shutdown();assertTrue(s.closed.await(3,TimeUnit.SECONDS));
                        ReflectionHelpers.setField(main,"game",null);
                        write(output.resolve(label+"-"+side+"-core.csv"),"frame,keys,startNs,endNs",s.core);
                        write(output.resolve(label+"-"+side+"-sent.csv"),"frame,keys,queuedNs,dueNs",s.sent);
                        write(output.resolve(label+"-"+side+"-delivered.csv"),"frame,queuedNs,dueNs,deliveredNs",s.delivered);
                        write(output.resolve(label+"-"+side+"-events.csv"),"event,frame,timeNs",s.events);
                    }
                    System.out.println("DONE "+side+" "+label+" frames="+s.core.size()+" audioStarts="+s.plays);
                }
                ReflectionHelpers.setField(room,"link",null);
            }
        }
    }
    static void write(Path path,String header,List<String> rows)throws IOException{
        ArrayList<String> out=new ArrayList<>();out.add(header);out.addAll(rows);
        java.nio.file.Files.write(path,out,StandardCharsets.UTF_8);
    }
    @Test public void runScenarios()throws Exception{
        int side=Integer.parseInt(System.getProperty("probe.side"));
        
        String[] ports=System.getProperty("probe.ports").split(",");
        Path output=Paths.get(System.getProperty("probe.output"));
        String[] cases=System.getProperty("probe.cases",String.join(",",CASES)).split(",");
        for(int i=0;i<cases.length;i++)runCase(cases[i],side,Integer.parseInt(ports[i]),output);
    }
}
