"""Build a separate local KOF97PLS data pack; never embed game ROM/BIOS into the APK."""
from pathlib import Path
import argparse,hashlib,zipfile
ROOT=Path(__file__).resolve().parents[1]
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--rom',required=True,type=Path);p.add_argument('--output',type=Path,default=ROOT/'release/KOF97PLS-data.zip');a=p.parse_args()
 files=[(a.rom,'roms/kof97pls.zip','f78e4f20bbb8c301510f6567b7eba5b4f4006c2892f7a7d477e78cd5d9cf7fdb'),(ROOT/'phone/neogeo.zip','roms/neogeo.zip','213bbfacbace63c57e631ac33cc129816d1649bb4020e01c7f2fec686fcadd18'),(ROOT/'host/system/fbneo/patched/neogeo.zip','system/fbneo/patched/neogeo.zip','e421b42c3744e11725d08ce6cca01d86c3a1ae5e844fa6082c5e31582c42b4a9')]
 for src,_,expected in files:assert sha(src)==expected,'Unexpected local input: '+str(src)
 a.output.parent.mkdir(parents=True,exist_ok=True)
 with zipfile.ZipFile(a.output,'w') as z:
  for src,name,_ in files:
   item=zipfile.ZipInfo(name,(2026,1,1,0,0,0));item.compress_type=zipfile.ZIP_STORED;item.external_attr=0o100644<<16;z.writestr(item,src.read_bytes())
 with zipfile.ZipFile(a.output) as z:assert z.testzip() is None and len(z.infolist())==3
 print(a.output,a.output.stat().st_size,sha(a.output))
if __name__=='__main__':main()
