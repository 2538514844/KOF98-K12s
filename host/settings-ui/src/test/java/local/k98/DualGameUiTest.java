package local.k98;
import android.app.*;import android.os.*;import android.view.*;import android.widget.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;
import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;import org.robolectric.shadows.*;import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w800dp-h360dp-land-mdpi")
public class DualGameUiTest {
    static <T extends View>T find(View v,Class<T> type,String label){if(type.isInstance(v)&&(label==null||v instanceof TextView&&label.equals(((TextView)v).getText().toString())))return type.cast(v);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){T r=find(g.getChildAt(i),type,label);if(r!=null)return r;}}return null;}
    static View decor(Dialog d){return d.getWindow().getDecorView();}static void idle(){shadowOf(Looper.getMainLooper()).idle();}
    @Test public void gamePickerPersistsRestoresAndKeepsDataAndResumesSeparate()throws Exception{
        Bundle state=new Bundle();
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();assertEquals(GameSpec.KOF98,m.selectedGame());ReflectionHelpers.callInstanceMethod(m,"chooseGame");AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();d.getListView().performItemClick(null,1,1);idle();
            assertEquals(GameSpec.KOF97,m.selectedGame());assertEquals("kof97",m.getSharedPreferences("display",0).getString("launchGame",null));
            LoadingScreen l=ReflectionHelpers.getField(m,"loadingScreen");assertNull(find(l,FightBackdrop.class,null));assertNotNull(find(l,TextView.class,"等待游戏数据 · KOF97-data.zip"));
            assertFalse(DataDepot.root(m.getFilesDir(),GameSpec.KOF97).equals(DataDepot.root(m.getFilesDir(),GameSpec.KOF98)));
            m.onSaveInstanceState(state);
        }
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).create(state).start().resume().visible()){
            Main m=c.get();assertEquals(GameSpec.KOF97,m.selectedGame());ReflectionHelpers.callInstanceMethod(m,"chooseGame");AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();d.getListView().performItemClick(null,0,0);idle();
            assertEquals(GameSpec.KOF98,m.selectedGame());assertNotNull(find(ReflectionHelpers.<LoadingScreen>getField(m,"loadingScreen"),FightBackdrop.class,null));
        }
    }
    @Test public void kof97GuideHasSearchMirrorWordsAndNoVideoOrImage()throws Exception{
        try(ActivityController<Activity> c=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=c.get();a.setTheme(android.R.style.Theme_Material);a.getAssets().getClass().getMethod("addAssetPath",String.class).invoke(a.getAssets(),System.getProperty("k98.apk"));
            Button anchor=new Button(a);a.setContentView(anchor);java.util.concurrent.atomic.AtomicInteger media=new java.util.concurrent.atomic.AtomicInteger();ShadowMediaPlayer.setCreateListener((p,s)->media.incrementAndGet());
            AlertDialog parent=DisplaySettings.build(a,DisplayOptions.DEFAULT,false,new ControlEditor.Screen(800,360,0,0,0,0,54),o->{},null,GameSpec.KOF97);parent.show();find(decor(parent),Button.class,"97文字出招表").performClick();idle();Dialog d=ShadowDialog.getLatestDialog();assertTrue(d.isShowing());View root=decor(d);
            assertNull(find(root,GuideDemo.class,null));assertNull(find(root,TextureView.class,null));assertNull(find(root,ImageView.class,null));assertEquals(0,media.get());
            Spinner roles=find(root,Spinner.class,null);assertEquals(36,roles.getCount());roles.setSelection(1);idle();
            EditText search=find(root,EditText.class,null);search.setText("荒咬");assertNotNull(find(root,TextView.class,"荒咬 · 必杀"));assertNotNull(find(root,TextView.class,"↓↘→ ＋ A"));
            find(root,Switch.class,"角色面朝左").setChecked(true);assertNotNull(find(root,TextView.class,"↓↙← ＋ A"));
            find(root,Switch.class,"中文分步读法").setChecked(true);assertNotNull(find(root,TextView.class,"下、左下、左，同时按 A"));
            assertFalse(a.getSharedPreferences("moveGuide",0).contains("left"));assertEquals(0,media.get());find(root,Button.class,"返回设置").performClick();assertFalse(d.isShowing());
        }
    }
    @Test public void windPlusPickerRestoresAndGuideIncludesOrochiWithoutMedia()throws Exception{
        Bundle state=new Bundle();
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();ReflectionHelpers.callInstanceMethod(m,"chooseGame");AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();assertEquals(3,picker.getListView().getCount());picker.getListView().performItemClick(null,2,2);idle();
            assertEquals(GameSpec.KOF97PLS,m.selectedGame());assertEquals("kof97pls",m.getSharedPreferences("display",0).getString("launchGame",null));
            LoadingScreen l=ReflectionHelpers.getField(m,"loadingScreen");assertNotNull(find(l,TextView.class,"等待游戏数据 · KOF97PLS-data.zip"));assertNull(find(l,FightBackdrop.class,null));
            m.getAssets().getClass().getMethod("addAssetPath",String.class).invoke(m.getAssets(),System.getProperty("k98.apk"));
            AlertDialog settings=DisplaySettings.build(m,DisplayOptions.DEFAULT,false,new ControlEditor.Screen(800,360,0,0,0,0,54),o->{},null,GameSpec.KOF97PLS);settings.show();find(decor(settings),Button.class,"97文字出招表").performClick();idle();Dialog d=ShadowDialog.getLatestDialog();View root=decor(d);
            assertNull(find(root,GuideDemo.class,null));assertNull(find(root,ImageView.class,null));assertNull(find(root,TextureView.class,null));
            Spinner roles=find(root,Spinner.class,null);assertEquals(37,roles.getCount());roles.setSelection(36);idle();assertNotNull(find(root,TextView.class,"选择大蛇 · 选人"));assertNotNull(find(root,TextView.class,"轻拳 · 普通"));find(root,Button.class,"返回设置").performClick();settings.dismiss();m.onSaveInstanceState(state);
        }
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).create(state).start().resume().visible()){assertEquals(GameSpec.KOF97PLS,c.get().selectedGame());}
    }
    @Test public void pauseCanReturnToLibraryAndSelectOtherGame(){
        try(ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()){
            Main m=c.get();GameScreen screen=new GameScreen(m,GameSpec.KOF97.root(m.getFilesDir()),GameSpec.KOF97,NeoMode.AES_EUR,DisplayOptions.DEFAULT,null);ReflectionHelpers.setField(m,"game",screen);m.onBackPressed();AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertEquals("返回游戏库",d.getButton(-2).getText().toString());d.getButton(-2).performClick();idle();assertNull(m.currentGame());ReflectionHelpers.callInstanceMethod(m,"chooseGame");assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        }
    }
}
