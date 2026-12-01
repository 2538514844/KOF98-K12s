"""Windows-only real JNI gate. Requires a local original ROM and the existing runtime/BIOS fixtures."""
from pathlib import Path
import argparse,os,json,subprocess as sp,shutil
ROOT=Path(__file__).resolve().parents[1]
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--rom',type=Path,required=True);p.add_argument('--plus',type=Path,required=True);p.add_argument('--plus-split',type=Path);p.add_argument('--plus-data-pack',type=Path,required=True);p.add_argument('--output',type=Path,required=True);p.add_argument('--gcc',default=os.environ.get('K98_GCC','gcc'));p.add_argument('--data-pack',type=Path);a=p.parse_args();out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
 j=Path(os.environ.get('K98_JDK',os.environ.get('JAVA_HOME',r'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot')));classes=ROOT/'android/build/classes';records=[]
 def run(args,label,timeout=600):
  args=list(map(str,args));r=sp.run(args,cwd=out,stdout=sp.PIPE,stderr=sp.PIPE,timeout=timeout);(out/(label+'.stdout.txt')).write_bytes(r.stdout);(out/(label+'.stderr.txt')).write_bytes(r.stderr);records.append(dict(command=args,exit_code=r.returncode));(out/'commands.json').write_text(json.dumps(records,indent=2));print(r.stdout.decode(errors='replace'));print(label,'exit',r.returncode,flush=True)
  if r.returncode:print(r.stderr.decode(errors='replace')[-4000:]);raise SystemExit(r.returncode)
 for game in ('kof97','kof98','kof97pls'):
  base=out/'home'/('game' if game=='kof98' else 'game97' if game=='kof97' else 'game97pls')
  for name,src in {'roms/'+game+'.zip':a.rom if game=='kof97' else a.plus if game=='kof97pls' else ROOT/'phone/kof98.zip','roms/neogeo.zip':ROOT/'phone/neogeo.zip','system/fbneo/patched/neogeo.zip':ROOT/'host/system/fbneo/patched/neogeo.zip'}.items():
   d=base/name;d.parent.mkdir(parents=True,exist_ok=True)
   if not d.exists():shutil.copy2(src,d)
 for name in ('retro.dll','fbneo_libretro.dll'):shutil.copy2(ROOT/'host/fbneo_libretro.dll',out/name)
 (out/'probe.c').write_text((ROOT/'host/mode-probe.c').read_text().replace('ModeBootTest','DualGameNativeTest'))
 run([a.gcc,'-std=c11','-O2','-shared','-I'+str(j/'include'),'-I'+str(j/'include/win32'),'-I'+str(ROOT/'host'),ROOT/'android/jni/front.c',out/'probe.c',ROOT/'host/fbneo_libretro.dll','-o',out/'k98front.dll'],'gcc')
 run([j/'bin/javac.exe','-encoding','UTF-8','-cp',classes,'-d',out,ROOT/'host/DualGameNativeTest.java',ROOT/'host/DualGameImportTest.java',ROOT/'host/OrochiNativeTest.java'],'javac')
 java=[j/'bin/java.exe','-Djava.library.path='+str(out),'-cp',os.pathsep.join(map(str,[out,classes]))]
 run([*java,'local.k98.DualGameNativeTest',out/'home',out],'native')
 run([*java,'local.k98.OrochiNativeTest',out/'home',out],'orochi')
 data=[] if a.data_pack is None else [a.data_pack.resolve()]
 run([*java,'local.k98.DualGameImportTest',out/'imports',a.rom.resolve(),ROOT/'phone/neogeo.zip',ROOT/'host/system/fbneo/patched/neogeo.zip',*data],'import')
 cross=[] if a.plus_split is None else [a.rom.resolve(),a.plus_split.resolve()]
 run([*java,'local.k98.DualGameImportTest',out/'imports-plus',a.plus.resolve(),ROOT/'phone/neogeo.zip',ROOT/'host/system/fbneo/patched/neogeo.zip',a.plus_data_pack.resolve(),'kof97pls',*cross],'import-plus')
if __name__=='__main__':main()
