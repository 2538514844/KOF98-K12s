package local.k98;
import java.io.*;import java.nio.file.Files;import java.util.*;import android.util.AtomicFile;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;import org.robolectric.util.ReflectionHelpers;import org.robolectric.util.ReflectionHelpers.ClassParameter;

/** Real save wrappers and game dispatch; core state is a controlled byte fixture. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,shadows=DualGameSaveTest.Core.class)
public class DualGameSaveTest {
    @Implements(value=Bridge.class,isInAndroidSdk=false) public static class Core {
        static int restores;static String gameId,modeId;static byte[] loaded;
        @Implementation protected static void __staticInitializer__(){}
        @Implementation protected static int openGame(String a,String b,String c,String m,String game){gameId=game;modeId=m;return 0;}
        @Implementation protected static int stateSize(){return 64;}
        @Implementation protected static boolean state(byte[] data,boolean writing){if(writing)Arrays.fill(data,(byte)42);else{restores++;loaded=data.clone();}return true;}
    }
    @Test public void fifteenSaveFilesHaveCorrectHeadersAndDispatchToSelectedGame()throws Exception{
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();File home=new File(m.getCacheDir(),"wrappers");Set<File> files=new HashSet<>();
            for(GameSpec game:GameSpec.values())for(NeoMode mode:NeoMode.values()){
                File root=game.root(home);mode.saveDirectory(root).mkdirs();GameScreen screen=new GameScreen(m,root,game,mode,DisplayOptions.DEFAULT,null);
                try{
                    assertEquals(0,(int)ReflectionHelpers.<Integer>callInstanceMethod(screen,"openCore",ClassParameter.from(File.class,new File(root,"system"))));assertEquals(game.id,Core.gameId);assertEquals(mode.name(),Core.modeId);
                    ReflectionHelpers.callInstanceMethod(screen,"checkpoint");File f=mode.resumeFile(root);assertTrue(files.add(f));
                    try(DataInputStream in=new DataInputStream(new FileInputStream(f))){assertEquals(game.saveMagic,in.readInt());if(game!=GameSpec.KOF98)assertEquals(game.identity(),in.readUTF());assertEquals(64,in.readInt());for(int i=0;i<64;i++)assertEquals(42,in.readByte());assertEquals(-1,in.read());}
                    if(game==GameSpec.KOF98)assertEquals("legacy 98 wrapper remains 4+4+64 bytes",72,f.length());
                    Core.restores=0;ReflectionHelpers.callInstanceMethod(screen,"restore");assertEquals(1,Core.restores);assertEquals(64,Core.loaded.length);
                }finally{screen.shutdown();}
            }assertEquals(15,files.size());
        }
    }
    @Test public void windPlusRejectsOriginal97StateAndChangedIdentity()throws Exception{
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();GameSpec game=GameSpec.KOF97PLS;File root=game.root(new File(m.getCacheDir(),"wind-invalid"));File f=NeoMode.AES_EUR.resumeFile(root);f.getParentFile().mkdirs();GameScreen screen=new GameScreen(m,root,game,NeoMode.AES_EUR,DisplayOptions.DEFAULT,null);
            try{for(boolean original97:new boolean[]{true,false}){
                try(DataOutputStream out=new DataOutputStream(new FileOutputStream(f))){out.writeInt(original97?GameSpec.KOF97.saveMagic:game.saveMagic);out.writeUTF(original97?GameSpec.KOF97.identity():game.identity()+"/other-core");out.writeInt(64);out.write(new byte[64]);}
                byte[] original=Files.readAllBytes(f.toPath());Core.restores=0;ReflectionHelpers.callInstanceMethod(screen,"restore");assertEquals(0,Core.restores);assertArrayEquals(original,Files.readAllBytes(f.toPath()));
            }}finally{screen.shutdown();}
        }
    }
    @Test public void kof97Rejects98MagicAndChangedIdentityWithoutLoadingCoreState()throws Exception{
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();File root=GameSpec.KOF97.root(new File(m.getCacheDir(),"invalid"));File f=NeoMode.AES_EUR.resumeFile(root);f.getParentFile().mkdirs();GameScreen screen=new GameScreen(m,root,GameSpec.KOF97,NeoMode.AES_EUR,DisplayOptions.DEFAULT,null);
            try{for(boolean wrongMagic:new boolean[]{true,false}){
                try(DataOutputStream out=new DataOutputStream(new FileOutputStream(f))){out.writeInt(wrongMagic?GameSpec.KOF98.saveMagic:GameSpec.KOF97.saveMagic);if(!wrongMagic)out.writeUTF(GameSpec.KOF97.identity()+"/other-core");out.writeInt(64);out.write(new byte[64]);}
                byte[] original=Files.readAllBytes(f.toPath());Core.restores=0;ReflectionHelpers.callInstanceMethod(screen,"restore");assertEquals(0,Core.restores);assertArrayEquals(original,Files.readAllBytes(f.toPath()));
            }}finally{screen.shutdown();}
        }
    }
}
