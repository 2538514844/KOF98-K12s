package local.k98;

import java.io.*;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Actual production JNI/core, with joypad input only: never changes character RAM. */
public final class OrochiNativeTest {
    static final int[] video=new int[640*512],wh=new int[2];
    static final short[] audio=new short[8192];
    static long sound;static File shots;
    static void need(boolean b,String why){if(!b)throw new AssertionError(why);}
    static void frames(int keys,int count){for(int i=0;i<count;i++){int n=Bridge.frame(keys,video,audio,wh);need(n>=0,"frame");for(int k=0;k<n*2;k++)if(audio[k]!=0)sound++;}}
    static void png(String name)throws Exception{BufferedImage im=new BufferedImage(wh[0],wh[1],BufferedImage.TYPE_INT_RGB);im.setRGB(0,0,wh[0],wh[1],video,0,wh[0]);ImageIO.write(im,"png",new File(shots,name+".png"));}
    public static void main(String[] args)throws Exception{
        shots=new File(args[1]);GameSpec game=GameSpec.KOF97PLS;File root=game.root(new File(args[0]));File system=ModeFiles.prepare(root,NeoMode.AES_EUR);File save=new File(root,"orochi-test/save");save.mkdirs();
        need(Bridge.openGame(root.toString(),system.toString(),save.toString(),"AES_EUR",game.id)==0,"open actual kof97pls driver");
        try{
            for(int i=0;i<game.bootFrames();i++)frames(DuelRound.menuKeys(game,i,false),1);
            frames(PadLayout.A,4);frames(0,100);
            for(int i=0;i<7;i++){frames(PadLayout.LEFT,1);frames(0,15);}
            png("orochi-selected");
            frames(PadLayout.A,4);frames(0,60);frames(PadLayout.A<<16,4);frames(0,80);frames(PadLayout.A<<16,4);frames(0,1000);
            png("orochi-fight");need(wh[0]==304&&wh[1]==224&&sound>0,"sound/video");
            byte[] state=new byte[Bridge.stateSize()];need(Bridge.state(state,true),"save active Orochi fight");
            frames(PadLayout.RIGHT,24);png("orochi-right");int[] right=video.clone();
            need(Bridge.state(state,false),"restore");frames(PadLayout.RIGHT,24);need(Arrays.equals(right,video),"identical saved input must reproduce pixels");
            need(Bridge.state(state,false),"restore before left");frames(PadLayout.LEFT,24);png("orochi-left");need(!Arrays.equals(right,video),"opposite movement produced identical picture");
            need(Bridge.state(state,false),"restore before attack");frames(PadLayout.A,1);frames(0,6);png("orochi-attack");frames(0,300);png("orochi-after-attack");
            System.out.println("PASS kof97pls actual driver; P1 Orochi selected by 7 LEFT from Kyo then A; SINGLE VS fight; nonzeroAudio="+sound+"; saved input replay pixels identical; opposite movement differs. Selection/fight/control screenshots require review.");
        }finally{Bridge.close();}
    }
}
