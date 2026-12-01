package local.k98;
import java.io.*;import java.nio.file.*;import java.security.*;import java.util.*;import java.util.zip.*;

/** Authentic chips and BIOS fixtures supplied from the local validation gate. */
public final class DualGameImportTest {
    static GameSpec game=GameSpec.KOF97;
    static void need(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static byte[] bytes(File f)throws Exception{return Files.readAllBytes(f.toPath());}
    static byte[] hash(File f)throws Exception{return MessageDigest.getInstance("SHA-256").digest(bytes(f));}
    static void install(File home,File zip)throws Exception{try(InputStream in=new FileInputStream(zip)){DataDepot.install(home,game,in,null);}}
    static File zip(File dir,String name,String[] names,File[] sources)throws Exception{File z=new File(dir,name);try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(z))){for(int i=0;i<names.length;i++){out.putNextEntry(new ZipEntry(names[i]));Files.copy(sources[i].toPath(),out);out.closeEntry();}}return z;}
    public static void main(String[] args)throws Exception{
        game=args.length>5?GameSpec.fromName(args[5]):GameSpec.KOF97;
        File temp=new File(args[0]),rom=new File(args[1]),bios=new File(args[2]),patch=new File(args[3]);temp.mkdirs();
        File home=new File(temp,"installed"),old=GameSpec.KOF98.root(home);File[] source={rom,bios,patch};String[] names={"roms/"+game.id+".zip","roms/neogeo.zip","system/fbneo/patched/neogeo.zip"};
        for(int i=1;i<3;i++){File d=new File(old,names[i]);d.getParentFile().mkdirs();Files.copy(source[i].toPath(),d.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        File oldSave=NeoMode.AES_EUR.resumeFile(old);oldSave.getParentFile().mkdirs();Files.write(oldSave.toPath(),new byte[]{98,7,1});
        install(home,rom);need(DataDepot.ready(home,game),"raw install");File root=game.root(home),installed=new File(root,names[0]);need(Arrays.equals(hash(installed),hash(rom)),"raw bytes");
        File save=NeoMode.AES_EUR.resumeFile(root);save.getParentFile().mkdirs();Files.write(save.toPath(),new byte[]{97,8,2});
        File full=zip(temp,"KOF97-data.zip",names,source);File fresh=new File(temp,"fresh");install(fresh,full);need(DataDepot.ready(fresh,game),"fresh full install");install(home,full);
        byte[] original=hash(installed);List<File> bad=new ArrayList<>();
        bad.add(zip(temp,"traversal.zip",new String[]{"../escaped"},new File[]{bios}));bad.add(zip(temp,"wrong-game.zip",new String[]{"roms/kof98.zip"},new File[]{rom}));bad.add(zip(temp,"incomplete.zip",new String[]{names[0]},new File[]{rom}));
        File corrupt=new File(temp,"corrupt-rom.zip");Files.write(corrupt.toPath(),new byte[]{1,2,3});bad.add(corrupt);bad.add(zip(temp,"wrong-bios.zip",names,new File[]{rom,patch,patch}));
        File badChip=new File(temp,"bad-chip.zip");try(ZipFile input=new ZipFile(rom);ZipOutputStream out=new ZipOutputStream(new FileOutputStream(badChip))){Enumeration<? extends ZipEntry> all=input.entries();while(all.hasMoreElements()){ZipEntry e=all.nextElement();byte[] data;try(InputStream in=input.getInputStream(e)){data=in.readAllBytes();}if((e.getName().equals("232-p1.p1")||e.getName().equals("kf97-p1p.bin")))data[0]^=1;out.putNextEntry(new ZipEntry(e.getName()));out.write(data);out.closeEntry();}}bad.add(badChip);
        for(File f:bad){boolean rejected=false;try{install(home,f);}catch(IOException e){rejected=true;}need(rejected,"accepted "+f);need(Arrays.equals(hash(installed),original),"previous data damaged "+f);need(DataDepot.ready(home,game),"readiness lost");}
        boolean denied=false;try{install(new File(temp,"raw-no-bios"),rom);}catch(IOException e){denied=true;}need(denied,"raw without bios accepted");
        File brokenHome=new File(temp,"commit-failure"),broken=game.root(brokenHome),kept=new File(broken,names[0]);kept.getParentFile().mkdirs();Files.write(kept.toPath(),new byte[]{4,5,6});File blocker=new File(broken,"system");Files.write(blocker.toPath(),new byte[]{7});
        boolean failed=false;try{install(brokenHome,full);}catch(IOException e){failed=true;}need(failed&&Arrays.equals(bytes(kept),new byte[]{4,5,6})&&Arrays.equals(bytes(blocker),new byte[]{7}),"partial commit not rolled back");need(!new File(broken,names[1]).exists(),"partial new BIOS remains");
        need(!new File(home,"escaped").exists()&&!new File(home,"importing-"+game.id).exists(),"stage/traversal leak");need(Arrays.equals(bytes(save),new byte[]{97,8,2})&&Arrays.equals(bytes(oldSave),new byte[]{98,7,1}),"saves changed");
        if(args.length>4){File delivered=new File(args[4]);File deliveredHome=new File(temp,"delivered");install(deliveredHome,delivered);need(DataDepot.ready(deliveredHome,game),"delivered pack");}
        if(args.length>6){
            boolean crossRejected=false;try{GameData97.validate(new File(args[6]),game);}catch(IOException e){crossRejected=true;}need(crossRejected,"other 97/hack accepted as current game");
            boolean splitRejected=false;try{GameData97.validate(new File(args[7]),game);}catch(IOException e){splitRejected=true;}need(splitRejected,"incomplete split ROM accepted");
            need(Arrays.equals(hash(installed),original),"cross/split check changed installed game");System.out.println("PASS original/hack chip identity mismatch and incomplete split ROM rejected");
        }
        System.out.println("PASS game="+game.id+" raw ROM with existing BIOS; full standalone + delivered data packs; 6 invalid imports including tampered chip rejected without damaging prior data; missing BIOS rejected; partial commit rollback; both games' saves preserved");
    }
}
