package local.k98;
import java.io.*;import java.net.*;import java.util.*;

/** Game identities and text-only data, using the actual protocol and parser. */
public final class DualGameFeatureTest {
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static final class Peer implements DuelLink.Events {volatile int lobbies;volatile String error;public void lobby(){lobbies++;}public void playing(DuelRound r){}public void closed(String s){error=s;}}
    static Thread reader(DuelLink l){Thread t=new Thread(()->{try{l.run();}catch(IOException e){l.fail(e.getMessage());}});t.setDaemon(true);t.start();return t;}
    static void pair(GameSpec a,GameSpec b,boolean alter,boolean accepted)throws Exception{
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress());Socket x=new Socket(server.getInetAddress(),server.getLocalPort());Socket y=server.accept()){
            Peer p=new Peer(),q=new Peer();try(DuelLink l=new DuelLink(x.getInputStream(),x.getOutputStream(),x,true,true,p,a);DuelLink r=new DuelLink(y.getInputStream(),y.getOutputStream(),y,false,false,q,b,b.identity()+(alter?"/different-core":""))){
                Thread t=reader(l),u=reader(r);long end=System.nanoTime()+4_000_000_000L;
                while((accepted?p.lobbies==0||q.lobbies==0:p.error==null&&q.error==null)&&System.nanoTime()<end)Thread.sleep(2);
                if(accepted){need(p.lobbies>0&&q.lobbies>0,"same game rejected");l.start();while(r.round==null&&System.nanoTime()<end)Thread.sleep(2);need(r.round!=null&&r.round.game==b&&l.round.game==a,"round game lost");}
                else{need(p.lobbies==0&&q.lobbies==0,"mixed game entered lobby");need((p.error!=null&&p.error.contains("不同"))||(q.error!=null&&q.error.contains("不同")),"missing mismatch error");}
                l.close();r.close();t.join(1000);u.join(1000);need(!t.isAlive()&&!u.isAlive(),"reader leaked");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        List<MoveBook.Fighter> fs;try(InputStream in=new FileInputStream(args[0])){fs=MoveBook.read(in);}need(fs.size()==36,"35 forms plus common");int moves=0;
        for(MoveBook.Fighter f:fs)for(MoveBook.Move m:f.moves){moves++;need(!m.format(false,false).isEmpty(),"empty input");m.format(true,true);}
        need(moves>=250,"short guide");need(fs.stream().noneMatch(f->f.name.equals("卢卡尔")),"98-only role");
        Set<String> paths=new HashSet<>();File home=new File("fixture");for(GameSpec g:GameSpec.values())for(NeoMode m:NeoMode.values())need(paths.add(m.resumeFile(g.root(home)).getPath()),"shared save");
        need(paths.size()==15,"15 save paths");
        need(GameSpec.fromName(null)==GameSpec.KOF98&&GameSpec.fromName("kof97")==GameSpec.KOF97,"selected game");
        pair(GameSpec.KOF97PLS,GameSpec.KOF97PLS,false,true);pair(GameSpec.KOF97PLS,GameSpec.KOF97,false,false);pair(GameSpec.KOF97PLS,GameSpec.KOF98,false,false);pair(GameSpec.KOF97PLS,GameSpec.KOF97PLS,true,false);pair(GameSpec.KOF97,GameSpec.KOF97,false,true);pair(GameSpec.KOF97,GameSpec.KOF98,false,false);pair(GameSpec.KOF97,GameSpec.KOF97,true,false);
        System.out.println("PASS 35 KOF97 forms + common / "+moves+" text entries; 15 save paths; Wind Plus handshake + mixed original/hack rejection; KOF97 handshake + round; mixed games and changed identity rejected");
    }
}
