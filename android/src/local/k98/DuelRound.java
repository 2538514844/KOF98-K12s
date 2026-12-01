package local.k98;

import java.io.*;
import java.util.zip.*;

/** One round's ordered input window. Socket reader and emulation thread meet here. */
final class DuelRound {
    interface Wire {
        void input(int round,int frame,int mask) throws IOException;
        void snapshot(int round,byte[] compressed) throws IOException;
        default boolean lifecycle(){return false;}
        default void control(int round,int action,int epoch,int echo,int frame){}
        default long sendQueueNs(){return 0;}
    }
    static final int MAX_STATE=32*1024*1024, DELAY=2;
    static final int PAUSE=0,READY=1,ACK=2;
    static final class Suspended extends IOException {}
    final int id,delay;
    final GameSpec game;
    final long measuredRttNs;
    final boolean team,localP1,host;
    private final Wire wire;
    private final int[] local=new int[16],remote=new int[16];
    private int consumed,received,nextFrame,sentFrame=-1,completed;
    private byte[] snapshot;
    private boolean ended;
    private boolean managed,localActive,localPrepared,remotePrepared,remoteAck,released;
    private int localEpoch,remoteEpoch,remoteFrame,readyLocal=-1,readyRemote=-1,ackLocal=-1,ackRemote=-1;
    private long generation,lastArrivalNs,arrivalGapNs,exchangeWaitNs,gateWaitNs;
    DuelRound(int id,boolean team,boolean localP1,boolean host,Wire wire){
        this(id,team,localP1,host,wire,DELAY,0);
    }
    DuelRound(int id,boolean team,boolean localP1,boolean host,Wire wire,int delay,long rttNs){
        this(id,team,localP1,host,wire,delay,rttNs,GameSpec.KOF98);
    }
    DuelRound(int id,boolean team,boolean localP1,boolean host,Wire wire,int delay,long rttNs,GameSpec game){
        this.game=game;
        if(delay<2||delay>4)throw new IllegalArgumentException("input delay");
        this.id=id;this.team=team;this.localP1=localP1;this.host=host;this.wire=wire;
        this.delay=delay;measuredRttNs=rttNs;consumed=received=delay;
    }
    synchronized void enableLifecycle(){managed=wire.lifecycle();}
    private void invalidate(){remotePrepared=false;remoteAck=false;released=false;ackLocal=ackRemote=-1;}
    void active(boolean active){
        int epoch=0,echo=0,frame=0;boolean pause=false;
        synchronized(this){
            if(!managed||ended||localActive==active)return;
            localActive=active;
            if(!active){
                localEpoch++;localPrepared=false;invalidate();readyLocal=readyRemote=-1;
                epoch=localEpoch;echo=remoteEpoch;frame=completed;pause=true;
            }
            notifyAll();
        }
        if(pause)wire.control(id,PAUSE,epoch,echo,frame);
    }
    /** Never call the link writer while holding the round monitor: closing uses the opposite order. */
    private void announce(){
        int epoch,echo,frame;boolean ready=false,ack=false;
        synchronized(this){
            if(!managed||ended||!localActive||!localPrepared)return;
            epoch=localEpoch;echo=remoteEpoch;frame=completed;
            if(readyLocal!=epoch||readyRemote!=echo){readyLocal=epoch;readyRemote=echo;ready=true;}
            if(remotePrepared&&(ackLocal!=epoch||ackRemote!=echo)){ackLocal=epoch;ackRemote=echo;ack=true;}
        }
        if(ready)wire.control(id,READY,epoch,echo,frame);
        if(ack)wire.control(id,ACK,epoch,echo,frame);
        synchronized(this){notifyAll();}
    }
    void control(int action,int epoch,int echo,int frame)throws IOException{
        if(action<PAUSE||action>ACK||epoch<0||echo<0||frame<0)throw new IOException("暂停同步数据无效");
        synchronized(this){
            if(ended||epoch<remoteEpoch)return;
            if(epoch>remoteEpoch){remoteEpoch=epoch;invalidate();}
            if(action==PAUSE){invalidate();remoteFrame=frame;}
            else if(echo==localEpoch){
                if(action==READY){remotePrepared=true;remoteFrame=frame;}
                else remoteAck=true;
            }
            notifyAll();
        }
        announce();
    }
    long prepareAndAwait()throws IOException{
        synchronized(this){
            if(!managed)return 0;
            if(ended)throw new IOException("对局已结束");
            if(!localActive)throw new Suspended();
            localPrepared=true;
        }
        announce();
        synchronized(this){
            long started=System.nanoTime(),until=started+30_000_000_000L;
            while(!(localPrepared&&remotePrepared&&remoteAck&&ackLocal==localEpoch&&ackRemote==remoteEpoch)){
                if(!localActive)throw new Suspended();
                waitForData(until);
            }
            if(ended)throw new IOException("对局已结束");
            if(!released){
                if(Math.abs((long)completed-remoteFrame)>delay+2)throw new IOException("暂停后帧号不一致，请重新开打");
                released=true;generation++;
            }
            gateWaitNs=System.nanoTime()-started;
            return generation;
        }
    }
    private void checkPlayable()throws IOException{
        if(ended)throw new IOException("对局已结束");
        if(managed&&(!localActive||!released))throw new Suspended();
    }
    synchronized void advanced(int frame){completed=frame;}
    synchronized String timing(){
        return "\"delayFrames\":"+delay+",\"rttNs\":"+measuredRttNs+",\"receiveGapNs\":"+arrivalGapNs
                +",\"inputWaitNs\":"+exchangeWaitNs+",\"readyWaitNs\":"+gateWaitNs
                +",\"remoteAheadFrames\":"+(received-consumed)+",\"sendQueueNs\":"+wire.sendQueueNs()
                +",\"resumeGeneration\":"+generation;
    }
    synchronized void end(){ended=true;notifyAll();}
    synchronized void receive(int frame,int mask)throws IOException{
        if(ended)return;
        if(frame!=received || received-consumed>=remote.length)throw new IOException("蓝牙输入帧不同步");
        long now=System.nanoTime();if(lastArrivalNs!=0)arrivalGapNs=now-lastArrivalNs;lastArrivalNs=now;
        remote[received++%remote.length]=mask;notifyAll();
    }
    synchronized void receiveState(byte[] bytes)throws IOException{
        if(host || snapshot!=null)throw new IOException("开局数据顺序错误");
        snapshot=bytes;notifyAll();
    }
    private void waitForData(long until)throws IOException{
        long ms=(until-System.nanoTime())/1000000L;
        if(ended || ms<=0)throw new IOException(ended?"对局已结束":"等待对方超时");
        try{wait(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
    }
    static byte[] pack(byte[] raw)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(GZIPOutputStream zip=new GZIPOutputStream(bytes)){zip.write(raw);}
        return bytes.toByteArray();
    }
    static void unpack(byte[] compressed,byte[] raw)throws IOException{
        try(DataInputStream stream=new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(compressed)))){
            stream.readFully(raw);if(stream.read()!=-1)throw new IOException("开局状态大小不同");
        }
    }
    void synchronizeCore()throws IOException{
        int size=Bridge.stateSize();
        if(size<=0||size>MAX_STATE)throw new IOException("核心不支持联机存档");
        byte[] raw=new byte[size];
        if(host){
            if(!Bridge.state(raw,true))throw new IOException("开局状态生成失败");
            wire.snapshot(id,pack(raw));
        }else{
            byte[] bytes;
            synchronized(this){long until=System.nanoTime()+30000000000L;while(snapshot==null)waitForData(until);bytes=snapshot;snapshot=null;}
            unpack(bytes,raw);
        }
        if(!Bridge.state(raw,false))throw new IOException("无法载入联机开局");
    }
    int exchange(int frame,int mask)throws IOException{
        int target=frame+delay;boolean send;
        synchronized(this){
            checkPlayable();
            if(frame!=nextFrame)throw new IOException("本机输入帧不同步");
            send=sentFrame!=frame;
            if(send){local[target%local.length]=mask;sentFrame=frame;}
        }
        if(send)wire.input(id,target,mask);
        synchronized(this){
            long started=System.nanoTime(),until=started+12000000000L;
            while(received<=frame){checkPlayable();waitForData(until);}
            checkPlayable();exchangeWaitNs=System.nanoTime()-started;nextFrame++;
            if(frame<delay)return 0;
            int a=local[frame%local.length],b=remote[frame%remote.length];consumed=frame+1;
            return localP1?a|(b<<16):b|(a<<16);
        }
    }
    static int menuKeys(int frame,boolean team){return menuKeys(GameSpec.KOF98,frame,team);}
    static int menuKeys(GameSpec game,int frame,boolean team){
        if(game!=GameSpec.KOF98)return menu97(frame,team);
        if(frame>=615&&frame<621)return PadLayout.START;
        int step=frame-720;
        if(step>=0&&step<(team?1:3)*14 && step%14<5)return PadLayout.DOWN;
        if(frame>=830&&frame<836 || frame>=980&&frame<986)return PadLayout.A;
        return 0;
    }
    private static int menu97(int frame,boolean team){
        if(frame>=615&&frame<621)return PadLayout.START;
        int step=frame-720;
        if(step>=0&&step<(team?1:3)*14&&step%14<5)return PadLayout.DOWN;
        if(frame>=830&&frame<836||frame>=980&&frame<986)return PadLayout.A;
        return 0;
    }
}
