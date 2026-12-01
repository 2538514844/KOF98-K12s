package local.k98;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Offline-only import: authenticate chips, not a particular ZIP compression. */
final class GameData97 {
    private static final int MAX_ZIP=64*1024*1024;
    private static final String[] FILES={"roms/kof97.zip","roms/neogeo.zip","system/fbneo/patched/neogeo.zip"};
    private static final String[] BIOS_SHA={"213bbfacbace63c57e631ac33cc129816d1649bb4020e01c7f2fec686fcadd18","e421b42c3744e11725d08ce6cca01d86c3a1ae5e844fa6082c5e31582c42b4a9"};
    private static final int[] BIOS_SIZE={1094595,38056};
    private static final String[] CHIPS={"232-c1.c1","232-c2.c2","232-c3.c3","232-c4.c4","232-c5.c5","232-c6.c6","232-m1.m1","232-p1.p1","232-p2.sp2","232-s1.s1","232-v1.v1","232-v2.v2","232-v3.v3"};
    private static final int[] SIZES={8388608,8388608,8388608,8388608,4194304,4194304,131072,1048576,4194304,131072,4194304,4194304,4194304};
    private static final String[] SHA={
        "9fa447de5ce21964955f179a693255ae5658f605bd34b28408d711c85523c6d2","88aeff8d846f88b4d5f3662252698dc921a80d1136c5094fa4991f92c5d30c51",
        "32a57681aeb82af0795cdca7b1ef091fbfddc1f94e4308db8e5d34f8a2df5d71","80ce8744c22ddb180f5b3b399f5abbd21ec8a203d45570f41f05d88907bdc011",
        "c1aadd0ae2d80cfac6fe536386539f27af469e0e6e0b75f447db2a93d327515e","f6d9b6bf07cfb5c6eb6dc341988a81dd6348250234f5b14f1b0b87f6c11c8872",
        "ce494a32eecb2db1e567d5bafc3959ecc26f196ffb571a23aae64efce0b5b3d1","afd5d57246a486e9c2098dc08696d80ef542417de8392a92973294c700369275",
        "f39c29ce690399bdfd9765c3a288c8c8c50dcd61cbdb5a8abec2cd76464161f0","6a9edc5ed608c422d722a6b1d5ceeb6be6ec61f278a62ccbc71a79f81d31ba02",
        "3d7f24be4e34e95f3a356f40e9bc7570455b2deb8e3cf3ff81c92c07bb1c3125","acdf9fc38b4efcec48dd3c799011a3ea28286115326ecaeff04f4332050af9fd","f4c5e9651d4007b538581a82746139fbe7f01210795a5e14121dede64e5fb056"};
    static boolean ready(File home){return ready(home,GameSpec.KOF97);}
    static boolean ready(File home,GameSpec game){
        String[] files=files(game);
        File root=game.root(home),rom=new File(root,files[0]);
        if(!rom.isFile()||rom.length()<1||rom.length()>MAX_ZIP)return false;
        for(int i=1;i<files.length;i++)if(new File(root,files[i]).length()!=BIOS_SIZE[i-1])return false;
        try(DataInputStream in=new DataInputStream(new FileInputStream(new File(root,"installed.v1")))){
            return in.readUTF().equals(game.id+"-romset-v1")&&in.readLong()==rom.length()&&in.readUTF().matches("[0-9a-f]{64}");
        }catch(IOException e){return false;}
    }
    private static void mkdir(File dir)throws IOException{if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建97数据目录");}
    private static void clear(File p)throws IOException{if(!p.exists())return;if(p.isDirectory()){File[] all=p.listFiles();if(all==null)throw new IOException("无法读取临时目录");for(File f:all)clear(f);}if(!p.delete())throw new IOException("无法清理97导入临时文件");}
    private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static String hex(byte[] value){StringBuilder s=new StringBuilder();for(byte b:value)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static String hash(InputStream in,long limit,long exact)throws IOException{
        MessageDigest md=digest();byte[] buf=new byte[65536];long total=0;int n;
        while((n=in.read(buf))!=-1){if(n==0)continue;total+=n;if(total>limit)throw new IOException("97文件超过允许大小");md.update(buf,0,n);}
        if(exact>=0&&total!=exact)throw new IOException("97文件长度不正确");return hex(md.digest());
    }
    private static String hash(File f)throws IOException{try(InputStream in=new FileInputStream(f)){return hash(in,MAX_ZIP,-1);}}
    private static void copy(InputStream in,File dest,long max)throws IOException{
        mkdir(dest.getParentFile());byte[] buf=new byte[65536];long total=0;int n;
        try(FileOutputStream out=new FileOutputStream(dest)){while((n=in.read(buf))!=-1){if(n==0)continue;total+=n;if(total>max)throw new IOException("97压缩包或条目过大");out.write(buf,0,n);}out.getFD().sync();}
    }
    private static String[] files(GameSpec game){return new String[]{"roms/"+game.id+".zip",FILES[1],FILES[2]};}
    private static String[] chips(GameSpec game){String[] names=CHIPS.clone();if(game==GameSpec.KOF97PLS){names[7]="kf97-p1p.bin";names[8]="kf97-p2p.bin";names[9]="kf97-s1p.bin";}return names;}
    private static String[] hashes(GameSpec game){String[] hashes=SHA.clone();if(game==GameSpec.KOF97PLS){hashes[7]="54f31d8a4962bc900671462146a92c11cdb629cc51e8b5475e510e74ed0a04be";hashes[8]="4bccff91fc7d79fe5e6c56ac11ae9d0905c2acab7ddb5bcf246ed2c8e4140dc1";hashes[9]="05bdfcc03337e5bffb3d7e0bfd1111fda498acc2dea085fad49ad7a3bbe1a27f";}return hashes;}
    static void validate(File rom)throws IOException{validate(rom,GameSpec.KOF97);}
    static void validate(File rom,GameSpec game)throws IOException{
        String[] chips=chips(game),hashes=hashes(game);
        boolean[] seen=new boolean[chips.length];
        try(ZipFile zip=new ZipFile(rom)){
            Enumeration<? extends ZipEntry> all=zip.entries();
            while(all.hasMoreElements()){
                ZipEntry entry=all.nextElement();int i=Arrays.asList(chips).indexOf(entry.getName());
                if(i<0||seen[i]||entry.isDirectory()||entry.getSize()!=SIZES[i])throw new IOException("请选择当前游戏的完整ROM，条目不匹配："+entry.getName());
                try(InputStream in=zip.getInputStream(entry)){if(!hashes[i].equals(hash(in,SIZES[i],SIZES[i])))throw new IOException("97芯片内容校验失败："+entry.getName());}
                seen[i]=true;
            }
        }
        for(boolean ok:seen)if(!ok)throw new IOException("97 ROM缺少芯片文件");
    }
    static void install(File home,InputStream source,DataDepot.Monitor monitor)throws IOException{install(home,GameSpec.KOF97,source,monitor);}
    static void install(File home,GameSpec game,InputStream source,DataDepot.Monitor monitor)throws IOException{
        String[] files=files(game),chips=chips(game);
        File stage=new File(home,"importing-"+game.id),base=game.root(home),payload=new File(stage,"payload");
        try{
            clear(stage);mkdir(payload);File input=new File(stage,"input.zip");copy(source,input,MAX_ZIP+2L*1024*1024);if(monitor!=null)monitor.progress(35);
            try(ZipFile zip=new ZipFile(input)){
                if(zip.getEntry(chips[7])!=null){
                    Files.copy(input.toPath(),new File(payload,"kof97.tmp").toPath());mkdir(new File(payload,"roms"));Files.move(new File(payload,"kof97.tmp").toPath(),new File(payload,files[0]).toPath());
                    File previous=GameSpec.KOF98.root(home);
                    for(int i=1;i<files.length;i++){
                        File old=new File(previous,files[i]);if(!old.isFile())throw new IOException("直接导入ROM需要已安装98的BIOS；否则请选择完整的"+game.dataPack+"");
                        File dest=new File(payload,files[i]);mkdir(dest.getParentFile());Files.copy(old.toPath(),dest.toPath());
                    }
                }else{
                    boolean[] seen=new boolean[files.length];Enumeration<? extends ZipEntry> all=zip.entries();
                    while(all.hasMoreElements()){
                        ZipEntry entry=all.nextElement();int i=Arrays.asList(files).indexOf(entry.getName());
                        if(i<0||seen[i]||entry.isDirectory())throw new IOException("请选择"+game.dataPack+"或完整"+game.id+".zip");
                        long max=i==0?MAX_ZIP:BIOS_SIZE[i-1];if(entry.getSize()<0||entry.getSize()>max)throw new IOException("97数据包条目过大");
                        try(InputStream in=zip.getInputStream(entry)){copy(in,new File(payload,files[i]),max);}seen[i]=true;
                    }
                    for(boolean ok:seen)if(!ok)throw new IOException("97数据包不完整");
                }
            }
            validate(new File(payload,files[0]),game);
            for(int i=1;i<files.length;i++)if(new File(payload,files[i]).length()!=BIOS_SIZE[i-1]||!hash(new File(payload,files[i])).equals(BIOS_SHA[i-1]))throw new IOException("97 BIOS校验失败："+files[i]);
            File marker=new File(payload,"installed.v1");try(DataOutputStream out=new DataOutputStream(new FileOutputStream(marker))){out.writeUTF(game.id+"-romset-v1");out.writeLong(new File(payload,files[0]).length());out.writeUTF(hash(new File(payload,files[0])));}
            if(monitor!=null)monitor.progress(90);
            // Roll back the entire content transaction on a move failure; never touch saves.
            List<String> moved=new ArrayList<>();String[] installed={files[0],files[1],files[2],"installed.v1"};mkdir(base);
            try{
                for(String name:installed){File dest=new File(base,name),backup=new File(stage,"backup/"+name);mkdir(dest.getParentFile());
                    if(dest.exists()){mkdir(backup.getParentFile());Files.copy(dest.toPath(),backup.toPath());}
                    Files.move(new File(payload,name).toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);moved.add(name);
                }
            }catch(IOException ex){
                for(String name:moved){File backup=new File(stage,"backup/"+name),dest=new File(base,name);try{if(backup.exists())Files.move(backup.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);else Files.deleteIfExists(dest.toPath());}catch(IOException restore){ex.addSuppressed(restore);}}
                throw ex;
            }
            if(monitor!=null)monitor.progress(100);
        }finally{clear(stage);}
    }
}
