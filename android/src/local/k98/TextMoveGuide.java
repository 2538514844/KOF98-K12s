package local.k98;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** KOF97 deliberately has no decoder, screenshots, animations or replay controls. */
final class TextMoveGuide {
    private final Context context;
    private final SharedPreferences prefs;
    private final List<MoveBook.Fighter> fighters;
    private final LinearLayout moves;
    private final Spinner roles;
    private final Switch left,words;
    private final EditText search;
    private final ScrollView scroll;
    private final Dialog dialog;
    private int dp(int n){return ControlEditor.dp(context,n);}
    static void open(View owner,GameSpec game){
        try{new TextMoveGuide(owner.getContext(),game).show(owner);}
        catch(IOException e){new AlertDialog.Builder(owner.getContext()).setTitle("无法读取97出招表").setMessage(e.getMessage()).setPositiveButton("返回",null).show();}
    }
    TextMoveGuide(Context context,GameSpec game)throws IOException{
        this.context=context;try(InputStream input=context.getAssets().open(game.guide)){fighters=MoveBook.read(input);}
        if(fighters.isEmpty())throw new IOException("97出招表为空");
        prefs=context.getSharedPreferences("moveGuide."+game.id,Context.MODE_PRIVATE);
        dialog=new Dialog(context,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root=column();root.setPadding(dp(12),dp(8),dp(12),dp(8));root.setBackgroundColor(0xff171b1d);
        LinearLayout head=new LinearLayout(context);head.setGravity(Gravity.CENTER_VERTICAL);root.addView(head,-1,-2);
        TextView title=text(game.title+" · 文字出招表",18);title.setTypeface(null,Typeface.BOLD);head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button close=new Button(context);close.setText("返回设置");close.setOnClickListener(v->dialog.dismiss());head.addView(close);
        roles=new Spinner(context);roles.setContentDescription("97角色选择");
        roles.setAdapter(new ArrayAdapter<MoveBook.Fighter>(context,android.R.layout.simple_spinner_dropdown_item,fighters));root.addView(roles,-1,-2);
        int selected=0;String old=prefs.getString("fighter","");for(int i=0;i<fighters.size();i++)if(fighters.get(i).name.equals(old))selected=i;
        roles.setSelection(selected);
        LinearLayout options=new LinearLayout(context);root.addView(options,-1,-2);
        left=new Switch(context);left.setText("角色面朝左");left.setChecked(prefs.getBoolean("left",false));options.addView(left,new LinearLayout.LayoutParams(0,-2,1));
        words=new Switch(context);words.setText("中文分步读法");words.setChecked(prefs.getBoolean("words",false));options.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        search=new EditText(context);search.setSingleLine();search.setHint("搜索当前角色招式");root.addView(search,-1,-2);
        root.addView(text("A 轻拳　B 轻脚　C 重拳　D 重脚；／任选其一，＋同时按。方向默认面朝右。",13),-1,-2);
        root.addView(text(game==GameSpec.KOF97PLS?"风云再起：大蛇在问号处；从草薙京连续向左7次。普通角色参考97文字表，改版招式可能不同。":"97主要招式参考，非全连段教程；不含演示图或视频。隐藏角色需满足原版选择条件，不含不可选BOSS。",12),-1,-2);
        scroll=new ScrollView(context);scroll.setContentDescription("97文字招式列表");moves=column();scroll.addView(moves);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        roles.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){prefs.edit().putString("fighter",fighters.get(pos).name).apply();populate();scroll.scrollTo(0,0);}
            public void onNothingSelected(AdapterView<?> parent){}
        });
        left.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("left",on).apply();populate();});
        words.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("words",on).apply();populate();});
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable value){populate();}public void onTextChanged(CharSequence s,int a,int b,int c){}});
        dialog.setContentView(root);dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);populate();
    }
    private LinearLayout column(){LinearLayout v=new LinearLayout(context);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private TextView text(CharSequence value,int size){TextView v=new TextView(context);v.setText(value);v.setTextSize(size);v.setTextColor(0xffe5e6db);return v;}
    private void populate(){
        moves.removeAllViews();MoveBook.Fighter role=fighters.get(Math.max(0,roles.getSelectedItemPosition()));String query=search.getText().toString().trim();int count=0;
        for(MoveBook.Move move:role.moves){
            if(!query.isEmpty()&&!(move.name+move.type+move.note).contains(query))continue;
            TextView title=text(move.name+" · "+move.type,17);title.setTypeface(null,Typeface.BOLD);title.setPadding(0,dp(10),0,dp(3));moves.addView(title);
            TextView input=text(MoveGuide.color(move.format(left.isChecked(),words.isChecked())),17);input.setTextIsSelectable(true);moves.addView(input);
            if(!move.note.isEmpty())moves.addView(text(move.note,13));count++;
        }
        if(count==0)moves.addView(text("没有匹配的招式",15));
    }
    private void show(View owner){SettingsWindows.tie(owner,dialog);dialog.getWindow().getDecorView().setSystemUiVisibility(5894);dialog.show();dialog.getWindow().setLayout(-1,-1);}
}
