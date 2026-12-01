package local.k98;
import java.io.*;import java.nio.file.*;import java.util.*;import javax.imageio.ImageIO;import java.awt.image.BufferedImage;

/** Real production JNI and FBNeo, not a mocked Bridge. Desktop-only observers. */
public final class DualGameNativeTest {
    static native int byteAt(int offset);
    static final int[] video=new int[640*512],wh=new int[2];static final short[] audio=new short[8192];
    static long nonzero;static int tick;
    static void need(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static void frame(int keys){int n=Bridge.frame(keys,video,audio,wh);need(n>=0,"frame "+tick);for(int j=0;j<n*2;j++)if(audio[j]!=0)nonzero++;tick++;}
    static void frames(int keys,int n){for(int i=0;i<n;i++)frame(keys);}
    static void png(File dir,String name)throws Exception{BufferedImage img=new BufferedImage(wh[0],wh[1],BufferedImage.TYPE_INT_RGB);img.setRGB(0,0,wh[0],wh[1],video,0,wh[0]);ImageIO.write(img,"png",new File(dir,name+".png"));}
    public static void main(String[] args)throws Exception{
        File home=new File(args[0]),shots=new File(args[1]);shots.mkdirs();Set<String> paths=new HashSet<>();
        for(GameSpec game:GameSpec.values()){
            File root=game.root(home);File sentinel=NeoMode.AES_EUR.resumeFile(root);sentinel.getParentFile().mkdirs();Files.write(sentinel.toPath(),new byte[]{1,3,5,7});
            for(NeoMode mode:NeoMode.values()){
                need(paths.add(mode.resumeFile(root).getCanonicalPath()),"shared resume path");File system=ModeFiles.prepare(root,mode);mode.saveDirectory(root).mkdirs();
                need(Bridge.openGame(root.getPath(),system.getPath(),mode.saveDirectory(root).getPath(),mode.name(),game.id)==0,"open "+game+mode);
                tick=0;nonzero=0;frames(0,950);int region=mode.name().endsWith("JAP")?0:mode.name().endsWith("USA")?1:2;
                need(byteAt(0xfd82)==(mode.arcade?128:0)&&byteAt(0xfd83)==region,"machine/region "+game+mode);
                need(wh[0]==304&&wh[1]==224&&nonzero>0,"video/audio "+game+mode);
                if(mode.arcade){frames(PadLayout.START,4);frames(0,45);need(byteAt(0xfdb6)==0,"free start");frames(PadLayout.COIN,1);frames(0,75);frames(PadLayout.START,4);frames(0,100);need(byteAt(0xfdb6)==1,"coin/start "+game+mode);}
                byte[] state=new byte[Bridge.stateSize()];need(state.length>8192&&Bridge.state(state,true),"save");frames(0,29);need(Bridge.state(state,false)&&byteAt(0xfd83)==region,"restore");
                png(shots,game.id+"-"+mode.name());System.out.println("NATIVE PASS game="+game.id+" mode="+mode+" machine="+byteAt(0xfd82)+" region="+byteAt(0xfd83)+" nonzeroSamples="+nonzero+" stateBytes="+state.length);Bridge.close();
            }
            need(Arrays.equals(Files.readAllBytes(sentinel.toPath()),new byte[]{1,3,5,7}),"resume changed");
            for(boolean team:new boolean[]{false,true}){
                File root2=game.root(home);File system=ModeFiles.prepare(root2,NeoMode.AES_EUR);File save=new File(root2,"bluetooth/save");save.mkdirs();
                need(Bridge.openGame(root2.getPath(),system.getPath(),save.getPath(),"AES_EUR",game.id)==0,"duel open");tick=0;
                for(int i=0;i<game.bootFrames();i++){frame(DuelRound.menuKeys(game,i,team));if(game==GameSpec.KOF97&&(i==700||i==810||i==900||i==1050))png(shots,game.id+"-"+team+"-menu-"+i);}
                png(shots,game.id+"-"+team+"-ready");System.out.println("MENU game="+game.id+" team="+team+" frames="+tick+" user="+byteAt(0xfdaf)+" p1="+byteAt(0xfdb6)+" p2="+byteAt(0xfdb7));
                frames(PadLayout.START<<16,4);frames(0,80);png(shots,game.id+"-"+team+"-2p");
                for(int i=0;i<600;i++)frame(i%30<4?(PadLayout.A|(PadLayout.A<<16)):0);
                png(shots,game.id+"-"+team+"-fight");Bridge.close();
            }
        }
        need(paths.size()==15,"15 independent resumes");
        File root=GameSpec.KOF97.root(home);File sys=ModeFiles.prepare(root,NeoMode.AES_EUR);File save=new File(root,"save");
        need(Bridge.openGame(root.getPath(),sys.getPath(),save.getPath(),"AES_EUR","kof97")==0,"reopen");frames(0,20);Bridge.close();
        need(Bridge.openGame(root.getPath(),sys.getPath(),save.getPath(),"AES_EUR","../bad")==6,"invalid game");need(Bridge.frame(0,video,audio,wh)==-1,"invalid must close");
        System.out.println("PASS 3 games x 5 modes, 9 coin/start, audio/video, state roundtrip, 15 isolated resume paths, reload, invalid game rejection; menu screenshots require review");
    }
}
