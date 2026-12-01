package local.k98;

import java.io.File;

/** A game is independent of the Neo Geo machine/region profile. */
enum GameSpec {
    KOF98("kof98","拳皇 ’98",1998,"KOF98-data.zip","guide/commands-zh.tsv",0x4b393801),
    KOF97("kof97","拳皇 ’97",1997,"KOF97-data.zip","guide97/commands-zh.tsv",0x4b393701),
    KOF97PLS("kof97pls","拳皇97 · 风云再起",1997,"KOF97PLS-data.zip","guide97pls/commands-zh.tsv",0x4b397001);

    static final String CORE_SHA="82637a59dbe07f544be97c79267acafa17ffe3766bcbe0fcee5b6efd540f2e0b";
    final String id,title,dataPack,guide;
    final int year,saveMagic;
    GameSpec(String id,String title,int year,String dataPack,String guide,int magic){
        this.id=id;this.title=title;this.year=year;this.dataPack=dataPack;this.guide=guide;saveMagic=magic;
    }
    static GameSpec fromName(String name){for(GameSpec g:values())if(g.id.equals(name)||g.name().equals(name))return g;return KOF98;}
    File root(File home){return new File(home,this==KOF98?"game":this==KOF97?"game97":"game97pls");}
    String identity(){return id+"/romset-v1/bios-213bbfacbace63c57e631ac33cc129816d1649bb4020e01c7f2fec686fcadd18/core-"+CORE_SHA+"/AES_EUR";}
    int bootFrames(){return this==KOF98?1080:1200;}
}
