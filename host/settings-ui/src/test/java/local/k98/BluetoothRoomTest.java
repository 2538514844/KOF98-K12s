package local.k98;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.app.AlertDialog;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import java.util.Collections;
import java.io.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w800dp-h360dp-land-mdpi")
public class BluetoothRoomTest {
    private ActivityController<Main> activity;
    private BluetoothRoom room;
    private BluetoothAdapter adapter;
    private BluetoothDevice phone;
    @Before public void setUp(){
        activity=Robolectric.buildActivity(Main.class).setup();
        room=ReflectionHelpers.getField(activity.get(),"bluetooth");
        adapter=BluetoothAdapter.getDefaultAdapter();
        shadowOf(adapter).setEnabled(true);
        phone=adapter.getRemoteDevice("10:20:30:40:50:60");
        shadowOf(phone).setName("Player Two");
        shadowOf(phone).setType(BluetoothDevice.DEVICE_TYPE_CLASSIC);
        shadowOf(phone).setBondState(BluetoothDevice.BOND_BONDED);
        shadowOf(adapter).setBondedDevices(Collections.singleton(phone));
    }
    @After public void tearDown(){activity.close();}
    private LinearLayout scan(){
        ReflectionHelpers.callInstanceMethod(room,"scan");
        return ReflectionHelpers.getField(room,"roomList");
    }
    @Test public void pairedPhoneShownWithoutDiscoveryOrSdp(){
        shadowOf(activity.get().getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        LinearLayout list=scan();
        assertEquals(2,list.getChildCount());
        Button button=(Button)list.getChildAt(1);
        assertEquals("Player Two · 已配对",button.getText());
        assertTrue(button.hasOnClickListeners());
        assertEquals(0,shadowOf(phone).getFetchUuidsWithSdpCount());
    }
    @Test public void deniedScanPermissionKeepsPairedChoice(){
        shadowOf(activity.get().getApplication()).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        LinearLayout list=scan();
        assertEquals(2,list.getChildCount());
        assertFalse(adapter.isDiscovering());
        assertTrue(list.getChildAt(1).hasOnClickListeners());
    }
    @Test public void foundPhoneShownImmediatelyWithoutDuplicates(){
        shadowOf(activity.get().getApplication()).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        LinearLayout list=scan();
        BluetoothDevice nearby=adapter.getRemoteDevice("10:20:30:40:50:61");
        shadowOf(nearby).setName("Nearby Player");
        for(BluetoothDevice device:new BluetoothDevice[]{phone,nearby,nearby}){
            activity.get().sendBroadcast(new Intent(BluetoothDevice.ACTION_FOUND).putExtra(BluetoothDevice.EXTRA_DEVICE,device));
        }
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(3,list.getChildCount());
        assertEquals("Nearby Player · 附近",((Button)list.getChildAt(2)).getText());
    }
    @Test public void linkedSettingsMenuKeepsGameActiveAndHomeReturnsToRoom()throws Exception{
        Main main=activity.get();ReflectionHelpers.callInstanceMethod(main,"releaseLoading");
        DuelLink link=new DuelLink(new ByteArrayInputStream(new byte[0]),new ByteArrayOutputStream(),()->{},true,false,new DuelLink.Events(){
            public void lobby(){main.stopDuel();}public void playing(DuelRound r){}public void closed(String reason){}
        });
        link.round=new DuelRound(1,false,true,true,link);
        ReflectionHelpers.setField(room,"link",link);
        GameScreen game=new GameScreen(main,main.getFilesDir(),NeoMode.AES_EUR,DisplayOptions.DEFAULT,link.round);
        ReflectionHelpers.setField(main,"game",game);game.active(true);
        for(int i=0;i<4;i++){
            ReflectionHelpers.callInstanceMethod(main,"openSettings");
            AlertDialog menu=ShadowAlertDialog.getLatestAlertDialog();assertTrue(menu.isShowing());
            assertTrue("linked menu does not pause only one peer",ReflectionHelpers.<Boolean>getField(game,"foreground"));
            menu.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(menu.isShowing());assertSame(game,main.currentGame());
        }
        main.onPause();assertFalse(ReflectionHelpers.<Boolean>getField(game,"foreground"));
        main.onStop();assertNull(link.round);assertNull(main.currentGame());
        assertTrue("old game stopped on return to room",ReflectionHelpers.<Boolean>getField(game,"dead"));
        main.onResume();assertNull("background round must not restart itself",main.currentGame());
    }
}
