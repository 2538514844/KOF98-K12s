package local.k98;

import java.io.*;
import java.util.ArrayList;
import java.util.concurrent.*;

/** Both peers use one ordered stream. Only the room owner assigns seats and round IDs. */
final class DuelLink implements Closeable,DuelRound.Wire {
    interface Events {
        void lobby();
        void playing(DuelRound round);
        void closed(String reason);
    }
    private static final int HELLO=0x4b391629, START=1, INPUT=2, STATE=3, RETURN=4,
        OFFER=5, ANSWER=6, SEATS=7, PING=8, PONG=9, CONTROL=10;
    final boolean host;
    final GameSpec game;
    private final String identity;
    volatile boolean team,hostP1=true;
    volatile int offer; // 1 from host, 2 from guest
    volatile DuelRound round;
    volatile boolean preparing;
    private volatile int preparationToken;
    private volatile long lastSendQueueNs;
    private Thread preparation;
    private final ArrayList<Long> samples=new ArrayList<>();
    private volatile boolean closed;
    private int serial;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final Closeable socket;
    private final Events events;
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    DuelLink(InputStream input,OutputStream output,Closeable socket,boolean host,boolean team,Events events){
        this(input,output,socket,host,team,events,GameSpec.KOF98,GameSpec.KOF98.identity());
    }
    DuelLink(InputStream input,OutputStream output,Closeable socket,boolean host,boolean team,Events events,GameSpec game){
        this(input,output,socket,host,team,events,game,game.identity());
    }
    DuelLink(InputStream input,OutputStream output,Closeable socket,boolean host,boolean team,Events events,GameSpec game,String identity){
        in=new DataInputStream(new BufferedInputStream(input));out=new DataOutputStream(new BufferedOutputStream(output));
        this.socket=socket;this.host=host;this.team=team;this.events=events;this.game=game;this.identity=identity;
    }
    boolean localP1(){return host==hostP1;}
    interface Write {void send()throws IOException;}
    private synchronized void send(Write w){
        if(closed)return;
        long queued=System.nanoTime();
        writer.execute(()->{try{lastSendQueueNs=System.nanoTime()-queued;w.send();out.flush();}catch(IOException e){fail("蓝牙连接中断");}});
    }
    void run()throws IOException{
        send(()->{out.writeInt(HELLO);out.writeBoolean(host);out.writeBoolean(team);out.writeUTF(identity);});
        if(in.readInt()!=HELLO||in.readBoolean()==host)throw new IOException("请在两台手机安装同一版本");
        boolean peerTeam=in.readBoolean();if(!identity.equals(in.readUTF()))throw new IOException("联机游戏或数据版本不同，请双方选择相同游戏并安装同一版本");if(!host)team=peerTeam;
        events.lobby();
        while(!closed){
            int op=in.readUnsignedByte();
            switch(op){
            case START:{
                int id=in.readInt();boolean left=in.readBoolean();int delay=in.readUnsignedByte();long rtt=in.readLong();
                if(delay<2||delay>4||rtt<0)throw new IOException("联机缓冲设置无效");
                synchronized(this){if(host||round!=null||id!=serial+1)throw new IOException("对局顺序错误");
                    serial=id;hostP1=left;offer=0;round=new DuelRound(id,team,localP1(),false,this,delay,rtt,game);}
                events.playing(round);break;
            }
            case INPUT:{
                int id=in.readInt(),frame=in.readInt(),mask=in.readUnsignedShort();DuelRound r=round;
                if(r!=null&&r.id==id)r.receive(frame,mask);break;
            }
            case STATE:{
                int id=in.readInt(),size=in.readInt();
                if(host||size<1||size>DuelRound.MAX_STATE)throw new IOException("开局状态无效");
                byte[] bytes=new byte[size];in.readFully(bytes);DuelRound r=round;
                if(r!=null&&r.id==id)r.receiveState(bytes);break;
            }
            case RETURN:{int id=in.readInt();if(clearRound(id))events.lobby();break;}
            case PING:{
                int token=in.readInt(),index=in.readInt();long stamp=in.readLong();
                send(()->{out.writeByte(PONG);out.writeInt(token);out.writeInt(index);out.writeLong(stamp);});break;
            }
            case PONG:{
                int token=in.readInt(),index=in.readInt();long stamp=in.readLong();
                synchronized(this){if(preparing&&token==preparationToken&&index>=4&&index<32){
                    long elapsed=System.nanoTime()-stamp;if(elapsed>=0)samples.add(elapsed);
                }}break;
            }
            case CONTROL:{
                int id=in.readInt(),action=in.readUnsignedByte(),epoch=in.readInt(),echo=in.readInt(),frame=in.readInt();
                DuelRound r=round;if(r!=null&&r.id==id)r.control(action,epoch,echo,frame);break;
            }
            case OFFER:{
                synchronized(this){if(round!=null||preparing)break;
                    if(host){if(offer!=0)break;offer=2;broadcastSeats();}else offer=1;}
                events.lobby();break;
            }
            case ANSWER:{boolean yes=in.readBoolean();
                synchronized(this){if(!host||offer!=1||round!=null)break;
                    if(yes)hostP1=!hostP1;offer=0;broadcastSeats();}
                events.lobby();break;
            }
            case SEATS:{
                boolean left=in.readBoolean();int pending=in.readUnsignedByte();
                synchronized(this){if(host||pending>2)throw new IOException("座位数据错误");
                    hostP1=left;offer=pending;}
                events.lobby();break;
            }
            default:throw new IOException("联机协议不兼容");
            }
        }
    }
    private void broadcastSeats(){
        final boolean left=hostP1;final int pending=offer;
        send(()->{out.writeByte(SEATS);out.writeBoolean(left);out.writeByte(pending);});
    }
    synchronized void swap(){
        if(round!=null||preparing||offer!=0||closed)return;
        if(host){offer=1;broadcastSeats();}else{offer=2;send(()->out.writeByte(OFFER));}
        events.lobby();
    }
    synchronized void answer(boolean yes){
        if(round!=null||preparing||offer!=(host?2:1))return;
        if(host){if(yes)hostP1=!hostP1;offer=0;broadcastSeats();}
        else send(()->{out.writeByte(ANSWER);out.writeBoolean(yes);});
        events.lobby();
    }
    synchronized void start(){
        if(!host||round!=null||preparing||offer!=0||closed)return;
        preparing=true;samples.clear();int token=++preparationToken;
        preparation=new Thread(()->{
            try{
                for(int i=0;i<32;i++){
                    if(closed||token!=preparationToken)return;
                    final int index=i;final long stamp=System.nanoTime();
                    send(()->{out.writeByte(PING);out.writeInt(token);out.writeInt(index);out.writeLong(stamp);});
                    Thread.sleep(25);
                }
                Thread.sleep(450);
                DuelTiming quality;
                synchronized(this){
                    if(closed||token!=preparationToken||!preparing)return;
                    long[] times=new long[samples.size()];for(int i=0;i<times.length;i++)times[i]=samples.get(i);
                    quality=DuelTiming.measure(times);
                }
                begin(token,quality);
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
        },"K98-link-check");
        preparation.setDaemon(true);preparation.start();events.lobby();
    }
    private synchronized void begin(int token,DuelTiming quality){
        if(closed||!preparing||token!=preparationToken||round!=null)return;
        preparing=false;
        int id=++serial;boolean left=hostP1;
        round=new DuelRound(id,team,localP1(),true,this,quality.delay,quality.rttNs,game);
        send(()->{out.writeByte(START);out.writeInt(id);out.writeBoolean(left);out.writeByte(quality.delay);out.writeLong(quality.rttNs);});
        events.playing(round);
    }
    synchronized void cancelPreparation(){
        if(!preparing)return;
        preparing=false;preparationToken++;if(preparation!=null)preparation.interrupt();events.lobby();
    }
    public boolean lifecycle(){return true;}
    public long sendQueueNs(){return lastSendQueueNs;}
    public void control(int id,int action,int epoch,int echo,int frame){
        send(()->{out.writeByte(CONTROL);out.writeInt(id);out.writeByte(action);out.writeInt(epoch);out.writeInt(echo);out.writeInt(frame);});
    }
    public void input(int id,int frame,int mask){
        send(()->{out.writeByte(INPUT);out.writeInt(id);out.writeInt(frame);out.writeShort(mask);});
    }
    public void snapshot(int id,byte[] bytes){
        send(()->{out.writeByte(STATE);out.writeInt(id);out.writeInt(bytes.length);out.write(bytes);});
    }
    private synchronized boolean clearRound(int id){
        if(round==null||round.id!=id)return false;
        round.end();round=null;return true;
    }
    synchronized void returnToRoom(){
        if(round==null)return;
        int id=round.id;send(()->{out.writeByte(RETURN);out.writeInt(id);});clearRound(id);events.lobby();
    }
    void fail(String reason){if(dispose())events.closed(reason);}
    private synchronized boolean dispose(){
        if(closed)return false;closed=true;preparing=false;preparationToken++;
        if(preparation!=null)preparation.interrupt();if(round!=null)clearRound(round.id);
        try{socket.close();}catch(IOException ignored){}writer.shutdownNow();return true;
    }
    public void close(){dispose();}
}
