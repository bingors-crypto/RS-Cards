// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.biometrics.*;
import android.net.Uri;
import android.os.*;
import android.security.keystore.*;
import android.text.*;
import android.util.AtomicFile;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.io.*;
import java.security.*;
import javax.crypto.*;
import org.json.*;
import com.google.zxing.common.BitMatrix;
import static android.view.ViewGroup.LayoutParams.*;
import static android.view.Gravity.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class Main extends Activity {
 static final int F=MATCH_PARENT,W=WRAP_CONTENT;
 JSONObject db=new JSONObject(),draft; JSONArray cards;
 AtomicFile disk; SecretKey key;
 int ink,muted,accent,panel,base,tab,photoSlot;
 boolean dark,locked,away,grid=true,immersive,busy,editing;
 String query="",screen="",selected="",pendingPass="",shortcut="";
 LinearLayout root,body,content;
 FrameLayout stage;
 AlertDialog modal;
 Runnable resumeAction;
 CancellationSignal signal;
 int[] colors={0xffac0045,0xff068336,0xff064ab2,0xffd21420,0xff0076cf,0xff008778,0xff233779,0xff692194,0xff9d5322,0xff354453,0xff9c3270,0xff00647b};
 String[] themes={"Системная","Светлая","Тёмная"};
 String[] sorts={"Вручную","По названию","По частоте","По дате добавления","Недавние"};
 static void put(JSONObject o,String k,Object v){try{o.put(k,v);}catch(Exception e){throw new IllegalArgumentException(e);}}
 // Editors change top-level fields only. Share immutable photos and read-only history.
 static JSONObject copyFields(JSONObject o){
  JSONObject result=new JSONObject();
  for(Iterator<String> it=o.keys();it.hasNext();){String k=it.next();put(result,k,o.opt(k));}
  return result;
 }
 String str(String k){return db.optString(k);}
 boolean flag(String k){return db.optBoolean(k,false);}
 int dp(float x){return Math.round(getResources().getDisplayMetrics().density*x);}
 String b64(byte[] b){return android.util.Base64.encodeToString(b,2);}
 byte[] bytes(String s){return android.util.Base64.decode(s,2);}
 void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void save(){persist(db);}
 boolean persist(JSONObject state){
  FileOutputStream f=null;
  try{
   byte[] data=Core.crypt(key,state.toString().getBytes(UTF_8),true);
   f=disk.startWrite();f.write(data);disk.finishWrite(f);return true;
  }catch(Exception|OutOfMemoryError e){if(f!=null)disk.failWrite(f);msg("Не удалось сохранить данные. Проверьте свободное место");return false;}
 }
 public void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().setDecorFitsSystemWindows(false);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  File[] cache=getCacheDir().listFiles();
  if(cache!=null)for(File f:cache)if(f.getName().matches("[a-f0-9-]{36}\\.(png|jpg)")&&f.lastModified()<System.currentTimeMillis()-3600000L)f.delete();
  stage=new FrameLayout(this);
  stage.setOnApplyWindowInsetsListener((v,i)->{
   Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
   v.setPadding(a.left,a.top,a.right,a.bottom);return i;
  });setContentView(stage);
  disk=new AtomicFile(new File(getFilesDir(),"wallet"));
  try{
   KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
   if(!ks.containsAlias("wallet")){
    KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder("wallet",3).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build());g.generateKey();
   }
   key=(SecretKey)ks.getKey("wallet",null);
   if(disk.getBaseFile().exists())db=new JSONObject(new String(Core.crypt(key,disk.readFully(),false),UTF_8));
   normalizeWall(db);
   if(!db.has("cards"))put(db,"cards",new JSONArray());
   cards=db.getJSONArray("cards");
  }catch(Exception e){new AlertDialog.Builder(this).setMessage("Не удалось открыть хранилище. Данные не перезаписаны.").setCancelable(false).setPositiveButton("Закрыть",(d,i)->finish()).show();return;}
  theme();shortcut=getIntent().getStringExtra("card");
  if(!str("pin").isEmpty()&&flag("lock"))lock();else entry();
 }
 void entry(){
  homeTab(0);
  JSONObject c=find(shortcut);shortcut=null;if(c!=null)open(c);
 }
 protected void onNewIntent(Intent i){
  super.onNewIntent(i);
  String id=i.getStringExtra("card");
  if(id==null||cards==null||busy||editing||sync!=null)return;
  shortcut=id;if(!locked&&!away)entry();
 }
 CardCrop crop;
 BluetoothSync sync;
 void stopSync(){if(sync!=null){sync.cancel();sync=null;}}
 protected void onDestroy(){stopSync();super.onDestroy();}
 protected void onStop(){super.onStop();if(sync!=null){sync.stopSearch();if(sync.verifying){stopSync();homeTab(3);}}away=true;if(locked&&modal!=null)modal.dismiss();if(signal!=null)signal.cancel();}
 protected void onStart(){super.onStart();
  if(away&&cards!=null&&!locked&&!str("pin").isEmpty()&&(flag("lock")||isPrivate(find(selected))||(editing&&isPrivate(draft)))){
   if(sync!=null)resumeAction=sync::resume;
   else if(crop!=null)resumeAction=crop::show;
   else if(editing)resumeAction=this::editor;
   else if(screen.equals("wall"))resumeAction=this::wallpaper;
   else if(screen.equals("patterns"))resumeAction=this::patterns;
   lock();
  }away=false;
  if(!locked&&sync!=null&&sync.deferred!=null)sync.resume();
  if(!locked&&cards!=null&&shortcut!=null)entry();
 }
 public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(!locked&&screen.equals("crop")&&crop!=null){crop.show();return;}if(cards!=null&&!locked&&screen.equals("tab"))homeTab(tab);}
 void theme(){
  int mode=db.optInt("theme",2);dark=mode==2||mode==0&&(getResources().getConfiguration().uiMode&48)==32;
  ink=dark?0xfffff8e9:0xff151820;muted=dark?0xffc3c2c7:0xff586272;
  accent=dark?0xffefca8a:0xff095ce6;panel=dark?0xf4202024:0xf9ffffff;base=dark?0xff101013:0xffedf2fa;
  getWindow().getInsetsController().setSystemBarsAppearance(dark?0:24,24);
 }
 GradientDrawable round(int color,int r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
 void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
 LinearLayout box(boolean horizontal){LinearLayout l=new LinearLayout(this);l.setOrientation(horizontal?0:1);l.setGravity(horizontal?CENTER_VERTICAL:START);return l;}
 <T extends View>T add(LinearLayout l,T v,int w,int h){l.addView(v,new LinearLayout.LayoutParams(w,h));return v;}
 <T extends View>T flex(LinearLayout l,T v){l.addView(v,new LinearLayout.LayoutParams(0,W,1));return v;}
 TextView text(String s,float size,int color,boolean bold){
  TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setGravity(CENTER_VERTICAL);
  v.setTypeface(Typeface.create(Typeface.SANS_SERIF,bold?700:400,false));v.setIncludeFontPadding(false);return v;
 }
 void gap(LinearLayout l,int n){add(l,new Space(this),dp(n),dp(n));}
 void click(View v,Runnable r){v.setOnClickListener(x->r.run());v.setFocusable(true);}
 TextView button(String s,Runnable r){
  TextView v=text(s,16,dark?0xff18150f:Color.WHITE,true);v.setBackground(round(accent,16));v.setGravity(CENTER);pad(v,12,14);click(v,r);return v;
 }
 TextView link(String s,Runnable r){TextView v=text(s,15,accent,true);if(db.optInt("wall",DEFAULT_WALL)!=0)v.setBackground(round(panel,12));v.setGravity(CENTER);pad(v,6,14);click(v,r);return v;}
 void title(LinearLayout l,String s){gap(l,21);TextView t=add(l,text(s,18,ink,true),F,W);if(db.optInt("wall",DEFAULT_WALL)!=0){t.setBackground(round(panel,12));pad(t,10,6);}gap(l,10);}
 void note(LinearLayout l,String s){TextView v=add(l,text(s,14,muted,false),F,W);if(db.optInt("wall",DEFAULT_WALL)!=0)v.setBackground(round(panel,10));pad(v,7,9);}
 LinearLayout group(LinearLayout l){LinearLayout g=add(l,box(false),F,W);g.setBackground(round(panel,17));return g;}
 void line(LinearLayout l){View v=add(l,new View(this),F,1);v.setBackgroundColor(dark?0x24ffffff:0x16000000);}
 LinearLayout row(LinearLayout l,String icon,String label,String val,Runnable r){
  if(l.getChildCount()>0)line(l);
  LinearLayout a=add(l,box(true),F,W);a.setMinimumHeight(dp(54));pad(a,13,9);
  if(icon!=null){TextView i=add(a,text(icon,21,accent,false),dp(31),W);i.setGravity(CENTER);gap(a,7);}
  flex(a,text(label,15,ink,false));
  if(val!=null){add(a,text(val,13,muted,false),W,W);gap(a,9);add(a,text("›",24,muted,false),W,W);}
  click(a,r);return a;
 }
 interface Bool{void set(boolean x);}
 void toggle(LinearLayout l,String icon,String label,boolean on,Bool change){
  Switch s=new Switch(this);s.setChecked(on);s.setThumbTintList(ColorStateList.valueOf(dark?0xfff8ecd8:Color.WHITE));
  s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{accent,0xff787878}));
  LinearLayout r=row(l,icon,label,null,()->s.toggle());add(r,s,W,W);s.setOnCheckedChangeListener((v,x)->change.set(x));
 }
 EditText field(String hint,String value){
  EditText e=new EditText(this);e.setSingleLine();e.setTextColor(ink);e.setHintTextColor(muted);e.setHint(hint);e.setText(value);e.setTextSize(16);e.setBackground(round(panel,15));pad(e,15,14);e.setSaveEnabled(false);return e;
 }
 interface Changed{void run(String s);}
 void watch(EditText e,Changed c){e.addTextChangedListener(new TextWatcher(){
  public void afterTextChanged(Editable s){c.run(s.toString());}public void beforeTextChanged(CharSequence s,int a,int b,int z){}public void onTextChanged(CharSequence s,int a,int b,int z){}
 });}
 void brightness(boolean display){
  WindowManager.LayoutParams a=getWindow().getAttributes();a.screenBrightness=display&&db.optBoolean("bright",true)?1f:-1f;getWindow().setAttributes(a);
  if(display&&db.optBoolean("awake",true))getWindow().addFlags(128);else getWindow().clearFlags(128);
 }
 void page(String id,String header,String action,Runnable act){
  hideAction();
  if(live!=null){live.close();live=null;}
  if(modal!=null){modal.dismiss();modal=null;}
  if(!id.equals("crop")&&!id.equals("lock"))crop=null;
  if(!id.equals("sync")&&!id.equals("lock"))stopSync();
  screen=id;theme();brightness(false);
  if(id.equals("sync")&&sync!=null&&sync.worker!=null)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  WindowInsetsController controls=getWindow().getInsetsController();
  if(id.equals("detail")&&immersive){controls.setSystemBarsBehavior(2);controls.hide(WindowInsets.Type.systemBars());}else controls.show(WindowInsets.Type.systemBars());
  preview=null;content=null;stage.removeAllViews();stage.setBackgroundColor(base);
  if(!locked&&!id.equals("wall")&&!id.equals("patterns")&&!id.equals("crop"))displayWall(stage,db);
  root=box(false);stage.addView(root,new FrameLayout.LayoutParams(F,F));
  if(header!=null){
   LinearLayout top=add(root,box(true),F,dp(66));pad(top,16,6);
   if(id.equals("tab")&&tab==0){ImageView logo=add(top,new ImageView(this),dp(38),dp(38));logo.setImageResource(R.drawable.icon);gap(top,8);}
   if(!id.equals("tab")){TextView arrow=add(top,text("‹",36,accent,false),dp(40),F);click(arrow,this::onBackPressed);arrow.setContentDescription("Назад");}
   TextView h=flex(top,text(header,24,ink,true));h.setSingleLine();h.setEllipsize(TextUtils.TruncateAt.END);
   if(id.equals("edit")){
    h.setAutoSizeTextTypeUniformWithConfiguration(13,22,1,2);
    gap(top,5);TextView saveButton=add(top,button(tab==4?"Сохранить":"Сохранить карту",this::commit),dp(130),dp(46));
    pad(saveButton,5,0);saveButton.setSingleLine();saveButton.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
   }else if(action!=null){TextView a=add(top,text(action,25,dark?0xff151515:Color.WHITE,false),dp(42),dp(42));a.setGravity(CENTER);a.setBackground(round(accent,22));click(a,act);a.setContentDescription(action.equals("+")?"Добавить карту":"Изменить");
    if(id.equals("detail")){
     a.setContentDescription("Удерживайте, чтобы изменить карту");
     click(a,()->msg("Для изменения карты удерживайте карандаш"));
     a.setOnLongClickListener(v->{act.run();return true;});
    }
   }
  }
  ScrollView sv=new ScrollView(this);sv.setFillViewport(true);root.addView(sv,new LinearLayout.LayoutParams(F,0,1));body=box(false);body.setPadding(dp(16),dp(4),dp(16),dp(24));sv.addView(body,new ScrollView.LayoutParams(F,W));
  if(db.optInt("wall",DEFAULT_WALL)!=0){int scrim=dark?0xda111114:0xe6f5f7fb;if(header!=null)root.getChildAt(0).setBackgroundColor(scrim);}if(id.equals("tab"))nav();
  if(!locked&&getResources().getConfiguration().orientation==1){root.setAlpha(.45f);root.animate().alpha(1).setDuration(150).start();}
 }
 void nav(){
  LinearLayout bar=add(root,box(true),F,W);bar.setBackgroundColor(dark?0xfb18181b:0xfbffffff);
  String[] names={"Главная","Карты","Избранное","Настройки","Купоны"};
  for(int n:new int[]{0,1,2,4,3}){LinearLayout item=flex(bar,box(false));item.setGravity(CENTER);pad(item,0,8);
   View icon=add(item,new NavIcon(this,n,n==tab?accent:muted),dp(59),dp(32));if(n==tab)icon.setBackground(round(dark?0xff443928:0xffdeebff,18));
   gap(item,3);TextView caption=add(item,text(names[n],11,n==tab?accent:muted,n==tab),F,dp(17));caption.setGravity(CENTER);caption.setSingleLine();caption.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,2);
   click(item,()->{query="";homeTab(n);});
  }
 }
 static class NavIcon extends View{
  Paint p=new Paint(3);int idx;
  NavIcon(Context c,int i,int col){super(c);idx=i;p.setColor(col);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);}
  public void onDraw(Canvas c){float s=getHeight()/32f;c.translate(getWidth()/2f,getHeight()/2f);c.scale(s,s);
   Path a=new Path();
   if(idx==0){a.moveTo(-10,-2);a.lineTo(0,-10);a.lineTo(10,-2);a.lineTo(10,9);a.lineTo(3,9);a.lineTo(3,2);a.lineTo(-3,2);a.lineTo(-3,9);a.lineTo(-10,9);a.close();}
   if(idx==1){c.drawRoundRect(-11,-6,10,9,3,3,p);c.drawLine(-10,-1,9,-1,p);c.drawLine(-7,-9,7,-10,p);}
   if(idx==2){for(int i=0;i<10;i++){double t=i*Math.PI/5;int r=i%2==0?11:5;float x=(float)Math.sin(t)*r,y=-(float)Math.cos(t)*r;if(i==0)a.moveTo(x,y);else a.lineTo(x,y);}a.close();}
   if(idx==4){a.moveTo(-11,-8);a.lineTo(11,-8);a.lineTo(11,-3);a.quadTo(5,0,11,3);a.lineTo(11,8);a.lineTo(-11,8);a.lineTo(-11,3);a.quadTo(-5,0,-11,-3);a.close();c.drawLine(-3,4,3,-4,p);c.drawPoint(-3,-3,p);c.drawPoint(3,3,p);}
   if(idx==3){c.drawCircle(0,0,8,p);c.drawCircle(0,0,3,p);for(int i=0;i<8;i++){c.drawLine(0,8,0,11,p);c.rotate(45);}}
   c.drawPath(a,p);
  }
 }
 JSONObject find(String id){for(int i=0;i<cards.length();i++){JSONObject c=cards.optJSONObject(i);if(c.optString("id").equals(id))return c;}return null;}
 boolean isPrivate(JSONObject c){return c!=null&&c.optBoolean("private")&&!str("pin").isEmpty();}
 ArrayList<JSONObject> list(int sort,boolean fav){
  ArrayList<JSONObject> a=new ArrayList<>();
  for(int i=0;i<cards.length();i++){JSONObject c=cards.optJSONObject(i);
   if(fav&&!c.optBoolean("star"))continue;
   if(tab==1&&!c.optString("name").toLowerCase().contains(query.toLowerCase()))continue;
   a.add(c);
  }
  if(sort==1)a.sort((x,y)->x.optString("name").compareToIgnoreCase(y.optString("name")));
  if(sort>=2){String k=sort==2?"uses":sort==3?"created":"last";a.sort((x,y)->Long.compare(y.optLong(k),x.optLong(k)));}
  return a;
 }
 boolean arrange;
 int index;
 void homeTab(int t){
  editing=false;selected="";tab=t;immersive=false;arrange=false;
  if(t==4){shopsPage();return;}
  page("tab",new String[]{"RS Cards","Карты","Избранное","Настройки"}[t],t<2?"+":t==2?"✎":null,()->{if(tab==2){arrange=!arrange;render();}else edit(null);});
  if(t==3){settings();return;}
  if(t==1){
   EditText search=add(body,field("Поиск карт",query),F,W);watch(search,s->{query=s;render();});gap(body,11);
  }
  content=add(body,box(false),F,W);render();
 }
 void empty(String s,String desc,String action,Runnable r){
  gap(content,46);LinearLayout l=group(content);pad(l,19,26);l.setGravity(CENTER_HORIZONTAL);
  add(l,new NavIcon(this,tab==2?2:1,accent),dp(92),dp(52));gap(l,16);
  add(l,text(s,21,ink,true),W,W);TextView n=add(l,text(desc,15,muted,false),F,W);n.setGravity(CENTER);pad(n,0,14);gap(l,8);add(l,button(action,r),F,W);
 }
 void render(){
  content.removeAllViews();
  if(cards.length()==0){empty("Первая карта","Отсканируйте штрихкод, выберите фото или введите номер вручную.","Добавить карту",()->edit(null));add(content,link("Восстановить из копии",()->backup(false)),F,W);return;}
  if(tab==0){
   ArrayList<JSONObject>a=list(0,true);if(a.isEmpty())a=list(4,false);
   index=Math.max(0,Math.min(index,a.size()-1));
   JSONObject c=a.get(index);title(content,"Быстрый доступ");
   View card=add(content,tile(c,2),F,W);int count=a.size();
   swipe(card,d->{index=(index+d+count)%count;render();});
   if(count>1){LinearLayout dots=add(content,box(true),F,dp(34));dots.setGravity(CENTER);
    for(int i=Math.max(0,index-4);i<Math.min(index+5,count);i++){int k=i;TextView v=add(dots,text("●",12,i==index?accent:0xff84848a,false),dp(23),F);v.setGravity(CENTER);click(v,()->{index=k;render();});}}
   title(content,"Недавние");LinearLayout g=group(content);
   for(JSONObject x:list(4,false)){if(x.optLong("last")==0)break;
    LinearLayout r=row(g,null,x.optString("name"),"",()->open(x));
    TextView badge=text(prefix(x.optString("name"),1),17,Color.WHITE,true);badge.setBackground(round(x.optInt("color"),9));badge.setGravity(CENTER);
    r.addView(badge,0,new LinearLayout.LayoutParams(dp(34),dp(34)));r.addView(new Space(this),1,new LinearLayout.LayoutParams(dp(12),1));
   }
   if(g.getChildCount()==0)note(content,"Здесь появятся карты, которые вы открывали.");
   return;
  }
  ArrayList<JSONObject>a=list(tab==1?db.optInt("sort"):0,tab==2);
  if(tab==1){
   LinearLayout r=add(content,box(true),F,W);if(db.optInt("wall",DEFAULT_WALL)!=0){r.setBackground(round(panel,12));pad(r,8,0);}
   flex(r,text("Карт: "+a.size(),15,ink,true));
   add(r,link("⇅  Сортировка",()->choose("Сортировка",sorts,i->{put(db,"sort",i);save();arrange=i==0;render();})),W,W);
   grid=!flag("list");add(r,link(grid?"☷":"▦",()->{put(db,"list",grid);save();render();}),dp(46),W).setTextSize(22);
  }
  if(a.isEmpty()){
   if(tab==2)empty("Избранное","Нажмите звезду на карте, чтобы закрепить её здесь.","К картам",()->homeTab(1));else note(content,"Карты не найдены");return;
  }
  if(arrange)add(content,link("Готово",()->{arrange=false;render();}),F,W);
  LinearLayout r=null;
  for(int i=0;i<a.size();i++){
   JSONObject c=a.get(i);
   if(tab==1&&grid&&!arrange){
    if(i%2==0){r=add(content,box(true),F,W);gap(content,11);}else gap(r,10);
    flex(r,tile(c,0));if(i==a.size()-1&&i%2==0){gap(r,10);flex(r,new Space(this));}
   }else{
    r=add(content,box(true),F,W);flex(r,tile(c,tab==2?1:3));gap(content,12);
    if(arrange){LinearLayout q=add(r,box(false),dp(48),W);int k=i;
     if(i>0)add(q,link("↑",()->swap(c,a.get(k-1))),F,W).setTextSize(22);
     if(i+1<a.size())add(q,link("↓",()->swap(c,a.get(k+1))),F,W).setTextSize(22);}
   }
  }
 }
 void swap(JSONObject a,JSONObject b){
  int x=0,y=0;for(int i=0;i<cards.length();i++){if(cards.opt(i)==a)x=i;if(cards.opt(i)==b)y=i;}
  try{cards.put(x,b);cards.put(y,a);}catch(Exception e){return;}save();render();
 }
 interface Pick{void go(int i);}
 void choose(String title,String[] names,Pick pick){show(dialog().setTitle(title).setItems(names,(d,i)->pick.go(i)));}
 void swipe(View view,Pick move){
  view.setOnTouchListener(new View.OnTouchListener(){float x,y;
   public boolean onTouch(View v,MotionEvent e){
    if(e.getAction()==0){x=e.getX();y=e.getY();}
    if(e.getAction()==1&&Math.abs(e.getX()-x)>dp(48)&&Math.abs(e.getY()-y)<dp(85)){
     v.setPressed(false);move.go(e.getX()<x?1:-1);return true;}
    return false;
   }
  });
 }
 Bitmap picture(String data){return picture(data,1);}
 Bitmap picture(String data,int sample){
  if(data.isEmpty())return null;
  try{
   byte[] b=bytes(data);BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=sample;
   return BitmapFactory.decodeByteArray(b,0,b.length,opts);
  }catch(Exception|OutOfMemoryError ex){return null;}
 }
 boolean square(JSONObject c){return Arrays.asList("AZTEC","DATA_MATRIX","QR_CODE").contains(c.optString("format"));}
 Bitmap barcode(JSONObject c){
  String s=c.optString("data");if(s.isEmpty())return picture(c.optString("front"));
  try{
   int h=square(c)?960:340;BitMatrix m=Core.encode(c.optString("format"),s,960,h);
   int w=m.getWidth();h=m.getHeight();int[] pixels=new int[w*h];
   for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=m.get(x,y)?Color.BLACK:Color.WHITE;
   return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
  }catch(Exception e){return null;}
 }
 ImageView image(Bitmap b){ImageView v=new ImageView(this);v.setImageBitmap(b);v.setScaleType(ImageView.ScaleType.FIT_CENTER);return v;}
 View code(JSONObject c,boolean large){return code(c,large,barcode(c));}
 View code(JSONObject c,boolean large,Bitmap b){
  LinearLayout l=box(false);l.setGravity(CENTER);l.setBackground(round(Color.WHITE,13));pad(l,10,9);

  if(b!=null){
   if(large&&!immersive&&c.optString("data").isEmpty())add(l,image(b),F,W).setAdjustViewBounds(true);
   else add(l,image(b),F,dp(square(c)||c.optString("data").isEmpty()?(large?280:158):(large?116:72)));
  }
  String data=c.optString("data");
  if(!data.isEmpty()){TextView n=add(l,text(data,large?18:15,Color.BLACK,true),F,W);n.setGravity(CENTER);n.setMaxLines(large?6:1);n.setEllipsize(TextUtils.TruncateAt.END);}
  return l;
 }
 LinearLayout tile(JSONObject c,int mode){
  int color=c.optInt("color",colors[0]);
  LinearLayout l=box(false);l.setGravity(CENTER);
  GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,Color.rgb(Color.red(color)*6/10,Color.green(color)*6/10,Color.blue(color)*6/10)});
  bg.setCornerRadius(dp(mode==0?14:20));l.setBackground(bg);l.setClipToOutline(true);
  l.setForeground(new Drawable(){
   Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   public void draw(Canvas canvas){
    if(mode==2)return;Rect b=getBounds();p.setStyle(Paint.Style.STROKE);p.setColor(0x0dffffff);p.setStrokeWidth(b.width()*.095f);
    canvas.drawCircle(b.width()*1.04f,b.height()*1.12f,b.width()*.38f,p);
    canvas.drawCircle(b.width()*1.04f,b.height()*1.12f,b.width()*.53f,p);
   }
   public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
  });pad(l,mode==0?9:14,8);
  l.setMinimumHeight(dp(mode==0?110:mode==3?77:mode==1?151:240));
  LinearLayout h=add(l,box(true),F,W);
  String name=c.optString("name");TextView logo=text(name,mode==0?21:mode==3?22:32,Color.WHITE,true);logo.setTypeface(Typeface.create("sans-serif",Typeface.BOLD_ITALIC));logo.setSingleLine();logo.setAutoSizeTextTypeUniformWithConfiguration(11,mode==0?22:mode==3?24:34,1,2);
  Bitmap brand=picture(c.optString("logo"));View mark=brand==null?logo:image(brand);mark.setContentDescription(name);
  if(mode==3)flex(h,mark);else flex(h,new Space(this));
  TextView s=add(h,text(c.optBoolean("star")?"★":"☆",24,Color.WHITE,false),dp(40),dp(39));s.setGravity(CENTER);s.setContentDescription("Избранное");
  click(s,()->{put(c,"star",!c.optBoolean("star"));save();if(screen.equals("tab"))render();else detail(c);});
  if(mode!=3){logo.setGravity(CENTER);add(l,mark,F,dp(mode==0?34:55));}
  if(mode==2&&!isPrivate(c)){gap(l,13);add(l,code(c,false),F,W);gap(l,4);}
  else{String data=c.optString("data");gap(l,5);add(l,text(isPrivate(c)?"Под защитой":data.isEmpty()?"Фото":"••••  "+data.substring(Math.max(0,data.length()-4)),14,Color.WHITE,false),F,W);}
  click(l,()->open(c));l.setOnLongClickListener(v->{if(isPrivate(c))auth(()->edit(c));else edit(c);return true;});
  return l;
 }
 void open(JSONObject c){
  Runnable r=()->{selected=c.optString("id");put(c,"last",System.currentTimeMillis());JSONArray log=c.optJSONArray("history");if(log==null){log=new JSONArray();put(c,"history",log);}log.put(System.currentTimeMillis());while(log.length()>100)log.remove(0);put(c,"uses",c.optInt("uses")+1);save();detail(c);};
  if(isPrivate(c))auth(r);else r.run();
 }
 void detail(JSONObject c){
  selected=c.optString("id");editing=false;
  page("detail",immersive?null:c.optString("name"),"✎",()->edit(c));brightness(true);
  if(!immersive){View mini=add(body,tile(c,3),F,W);mini.setOnClickListener(null);mini.setOnLongClickListener(null);mini.setClickable(false);mini.setLongClickable(false);gap(body,16);}else{body.setGravity(CENTER);add(body,link("Закрыть",()->{immersive=false;detail(c);}),F,W);}
  View v=add(body,code(c,true),F,W);click(v,()->{immersive=!immersive;detail(c);});
  swipe(v,d->{ArrayList<JSONObject> a=list(tab==1?db.optInt("sort"):0,tab==2);int i=a.indexOf(c);if(a.size()>1)open(a.get((i+d+a.size())%a.size()));});
  if(immersive)return;
  LinearLayout tools=add(body,box(true),F,W);
  if(!c.optString("data").isEmpty())flex(tools,link("Скопировать",()->{getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Карта",c.optString("data")));msg("Код скопирован");}));
  flex(tools,link("Во весь экран",()->{immersive=true;detail(c);}));
  if(!c.optString("note").isEmpty())note(body,c.optString("note"));
  for(String k:new String[]{"front","back"}){
   if(k.equals("front")&&c.optString("data").isEmpty())continue;
   Bitmap pic=picture(c.optString(k));if(pic!=null){gap(body,10);ImageView im=add(body,image(pic),F,W);im.setAdjustViewBounds(true);}
  }
  gap(body,16);LinearLayout g=group(body);
  row(g,"↗","Поделиться картой","",()->share(c));
  row(g,"＋","Ярлык на рабочем столе","",()->pinShortcut(c));
  row(g,"◷","История открытий",String.valueOf(c.optInt("uses")),()->{
   JSONArray log=c.optJSONArray("history");if(log==null)return;
   String[] dates=new String[log.length()];java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("dd.MM.yyyy   HH:mm",Locale.ROOT);
   for(int j=0;j<dates.length;j++)dates[j]=format.format(new Date(log.optLong(dates.length-1-j)));
   show(dialog().setTitle("Последние открытия").setItems(dates,null).setPositiveButton("Закрыть",null));
  });
 }
 void pinShortcut(JSONObject c){
  ShortcutManager m=getSystemService(ShortcutManager.class);
  if(!m.isRequestPinShortcutSupported()){msg("Ярлыки недоступны");return;}
  Intent i=new Intent(this,Main.class).setAction(Intent.ACTION_VIEW).putExtra("card",c.optString("id"));
  m.requestPinShortcut(new ShortcutInfo.Builder(this,c.optString("id")).setShortLabel(c.optString("name")).setIcon(Icon.createWithResource(this,R.drawable.icon)).setIntent(i).build(),null);
 }
 void share(JSONObject c){
  try{
   File f=new File(getCacheDir(),UUID.randomUUID()+".png");
   try(FileOutputStream out=new FileOutputStream(f)){barcode(c).compress(Bitmap.CompressFormat.PNG,100,out);}
   Uri uri=Uri.parse("content://kz.rs.cards.share/"+f.getName());
   Intent i=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).putExtra(Intent.EXTRA_TEXT,c.optString("name")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
   startActivity(Intent.createChooser(i,"Поделиться картой"));
  }catch(Exception e){msg("Не удалось создать изображение");}
 }
 AlertDialog.Builder dialog(){return new AlertDialog.Builder(this,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);}
 AlertDialog show(AlertDialog.Builder b){modal=b.create();modal.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);modal.show();return modal;}
 void confirm(String s,Runnable r){show(dialog().setMessage(s).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(d,i)->r.run()));}
 JSONObject initial;
 boolean fromDetails;
 boolean changed(){
  for(String k:new String[]{"name","data","note","format","front","back","logo"})
   if(!draft.optString(k).equals(initial.optString(k)))return true;
  return draft.optBoolean("star")!=initial.optBoolean("star")||draft.optBoolean("private")!=initial.optBoolean("private")||draft.optInt("color")!=initial.optInt("color");
 }
 void leaveEditor(){
  if(tab==4){draft=null;initial=null;shopPage();return;}
  JSONObject card=fromDetails?find(draft.optString("id")):null;
  draft=null;initial=null;editing=false;
  if(card!=null)detail(card);else homeTab(tab);
 }
 JSONObject shop;
 boolean usedList;
 JSONArray shops(){
  if(!db.has("shops"))put(db,"shops",new JSONArray());
  return db.optJSONArray("shops");
 }
 JSONArray coupons(){return shop.optJSONArray("items");}
 String when(JSONObject item){
  return new java.text.SimpleDateFormat("dd.MM.yyyy 'в' HH:mm",new Locale("ru")).format(new Date(item.optLong("usedAt")));
 }
 int activeCount(JSONObject store){
  JSONArray items=store.optJSONArray("items");int count=0;
  for(int i=0;i<items.length();i++)if(!items.optJSONObject(i).has("usedAt"))count++;
  return count;
 }
 void shopsPage(){
  page("tab","Купоны","+",this::createShop);
  title(body,"Магазины");
  if(shops().length()==0){
   note(body,"Создайте магазин, чтобы хранить его купоны вместе.");
   add(body,button("Добавить магазин",this::createShop),F,W);return;
  }
  LinearLayout g=group(body);
  for(int i=0;i<shops().length();i++){
   JSONObject s=shops().optJSONObject(i);
   row(g,"◇",s.optString("name"),"Активных: "+activeCount(s),()->{shop=s;usedList=false;shopPage();});
  }
  add(body,link("＋  Добавить магазин",this::createShop),F,W);
  title(body,"Последние использованные");
  ArrayList<JSONObject> history=new ArrayList<>();
  Map<JSONObject,JSONObject> owners=new IdentityHashMap<>();
  for(int i=0;i<shops().length();i++){
   JSONObject s=shops().optJSONObject(i);JSONArray items=s.optJSONArray("items");
   for(int j=0;j<items.length();j++){JSONObject item=items.optJSONObject(j);if(item.has("usedAt")){history.add(item);owners.put(item,s);}}
  }
  history.sort((a,b)->Long.compare(b.optLong("usedAt"),a.optLong("usedAt")));
  if(!history.isEmpty())note(body,"Смахните вправо, чтобы показать «Вернуть», влево — «Удалить».");
  if(history.isEmpty())note(body,"После использования здесь появятся купоны с датой и временем.");
  for(JSONObject item:history)couponRow(owners.get(item),item,true);
 }
 void createShop(){
  EditText e=field("Название магазина","");
  show(dialog().setTitle("Добавить магазин").setView(e).setPositiveButton("Создать",(d,i)->addShop(e.getText().toString())).setNegativeButton("Отмена",null));
 }
 void addShop(String name){
  name=name.trim();if(name.isEmpty()){msg("Укажите название магазина");return;}
  for(int j=0;j<shops().length();j++){
   JSONObject s=shops().optJSONObject(j);
   if(name.equalsIgnoreCase(s.optString("name"))){shop=s;usedList=false;shopPage();return;}
  }
  shop=new JSONObject();put(shop,"name",name);put(shop,"items",new JSONArray());shops().put(shop);save();usedList=false;shopPage();
 }
 View revealed;
 void hideAction(){
  if(revealed!=null){revealed.animate().cancel();revealed.setTranslationX(0);revealed=null;}
 }
 void usedActions(LinearLayout card,JSONObject owner,JSONObject item,boolean global){
  body.removeView(card);
  FrameLayout slot=add(body,new FrameLayout(this),F,W);
  slot.setBackground(round(panel,17));slot.setClipToOutline(true);
  int width=dp(106);
  TextView undo=text("Вернуть",14,Color.WHITE,true),remove=text("Удалить",14,Color.WHITE,true);
  undo.setGravity(CENTER);remove.setGravity(CENTER);
  undo.setBackgroundColor(0xff146953);remove.setBackgroundColor(0xffad2636);
  slot.addView(undo,new FrameLayout.LayoutParams(width,F,LEFT));
  slot.addView(remove,new FrameLayout.LayoutParams(width,F,RIGHT));
  slot.addView(card,new FrameLayout.LayoutParams(F,W));
  card.setBackground(round(panel|0xff000000,0));card.setTag(item);
  undo.setVisibility(View.INVISIBLE);remove.setVisibility(View.INVISIBLE);
  Runnable refresh=()->{if(global)homeTab(4);else{usedList=true;shopPage();}};
  click(undo,()->{
   if(revealed!=card||!item.has("usedAt"))return;
   hideAction();item.remove("usedAt");save();refresh.run();msg("Купон возвращён в активные");
  });
  click(remove,()->{
   if(revealed!=card||!item.has("usedAt"))return;
   hideAction();
   show(dialog().setTitle("Удалить купон?").setMessage(owner.optString("name")+"\n"+item.optString("name")+"\n\nЭто действие нельзя отменить.")
    .setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->{
     JSONArray items=owner.optJSONArray("items");
     for(int i=0;i<items.length();i++)if(items.opt(i)==item&&item.has("usedAt")){
      items.remove(i);save();refresh.run();break;
     }
    }));
  });
  card.setOnTouchListener(new View.OnTouchListener(){
   float x,y,base;boolean drag,vertical;
   void move(float dx){
    undo.setVisibility(dx>0?View.VISIBLE:View.INVISIBLE);
    remove.setVisibility(dx<0?View.VISIBLE:View.INVISIBLE);
    card.setTranslationX(dx);
   }
   public boolean onTouch(View v,MotionEvent event){
    float dx=event.getRawX()-x,dy=event.getRawY()-y;
    switch(event.getActionMasked()){
     case MotionEvent.ACTION_DOWN:
      if(revealed!=card)hideAction();
      x=event.getRawX();y=event.getRawY();base=card.getTranslationX();drag=false;vertical=false;return true;
     case MotionEvent.ACTION_MOVE:
      if(!drag&&!vertical){
       if(Math.abs(dy)>dp(8)&&Math.abs(dy)>Math.abs(dx))vertical=true;
       else if(Math.abs(dx)>dp(9)&&Math.abs(dx)>1.3f*Math.abs(dy)){
        drag=true;slot.getParent().requestDisallowInterceptTouchEvent(true);
       }
      }
      if(drag){
       float delta=base+dx;
       if(base*delta<0)delta=0;
       move(Math.max(-width,Math.min(width,delta)));
      }
      return true;
     case MotionEvent.ACTION_UP:
      if(drag){
       float offset=card.getTranslationX();
       float target=Math.abs(offset)>=width*.45f?Math.signum(offset)*width:0;
       move(target);revealed=target==0?null:card;
      }else if(!vertical){
       if(base!=0){move(0);revealed=null;}else v.performClick();
      }
      return true;
     case MotionEvent.ACTION_CANCEL:move(base);return true;
     default:return true;
    }
   }
  });
 }
 void couponRow(JSONObject owner,JSONObject c,boolean global){
  LinearLayout panelView=group(body);pad(panelView,15,12);
  if(global)add(panelView,text(owner.optString("name"),14,accent,true),F,W);
  LinearLayout r=add(panelView,box(true),F,W);
  flex(r,text(c.optString("name"),17,ink,true));add(r,text(" ›",23,muted,false),W,W);
  String value=c.optString("data");
  String line=c.has("usedAt")?"✓  Использован "+when(c):value.isEmpty()?"Фото купона":"Код  •••• "+value.substring(Math.max(0,value.length()-4));
  add(panelView,text(line,14,c.has("usedAt")?accent:muted,false),F,W);
  click(panelView,()->{shop=owner;usedList=c.has("usedAt");couponDetail(c);});if(c.has("usedAt"))usedActions(panelView,owner,c,global);gap(body,11);
 }
 ArrayList<JSONObject> orderedCoupons(boolean used){
  ArrayList<JSONObject> list=new ArrayList<>();
  for(int i=coupons().length()-1;i>=0;i--){JSONObject c=coupons().optJSONObject(i);if(c.has("usedAt")==used)list.add(c);}
  if(used)list.sort((a,b)->Long.compare(b.optLong("usedAt"),a.optLong("usedAt")));
  return list;
 }
 void shopPage(){
  editing=false;immersive=false;page("shop",shop.optString("name"),"+",()->newCoupon(null));
  int active=activeCount(shop);
  LinearLayout tabs=add(body,box(true),F,W);
  for(int i=0;i<2;i++){
   boolean used=i==1;TextView v=flex(tabs,text(used?"Использованные · "+(coupons().length()-active):"Активные · "+active,13,used==usedList?(dark?Color.BLACK:Color.WHITE):ink,true));
   v.setGravity(CENTER);pad(v,2,14);v.setBackground(round(used==usedList?accent:panel,14));
   click(v,()->{usedList=used;shopPage();});if(!used)gap(tabs,5);
  }
  gap(body,16);
  if(!usedList){add(body,button("Добавить купон",()->newCoupon(null)),F,W);gap(body,16);}
  ArrayList<JSONObject> list=orderedCoupons(usedList);
  if(usedList&&!list.isEmpty())note(body,"Смахните вправо, чтобы показать «Вернуть», влево — «Удалить».");
  if(list.isEmpty())note(body,usedList?"Использованных купонов пока нет.":"Добавьте штрихкод или фотографию купона.");
  for(JSONObject c:list)couponRow(shop,c,false);
 }
 void newCoupon(JSONObject item){
  draft=item==null?new JSONObject():copyFields(item);
  if(item==null){put(draft,"format","CODE_128");put(draft,"id",UUID.randomUUID().toString());}
  initial=item==null?copyFields(draft):item;editor();
 }
 void couponEditor(){
  editing=true;immersive=false;page("edit","Купон",null,null);
  note(body,shop.optString("name"));
  add(body,button("Сканировать код",()->camera(0)),F,W);
  LinearLayout r=add(body,box(true),F,W);
  flex(r,link("Снять купон",()->camera(5)));gap(r,6);
  flex(r,link("Из галереи",()->pick(5)));
  bind("name","Подпись к купону");
  note(body,"Поместите в кадр код и две строки под ним. Проверьте подпись перед сохранением.");
  bind("data","Номер или текст кода");gap(body,10);
  row(group(body),"▥","Формат",draft.optString("format"),()->choose("Формат кода",Core.types,i->{put(draft,"format",Core.types[i]);editor();}));
  if(!draft.optString("data").isEmpty()){Bitmap b=barcode(draft);if(b!=null){gap(body,10);add(body,code(draft,false,b),F,W);}}
  if(draft.has("front")){
   gap(body,10);ImageView im=add(body,image(picture(draft.optString("front"))),F,dp(195));
   click(im,()->zoomCoupon(draft));
   add(body,link("Убрать фото",()->{draft.remove("front");editor();}),F,W);
  }
 }
 void saveCoupon(){
  String value=draft.optString("data"),name=draft.optString("name").trim();
  if(value.isEmpty()&&!draft.has("front")){msg("Нужен код или фото купона");return;}
  if(barcode(draft)==null){msg("Проверьте код и формат или сохраните только фото");return;}
  String number=cardNumber(value);
  int pos=coupons().length();
  for(int i=0;i<coupons().length();i++){
   JSONObject c=coupons().optJSONObject(i);
   if(c.optString("id").equals(draft.optString("id")))pos=i;
   else if(!number.isEmpty()&&number.equals(cardNumber(c.optString("data")))){msg(c.has("usedAt")?"Этот код уже использован "+when(c):"Такой купон уже есть");return;}
  }
  if(name.isEmpty())name=value.isEmpty()?"Фото купона № "+(pos+1):"Купон "+prefix(value,6);
  if(!saveDraft(coupons(),pos,name))return;
  usedList=false;shopPage();
 }
 void zoomCoupon(JSONObject c){
  ImageView im=image(picture(c.optString("front")));im.setAdjustViewBounds(true);
  AlertDialog dlg=show(dialog().setView(im).setPositiveButton("Закрыть",null));click(im,dlg::dismiss);
 }
 void changeStatus(JSONObject c){
  if(c.has("usedAt"))c.remove("usedAt");
  else put(c,"usedAt",System.currentTimeMillis());
  usedList=c.has("usedAt");save();shopPage();
 }
 void couponDetail(JSONObject c){
  boolean used=c.has("usedAt");
  page("coupon",shop.optString("name"),null,null);
  title(body,c.optString("name"));
  if(used)note(body,"✓  Использован "+when(c));else brightness(true);
  if(!c.optString("data").isEmpty())add(body,code(c,true),F,W);
  if(c.has("front")){
   gap(body,12);ImageView im=add(body,image(picture(c.optString("front"))),F,W);im.setAdjustViewBounds(true);click(im,()->zoomCoupon(c));
  }
  gap(body,17);
  add(body,button(used?"Вернуть в активные":"Использован",()->changeStatus(c)),F,W);
  if(!used)add(body,link("Изменить купон",()->newCoupon(c)),F,W);
  else note(body,"Возврат в список меняет только отметку в приложении.");
 }
 Runnable analyzeCoupon(Bitmap b,com.google.zxing.Result found,boolean keep,JSONObject target){
  com.google.zxing.Result detected=found==null?Receipt.barcode(b):found;
  String caption="";
  try{caption=Receipt.label(this,b,detected);}catch(Exception|LinkageError ignored){}
  String label=caption;
  String encoded=keep?jpg(b):null;
  return ()->{
   if(draft!=target||target==null)return;
   if(keep)put(target,"front",encoded);
   if(detected!=null&&!Receipt.fiscal(detected.getText())){
    put(target,"format",detected.getBarcodeFormat().name());put(target,"data",detected.getText());
   }
   if(target.optString("name").trim().isEmpty()||target.optString("name").equals(target.optString("autoLabel"))){
    put(target,"name",label);put(target,"autoLabel",label);
   }
   editor();
   msg(label.isEmpty()?"Подпись не распознана. Её можно ввести вручную":"Проверьте подпись и код купона");
  };
 }
 void scanCoupon(com.google.zxing.Result result,byte[] y,int width,int height,int angle){
  if(!screen.equals("scan")||draft==null)return;
  stage.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
  put(draft,"format",result.getBarcodeFormat().name());put(draft,"data",result.getText());
  editor();
  JSONObject target=draft;
  if(target.optString("name").trim().isEmpty()||target.optString("name").equals(target.optString("autoLabel")))task(()->analyzeCoupon(Receipt.frame(y,width,height,angle),result,false,target),"Введите подпись вручную");
 }
 void edit(JSONObject c){
  fromDetails=c!=null&&screen.equals("detail");
  if(c==null){
   draft=new JSONObject();put(draft,"id",UUID.randomUUID().toString());put(draft,"color",colors[cards.length()%colors.length]);put(draft,"format","CODE_128");put(draft,"created",System.currentTimeMillis());
  }else{selected=c.optString("id");draft=copyFields(c);}
  initial=c==null?copyFields(draft):c;editor();
 }
 EditText bind(String k,String hint){
  EditText e=add(body,field(hint,draft.optString(k)),F,W);watch(e,s->put(draft,k,s));return e;
 }
 void editor(){
  if(tab==4){couponEditor();return;}
  editing=true;immersive=false;
  boolean exists=find(draft.optString("id"))!=null;
  page("edit",exists?"Изменить карту":"Новая карта",null,null);
  EditText store=bind("name","Название магазина");
  watch(store,s->{if(!exists&&!draft.optBoolean("customColor")){
    String[] shops={"magnum","small","helios","sulpak","мечта","europharma","sportmaster","meloman"};
    for(int i=0;i<shops.length;i++)if(s.trim().equalsIgnoreCase(shops[i])){put(draft,"color",colors[i]);break;}
  }});gap(body,12);
  add(body,button("Сканировать камерой",()->camera(0)),F,W);
  add(body,link("Распознать на фото или скриншоте",()->pick(0)),F,W);
  EditText data=bind("data","Номер или текст кода");data.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);data.setSingleLine(true);
  gap(body,10);
  LinearLayout g=group(body);
  row(g,"▥","Формат",draft.optString("format"),()->choose("Формат кода",Core.types,i->{put(draft,"format",Core.types[i]);editor();}));
  toggle(g,"☆","В избранное",draft.optBoolean("star"),v->put(draft,"star",v));
  toggle(g,"◇","Защита карты",draft.optBoolean("private"),v->{if(v&&str("pin").isEmpty()){put(draft,"private",false);editor();msg("Сначала задайте PIN-код в настройках");}else put(draft,"private",v);});
  title(body,"Цвет карты");
  for(int j=0;j<2;j++){LinearLayout pal=add(body,box(true),F,dp(49));for(int i=0;i<6;i++){
   int col=colors[j*6+i];TextView v=flex(pal,text(col==draft.optInt("color")?"✓":" ",19,Color.WHITE,true));v.setGravity(CENTER);pad(v,0,9);v.setBackground(round(col,13));click(v,()->{put(draft,"customColor",true);put(draft,"color",col);editor();});if(i<5)gap(pal,6);
  }}
  gap(body,10);g=group(body);
  for(int i=1;i<=3;i++){int j=i;String k=slots[i];String label=new String[]{"","Лицевая сторона","Обратная сторона","Логотип"}[j];
   String[] options=!draft.has(k)?new String[]{"Галерея","Камера"}:j==3?
    new String[]{"Галерея","Камера","Удалить"}:new String[]{"Галерея","Камера","Обрезать и выровнять","Удалить"};
   LinearLayout r=row(g,"▧",label,"",()->choose(label,options,p->{
    if(p==0)pick(j);
    else if(p==1)camera(j);
    else if(p==2&&j!=3){
     String saved=draft.optString(k);JSONObject target=draft;
     task(()->{Bitmap photo=picture(saved);if(photo==null)throw new IOException();
      return ()->{if(draft==target)openCrop(j,photo,true);};
     },"Не удалось открыть фото");
    }else{draft.remove(k);editor();}
   }));
   if(draft.has(k))add(r,image(picture(draft.optString(k),j==3?2:4)),dp(50),dp(40));
  }
  gap(body,12);bind("note","Заметка");gap(body,12);
  if(!draft.optString("data").isEmpty()||draft.has("front")){Bitmap b=barcode(draft);if(b!=null){add(body,code(draft,false,b),F,W);gap(body,10);}}

  if(exists)add(body,link("Удалить карту",()->confirm("Удалить карту из кошелька?",()->{for(int i=0;i<cards.length();i++)if(cards.optJSONObject(i).optString("id").equals(draft.optString("id"))){cards.remove(i);break;}draft=null;initial=null;save();homeTab(tab);})),F,W).setTextColor(0xffe55258);
 }
 static String prefix(String s,int count){return s.substring(0,s.offsetByCodePoints(0,Math.min(count,s.codePointCount(0,s.length()))));}
 void commit(){
  if(tab==4){saveCoupon();return;}
  String n=draft.optString("name").trim(),data=draft.optString("data");
  if(n.isEmpty()){
   String prefix=data.trim();
   n=prefix.isEmpty()?"Карта":prefix(prefix,6);
  }

  if(data.isEmpty()&&!draft.has("front")){msg("Введите номер, отсканируйте код или добавьте фото лицевой стороны");return;}
  if(barcode(draft)==null){msg("Проверьте номер и формат кода");return;}
  String key=cardNumber(data);
  int pos=cards.length();
  for(int i=0;i<cards.length();i++){JSONObject c=cards.optJSONObject(i);
   if(c.optString("id").equals(draft.optString("id")))pos=i;
   else if(!key.isEmpty()&&key.equals(cardNumber(c.optString("data")))){msg("Карта с таким кодом уже есть");return;}
  }
  if(!saveDraft(cards,pos,n))return;
  query="";index=0;homeTab(tab);
 }
 boolean saveDraft(JSONArray list,int pos,String name){
  JSONObject previous=list.optJSONObject(pos),record=copyFields(draft);
  put(record,"name",name);
  try{
   list.put(pos,record);
   if(!persist(db)){
    if(previous==null)list.remove(pos);else list.put(pos,previous);
    return false;
   }
  }catch(JSONException e){msg("Не удалось сохранить запись");return false;}
  draft=null;initial=null;return true;
 }
 String[] slots={"","front","back","logo","wallPhoto"};
 File temp;
 LiveScan live;
 protected void onPause(){if(live!=null)editor();super.onPause();}
 public void onRequestPermissionsResult(int req,String[] permissions,int[] results){
  super.onRequestPermissionsResult(req,permissions,results);
  if(req==BluetoothSync.REQUEST&&sync!=null){sync.permissionsResult();return;}
  if(req==43&&screen.equals("edit")&&draft!=null){
   if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)camera(photoSlot);
   else msg("Доступ к камере не предоставлен. Можно выбрать фото или ввести номер");
  }
 }
 void scanned(com.google.zxing.Result result){
  if(!screen.equals("scan")||draft==null)return;
  put(draft,"format",result.getBarcodeFormat().name());put(draft,"data",result.getText());
  stage.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
  editor();msg("Код распознан. Сверьте номер");
 }
 void startScan(){
  page("scan","Сканирование",null,null);
  root.removeViewAt(1);
  live=new LiveScan(this);root.addView(live,new LinearLayout.LayoutParams(F,0,1));
  TextView info=add(root,text(tab==4?"Покажите код и две строки под ним":"Наведите камеру на штрихкод или QR-код",16,ink,true),F,W);
  pad(info,14,18);info.setGravity(CENTER);info.setBackgroundColor(panel);
  add(root,link("Отмена",this::editor),F,W);
 }
 void camera(int slot){
  photoSlot=slot;
  if(checkSelfPermission(android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
   requestPermissions(new String[]{android.Manifest.permission.CAMERA},43);return;
  }
  if(slot==0){startScan();return;}
  try{
   temp=new File(getCacheDir(),UUID.randomUUID()+".jpg");
   Uri u=Uri.parse("content://kz.rs.cards.share/"+temp.getName());
   Intent i=new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
   i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT,u);i.setClipData(ClipData.newRawUri("photo",u));i.addFlags(3);
   startActivityForResult(i,41);
  }catch(Exception e){msg("Камера недоступна. Выберите фото из галереи");}
 }
 void pick(int slot){photoSlot=slot;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),42);}
 String jpg(Bitmap b){ByteArrayOutputStream o=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,88,o);return b64(o.toByteArray());}
 interface Job{Runnable run()throws Exception;}
 void task(Job job,String error){task(job,error,false);}
 void task(Job job,String error,boolean pinJob){
  if(busy&&!pinJob){msg("Дождитесь окончания обработки");return;}if(!pinJob)busy=true;
  ProgressDialog progress=new ProgressDialog(this);progress.setMessage("Обработка…");progress.setCancelable(false);progress.show();
  new Thread(()->{
   Runnable done;
   try{done=job.run();}catch(Exception|OutOfMemoryError ex){done=()->msg(error);}
   Runnable finish=done;
   runOnUiThread(()->{if(!pinJob)busy=false;if(isDestroyed())return;progress.dismiss();if(locked&&!pinJob)resumeAction=finish;else finish.run();});
  }).start();
 }
 void openCrop(int slot,Bitmap image,boolean existing){
  crop=new CardCrop(this,slot,image,existing);crop.show();
 }
 void loadPhoto(Uri uri,int slot,File raw){
  JSONObject target=draft;
  task(()->{
   try{
    ImageDecoder.Source src=raw==null?ImageDecoder.createSource(getContentResolver(),uri):ImageDecoder.createSource(raw);
    Bitmap b=ImageDecoder.decodeBitmap(src,(d,i,s)->{int w=i.getSize().getWidth(),h=i.getSize().getHeight();float f=Math.min(1f,(slot==3?400f:slot==4?1440f:2304f)/Math.max(w,h));d.setTargetSize(Math.max(1,(int)(w*f)),Math.max(1,(int)(h*f)));d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
    if(slot==1||slot==2){
     Bitmap photo=b;
     return ()->{if(draft==target)openCrop(slot,photo,false);};
    }
    if(slot==5)return analyzeCoupon(b,null,true,target);
    if(slot==0){
     com.google.zxing.Result result=null;
     for(int j=0;j<3&&result==null;j++){
      int w=b.getWidth(),h=b.getHeight();int[] px=new int[w*h];b.getPixels(px,0,w,0,0,w,h);
      try{result=Core.decode(px,w,h);}catch(Exception ex){if(j==0){Matrix m=new Matrix();m.postRotate(90);b=Bitmap.createBitmap(b,0,0,w,h,m,true);}else if(j==1)b=Bitmap.createScaledBitmap(b,Math.max(1,w/2),Math.max(1,h/2),true);}
     }
     if(result==null)throw new IOException();
     String fmt=result.getBarcodeFormat().name(),value=result.getText();
     return ()->{if(draft!=target)return;put(target,"format",fmt);put(target,"data",value);editor();msg("Код распознан. Сверьте номер");};
    }
    String encoded=jpg(b);
    return ()->{if(draft!=target)return;put(target,slots[slot],encoded);if(slot==4){put(target,"wall",5);wallpaper();}else editor();};
   }finally{if(raw!=null)raw.delete();}
  },slot==0?"Код не распознан. Снимите его крупнее или введите вручную":"Не удалось открыть фото");
 }
 protected void onActivityResult(int req,int res,Intent data){
  super.onActivityResult(req,res,data);
  if(req==BluetoothSync.ENABLE||req==BluetoothSync.VISIBLE){if(sync!=null)sync.result(req,res);return;}
  File raw=req==41?temp:null;
  if(req==41)temp=null;
  if(res!=RESULT_OK){if(raw!=null)raw.delete();if(req==51)pendingPass="";return;}
  Uri u=data==null?null:data.getData();
  if(req==41||req==42){
   if(draft!=null&&(raw!=null||u!=null))loadPhoto(u,photoSlot,raw);
   else{if(raw!=null)raw.delete();msg("Повторите выбор фотографии");}
   return;
  }
  if(req==51){
   String pass=pendingPass;pendingPass="";
   if(u!=null&&!pass.isEmpty())transfer(u,true,pass);
   else msg("Повторите создание копии");
  }
  if(req==52&&u!=null){
   Runnable prompt=()->restorePassword(u,false);
   if(locked)resumeAction=prompt;else auth(prompt);
  }
 }

 void pref(String k,boolean v){put(db,k,v);save();}
 void settings(){
  title(body,"Оформление");LinearLayout g=group(body);
  row(g,"☾","Тема",themes[db.optInt("theme",2)],()->choose("Тема",themes,i->{put(db,"theme",i);save();homeTab(3);}));
  LinearLayout wall=row(g,"▧","Фон приложения","",()->{draft=new JSONObject();for(String k:wallKeys)if(db.has(k))put(draft,k,db.opt(k));wallpaper();});
  wall.addView(backdrop(db),3,new LinearLayout.LayoutParams(dp(54),dp(32)));
  title(body,"Показ карты");g=group(body);
  toggle(g,"☼","Макс. яркость",db.optBoolean("bright",true),v->pref("bright",v));
  toggle(g,"▯","Не гасить экран",db.optBoolean("awake",true),v->pref("awake",v));
  title(body,"Безопасность");g=group(body);
  row(g,"◇","PIN-код",str("pin").isEmpty()?"Задать":"Изменить",()->{if(str("pin").isEmpty())setPin();else auth(()->choose("PIN-код",new String[]{"Изменить","Удалить защиту"},i->{if(i==0)setPin();else confirm("Снять защиту приложения и всех карт?",()->{db.remove("pin");db.remove("salt");db.remove("bio");db.remove("lock");db.remove("tries");db.remove("until");for(int k=0;k<cards.length();k++)cards.optJSONObject(k).remove("private");save();homeTab(3);});}));});
  if(!str("pin").isEmpty())toggle(g,"▣","Блокировать при выходе",flag("lock"),v->{homeTab(3);auth(()->{pref("lock",v);homeTab(3);});});
  toggle(g,"◎","Биометрия",flag("bio"),v->{
   homeTab(3);
   if(str("pin").isEmpty()){msg("Сначала задайте PIN-код");return;}
   if(v&&getSystemService(BiometricManager.class).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)!=0){msg("Настройте биометрию в телефоне");return;}
   auth(()->{pref("bio",v);homeTab(3);});
  });
  title(body,"Данные");g=group(body);
  row(g,"⇄","Синхронизация","Bluetooth",()->auth(()->{sync=new BluetoothSync(this);sync.setup();}));
  row(g,"↓","Создать копию","",()->backup(true));
  row(g,"↶","Восстановить","",()->backup(false));
  String version="";
  try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException ignored){}
  note(body,"RS Cards "+version+"  ·  Автор — Bingo R.S.  ·  MIT\nДанные хранятся на устройстве");
 }
 void lock(){
  locked=true;page("lock",null,null,null);body.setGravity(CENTER);add(body,text("RS Cards",26,ink,true),W,W);gap(body,20);
  add(body,button("Разблокировать",this::unlock),F,W);unlock();
 }
 void unlock(){auth(()->{
  locked=false;Runnable r=resumeAction;resumeAction=null;
  if(r==null){entry();return;}
  // Opening a tab clears the active crop and its pending preview.
  if(crop==null&&sync==null)homeTab(tab);
  r.run();
  if(screen.equals("lock")&&crop!=null)crop.show();
 });}
 void password(String label,boolean pin,Changed done){
  EditText e=field(pin?"PIN-код":"Пароль","");e.setInputType(pin?18:129);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  show(dialog().setTitle(label).setView(e).setPositiveButton("Далее",(d,i)->done.run(e.getText().toString())).setNegativeButton("Отмена",null));
 }
 void auth(Runnable r){
  if(str("pin").isEmpty()){r.run();return;}
  if(flag("bio")&&getSystemService(BiometricManager.class).canAuthenticate(15)==0){
   signal=new CancellationSignal();
   BiometricPrompt p=new BiometricPrompt.Builder(this).setTitle("RS Cards").setAllowedAuthenticators(15).setNegativeButton("PIN-код",getMainExecutor(),(d,i)->pinAuth(r)).build();
   p.authenticate(signal,getMainExecutor(),new BiometricPrompt.AuthenticationCallback(){
    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult a){if(!away)r.run();}
    public void onAuthenticationError(int code,CharSequence err){if(code!=5&&code!=10&&!away)pinAuth(r);}
   });
  }else pinAuth(r);
 }
 void pinAuth(Runnable r){
  if(db.optLong("until")>System.currentTimeMillis()){msg("Слишком много попыток. Подождите минуту");return;}
  password("Введите PIN-код",true,p->task(()->{
   boolean ok=MessageDigest.isEqual(bytes(str("pin")),Core.derive(p,bytes(str("salt"))));
   return ()->{if(ok){if(db.has("tries")||db.has("until")){db.remove("tries");db.remove("until");save();}if(!away)r.run();}else{int n=db.optInt("tries")+1;put(db,"tries",n%5);if(n>=5)put(db,"until",System.currentTimeMillis()+60000);save();msg("Неверный PIN-код");}};
  },"Ошибка проверки",true));
 }
 void setPin(){
  password("Новый PIN-код • 4–12 цифр",true,p->{if(!p.matches("[0-9]{4,12}")){msg("Введите от 4 до 12 цифр");return;}
   password("Повторите PIN-код",true,q->{if(!p.equals(q)){msg("Коды не совпадают");return;}
    task(()->{byte[] salt=Core.random(16),hash=Core.derive(q,salt);return ()->{put(db,"salt",b64(salt));put(db,"pin",b64(hash));pref("lock",true);homeTab(3);};},"Не удалось сохранить PIN-код");
   });
  });
 }
 void backup(boolean write){
  if(!write){
   startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),52);
   return;
  }
  auth(()->password("Пароль копии • от 4 символов",false,p->{
   if(p.codePointCount(0,p.length())<4||p.trim().isEmpty()){msg("Введите хотя бы 4 символа");return;}
   password("Повторите пароль",false,q->{
    if(!p.equals(q)){msg("Пароли не совпадают");return;}
    pendingPass=p;
    Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE);
    i.putExtra(Intent.EXTRA_TITLE,"RS-Cards-"+new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date())+".rsc");
    startActivityForResult(i,51);
   });
  }));
 }
 void restorePassword(Uri file,boolean retry){
  password(retry?"Проверьте пароль или файл копии":"Пароль резервной копии",false,p->{
   if(p.isEmpty()){restorePassword(file,true);return;}
   transfer(file,false,p);
  });
 }
 void transfer(Uri u,boolean write,String pass){
  task(()->{
   if(write){
    JSONObject copy=copyFields(db);for(String k:new String[]{"pin","salt","lock","bio","tries","until"})copy.remove(k);
    byte[] data=Core.backup(pass,copy.toString().getBytes(UTF_8),true);
    if(data.length>64*1024*1024)throw new IOException();try(OutputStream out=getContentResolver().openOutputStream(u,"wt")){out.write(data);}
    return ()->msg("Зашифрованная копия сохранена");
   }
   ByteArrayOutputStream o=new ByteArrayOutputStream();
   try(InputStream in=getContentResolver().openInputStream(u)){byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1){if(o.size()+n>64*1024*1024)throw new IOException();o.write(buf,0,n);}}
   byte[] plain;
   try{plain=Core.backup(pass,o.toByteArray(),false);}
   catch(BadPaddingException e){return ()->restorePassword(u,true);}
   JSONObject copy=new JSONObject(new String(plain,UTF_8));
   normalizeWall(copy);
   JSONArray items=copy.getJSONArray("cards");
   if(copy.has("shops"))for(int i=0;i<copy.getJSONArray("shops").length();i++){JSONObject shop=copy.getJSONArray("shops").getJSONObject(i);shop.getString("name");JSONArray coupons=shop.getJSONArray("items");for(int j=0;j<coupons.length();j++)coupons.getJSONObject(j).getString("name");}
   if(copy.optInt("theme",2)<0||copy.optInt("theme",2)>2)throw new IOException();
   for(int i=0;i<items.length();i++){JSONObject c=items.getJSONObject(i);UUID.fromString(c.getString("id"));if(c.getString("name").isEmpty())throw new IOException();}
   return ()->restoreOptions(copy);
  },write?"Не удалось записать копию":"Проверьте пароль и файл копии");
 }
 static String cardNumber(String data){
  // Keep leading zeros and exact text for non-numeric codes.
  String digits=data.replaceAll("[\\s\\p{Zs}‐‑–-]","");
  return digits.matches("[0-9]+")?digits:data;
 }
 static JSONArray additions(JSONArray current,JSONArray incoming){
  HashSet<String> ids=new HashSet<>(),numbers=new HashSet<>(),photos=new HashSet<>();
  JSONArray result=new JSONArray();
  for(JSONArray source:new JSONArray[]{current,incoming}){
   for(int i=0;i<source.length();i++){
    JSONObject c=source.optJSONObject(i);
    String id=c.optString("id"),num=cardNumber(c.optString("data")),photo=c.optString("front");
    if(source==incoming){
     if(ids.contains(id)||(!num.isEmpty()?numbers.contains(num):photos.contains(photo)))continue;
     result.put(c);
    }
    ids.add(id);
    if(!num.isEmpty())numbers.add(num);else if(!photo.isEmpty())photos.add(photo);
   }
  }
  return result;
 }
 void restoreOptions(JSONObject copy){
  homeTab(3);
  JSONArray items=copy.optJSONArray("cards"),fresh=additions(cards,items);
  int count=fresh.length();
  AlertDialog d=show(dialog().setTitle("Восстановление копии")
   .setMessage("Карт в копии — "+items.length()+"\nНовых — "+count+"\nСовпадений — "+(items.length()-count)+
    "\n\nПри добавлении сохранятся ваши карты, купоны и настройки. Карты с совпадающими номерами будут пропущены.")
   .setPositiveButton("Добавить карты",(dlg,i)->applyRestore(copy,fresh,false))
   .setNeutralButton("Заменить всё",(dlg,i)->confirm("Заменить все карты, купоны и оформление на этом телефоне данными из копии?",()->applyRestore(copy,items,true)))
   .setNegativeButton("Отмена",null));
  d.getButton(-1).setEnabled(count>0);
 }
 void applyRestore(JSONObject copy,JSONArray imported,boolean replace){
  if(str("pin").isEmpty())for(int i=0;i<imported.length();i++)if(imported.optJSONObject(i).optBoolean("private")){
   msg("Сначала задайте PIN-код для защищённых карт и повторите восстановление");return;
  }
  JSONObject next=copy;
  if(replace){
   for(String k:new String[]{"pin","salt","lock","bio","tries","until"}){next.remove(k);if(db.has(k))put(next,k,db.opt(k));}
  }else{
   next=copyFields(db);
   JSONArray merged=new JSONArray();
   for(JSONArray src:new JSONArray[]{cards,imported})for(int i=0;i<src.length();i++)merged.put(src.optJSONObject(i));
   put(next,"cards",merged);
  }
  if(!persist(next))return;
  db=next;cards=next.optJSONArray("cards");query="";index=0;homeTab(0);
  msg(replace?"Копия восстановлена":"Добавлено карт — "+imported.length());
 }
 String[] wallKeys={"wall","wallPhoto","shade","blur","scale","dx","dy","colA","colB"};
 static final int PATTERN=6,FIRST=9;
 static final int DEFAULT_WALL=PATTERN+FIRST+3*9+3; // Микс, четвёртый фон
 static final String[] GROUPS={"Контуры","Дуэт","Линии","Микс"};
 static final int COUNT=GROUPS.length*9;
 // Keep the 1.3.0 identifiers so existing choices and backups remain compatible.
 static void normalizeWall(JSONObject data){
  int type=data.optInt("wall",DEFAULT_WALL);
  if(type<0||type==5&&data.optString("wallPhoto").isEmpty()||
     type>=PATTERN&&(type<PATTERN+FIRST||type>=PATTERN+FIRST+COUNT))data.remove("wall");
  if(data.optInt("wall",DEFAULT_WALL)!=5){
   for(String k:new String[]{"wallPhoto","scale","dx","dy"})data.remove(k);
  }
  if(data.optInt("wall",DEFAULT_WALL)!=4){data.remove("colA");data.remove("colB");}
 }
 Bitmap cachedWall;
 int cachedIndex=-1;
 InputStream wallStream(int i)throws IOException{
  // The nine colourways in each middle group share the same PNG image data.

  if(i<FIRST||i>=FIRST+COUNT)throw new IOException("Unknown wallpaper");
  return new SequenceInputStream(getAssets().open("walls/"+i+".head"),getAssets().open("walls/group"+(i/9)+".bin"));

 }
 Bitmap pattern(int i){
  if(cachedIndex==i&&cachedWall!=null)return cachedWall;
  try(InputStream in=new BufferedInputStream(wallStream(i))){
   cachedWall=BitmapFactory.decodeStream(in);cachedIndex=i;return cachedWall;
  }catch(IOException e){return null;}
 }
 void patterns(){
  page("patterns","Коллекция фонов",null,null);
  String[] grounds={"Бордо","Чёрный","Графит"},tones={"шампань","золото","серебро"};
  for(int j=0;j<COUNT/3;j++){
   if(j%3==0)title(body,GROUPS[j/3]);else gap(body,9);
   LinearLayout strip=add(body,box(true),F,dp(126));
   for(int k=0;k<3;k++){
    int i=FIRST+j*3+k;
    if(k>0)gap(strip,9);
    FrameLayout tile=new FrameLayout(this);strip.addView(tile,new LinearLayout.LayoutParams(0,F,1));
    tile.setBackground(round(panel,14));tile.setClipToOutline(true);tile.setTag("pattern"+i);
    tile.setContentDescription(GROUPS[j/3]+", "+grounds[j%3]+", "+tones[k]);
    ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.CENTER_CROP);tile.addView(img);
    try(InputStream in=getAssets().open("thumbs/"+i+".jpg")){img.setImageBitmap(BitmapFactory.decodeStream(in));}catch(IOException ignored){}
    if(draft.optInt("wall",DEFAULT_WALL)==PATTERN+i){
     tile.setSelected(true);GradientDrawable edge=round(0,14);edge.setStroke(dp(3),accent);tile.setForeground(edge);
     TextView tick=text("✓",20,Color.WHITE,true);tick.setGravity(CENTER);tick.setBackground(round(0xe6111111,16));
     tile.addView(tick,new FrameLayout.LayoutParams(dp(32),dp(32),CENTER));
    }
    click(tile,()->{put(draft,"wall",PATTERN+i);wallpaper();});
   }
  }
 }
 View backdrop(JSONObject data){
  int type=data.optInt("wall",DEFAULT_WALL);Bitmap photo=type==5?picture(data.optString("wallPhoto")):type>=PATTERN?pattern(type-PATTERN):null;
  return new View(this){
   Paint p=new Paint(3);
   protected void onDraw(Canvas c){
    int w=getWidth(),h=getHeight();if(w==0||h==0)return;
    int a=data.optInt("colA",base),b=data.optInt("colB",0xff15304b);
    if(type==1){a=0xff20375d;b=0xff080e1a;}if(type==2){a=0xff065b46;b=0xff051617;}
    if(type==3){a=0xff242224;b=0xff09090b;}
    if(type==0)c.drawColor(base);
    else if(photo!=null){
     float s=Math.max(w/(float)photo.getWidth(),h/(float)photo.getHeight())*(type==5?1+data.optInt("scale")/60f:1);
     float x=(w-photo.getWidth()*s)*(type==5?data.optInt("dx",50)/100f:.5f),y=(h-photo.getHeight()*s)*(type==5?data.optInt("dy",50)/100f:.5f);
     c.drawBitmap(photo,null,new RectF(x,y,x+photo.getWidth()*s,y+photo.getHeight()*s),p);
    }else{
     p.setShader(new LinearGradient(0,0,w,h,a,b,Shader.TileMode.CLAMP));c.drawPaint(p);p.setShader(null);
     if(type==3){
      p.setStyle(Paint.Style.STROKE);
      for(int k=0;k<3;k++)for(int j=0;j<90;j++){
       float y=h*(.22f+.4f*k);Path path=new Path();path.moveTo(-w*.1f,y+h*.13f+j*w*.0014f);
       path.cubicTo(w*.44f,y+h*.1f-j*w*.001f,w*.69f,y-h*.2f+j*w*.003f,w*1.1f,y-h*.28f+j*w*.001f);
       p.setColor(Color.argb((int)(135*Math.exp(-j*.08)),250,202,130));p.setStrokeWidth(Math.max(1,w/560f));c.drawPath(path,p);
      }p.setStyle(Paint.Style.FILL);
     }
    }
    if(type!=0)c.drawColor(Color.argb(Math.round(2.55f*data.optInt("shade",dark?40:12)),dark?0:255,dark?0:255,dark?0:255));
   }
  };
 }
 FrameLayout preview;
 void displayWall(FrameLayout container,JSONObject d){
  View v=backdrop(d);container.addView(v,0,new FrameLayout.LayoutParams(F,F));
  applyBlur(v,d);
 }
 void applyBlur(View v,JSONObject data){
  if(Build.VERSION.SDK_INT<31)return;
  float r=dp(data.optInt("blur")*.28f);
  v.setRenderEffect(r>0?RenderEffect.createBlurEffect(r,r,Shader.TileMode.CLAMP):null);
 }

 void slider(String label,String k,int initial){
  LinearLayout a=add(body,box(true),F,W);flex(a,text(label,15,ink,true));TextView t=add(a,text(draft.optInt(k,initial)+" %",14,muted,false),W,W);
  SeekBar s=add(body,new SeekBar(this),F,dp(43));s.setProgressTintList(ColorStateList.valueOf(accent));s.setThumbTintList(ColorStateList.valueOf(accent));s.setProgress(draft.optInt(k,initial));
  s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int i,boolean user){put(draft,k,i);t.setText(i+" %");View v=preview.getChildAt(0);if(k.equals("blur"))applyBlur(v,draft);else v.invalidate();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
 }
 void wallpaper(){
  page("wall","Фон приложения",null,null);
  preview=add(body,new FrameLayout(this),F,dp(184));preview.setBackground(round(base,20));preview.setClipToOutline(true);displayWall(preview,draft);
  LinearLayout demo=box(false);demo.setGravity(CENTER);pad(demo,11,8);
  TextView brand=text("RS Cards",20,Color.WHITE,true);brand.setGravity(CENTER);add(demo,brand,F,dp(46));
  JSONObject sample=new JSONObject();put(sample,"format","CODE_128");put(sample,"data","1234567890");
  ImageView bars=add(demo,image(barcode(sample)),F,dp(39));bars.setBackground(round(Color.WHITE,7));pad(bars,6,4);
  demo.setBackground(round(0xffa50840,16));preview.addView(demo,new FrameLayout.LayoutParams(dp(186),dp(108),CENTER));
  gap(body,14);LinearLayout choices=add(body,box(true),F,dp(72));
  for(int j=0;j<4;j++){int n=j;JSONObject d=new JSONObject();put(d,"wall",n);FrameLayout f=new FrameLayout(this);choices.addView(f,new LinearLayout.LayoutParams(0,F,1));f.setBackground(round(panel,14));f.setClipToOutline(true);displayWall(f,d);
   if(draft.optInt("wall",DEFAULT_WALL)==n){GradientDrawable edge=round(0,14);edge.setStroke(dp(3),accent);f.setForeground(edge);TextView tick=text("✓",22,accent,true);tick.setGravity(CENTER);f.addView(tick);}
   click(f,()->{put(draft,"wall",n);wallpaper();});if(n<3)gap(choices,9);
  }
  gap(body,14);LinearLayout g=group(body);
  row(g,"✦","Коллекция фонов",String.valueOf(COUNT),this::patterns);
  row(g,"○","Сплошной цвет","",()->paintChoice(false));row(g,"◇","Градиент","",()->paintChoice(true));row(g,"▧","Фото из галереи","",()->pick(4));gap(body,16);
  slider(dark?"Затемнение":"Осветление","shade",dark?40:12);
  if(Build.VERSION.SDK_INT>=31)slider("Размытие","blur",0);
  if(draft.optInt("wall",DEFAULT_WALL)==5){slider("Масштаб","scale",0);slider("По горизонтали","dx",50);slider("По вертикали","dy",50);}
  add(body,button("Применить",()->{normalizeWall(draft);for(String k:wallKeys){db.remove(k);if(draft.has(k))put(db,k,draft.opt(k));}draft=null;initial=null;save();homeTab(3);}),F,W);
  add(body,link("Вернуть стандартный фон",()->{draft=new JSONObject();wallpaper();}),F,W);
 }
 void paintChoice(boolean gradient){
  LinearLayout l=box(false);pad(l,16,10);EditText a=add(l,field("#RRGGBB",String.format("#%06X",draft.optInt("colA",base)&0xffffff)),F,W);
  EditText b=field("#RRGGBB",String.format("#%06X",draft.optInt("colB",0xff234b69)&0xffffff));if(gradient){gap(l,8);add(l,b,F,W);}
  show(dialog().setTitle(gradient?"Цвета градиента":"Цвет фона").setView(l).setPositiveButton("Выбрать",(d,i)->{
   try{int x=Color.parseColor(a.getText().toString()),y=gradient?Color.parseColor(b.getText().toString()):x;put(draft,"colA",x);put(draft,"colB",y);put(draft,"wall",4);wallpaper();}catch(Exception e){msg("Введите цвет в формате #RRGGBB");}
  }).setNegativeButton("Отмена",null));
 }
 public void onBackPressed(){
  if(revealed!=null){hideAction();return;}
  if(locked){moveTaskToBack(true);return;}
  if(immersive){immersive=false;detail(find(selected));return;}
  if(screen.equals("crop")&&crop!=null){crop.back();return;}
  if(screen.equals("patterns")){wallpaper();return;}
  if(screen.equals("scan")){editor();return;}
  if(screen.equals("coupon")){shopPage();return;}
  if(screen.equals("shop")){homeTab(4);return;}
  if(screen.equals("edit")){if(changed())confirm("Отменить изменения?",this::leaveEditor);else leaveEditor();return;}
  if(!screen.equals("tab")){draft=null;homeTab(tab);return;}
  if(tab!=0){query="";homeTab(0);}else moveTaskToBack(true);
 }
}
