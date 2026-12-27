"""Build a one-shot hardware smoke test separately from the production APK."""
from pathlib import Path
import shutil, subprocess
root=Path(__file__).resolve().parents[1]
dest=root/'build'/'replay'
dest.mkdir(parents=True,exist_ok=True)
for item in ['src','res','assets','vendor']:
    shutil.copytree(root/item,dest/item,dirs_exist_ok=True)
for item in ['AndroidManifest.xml','build.sh']:
    shutil.copy(root/item,dest/item)
key=dest/'.signing'
if not key.exists():key.symlink_to(root/'.signing',target_is_directory=True)
src=dest/'src/cn/home/tvguard'
shutil.copy(root/'tests/ScreenTest.java',src)
guard=src/'Guard.java'
hook="""
        // Hardware test build only. Never enable a real channel.
        if(!getSharedPreferences("smoke",0).getBoolean("replayed",false)){
            getSharedPreferences("smoke",0).edit().putBoolean("replayed",true).apply();
            ui.postDelayed(()->{
                try{
                    Screen sample=ScreenTest.replay();
                    Log.i(TAG,"replay passed; current="+currentTask()+" diag="+granted);
                    if(currentTask()==Screen.HOME)observe(sample);
                }catch(Throwable err){Log.e(TAG,"replay failure",err);}
            },6000);
        }
"""
guard.write_text(guard.read_text().replace('Log.i(TAG,"ready");','Log.i(TAG,"ready");'+hook).replace('Screen result=Screen.parse(r);','Screen result=Screen.parse(r); Log.i(TAG,"MiTV read="+result);'))
subprocess.run(['./build.sh'],cwd=dest,check=True)
