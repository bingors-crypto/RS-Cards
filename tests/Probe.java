// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import org.json.*;
public class Probe extends Instrumentation{
 Main a; File tmp; Throwable failure;
 public void onCreate(Bundle b){super.onCreate(b);start();}
 void log(String s){Bundle b=new Bundle();b.putString("stream",s+"\n");sendStatus(1,b);}
 void ok(boolean b){if(!b)throw new AssertionError();}
 void ui(Runnable r)throws Exception{
  failure=null;runOnMainSync(()->{try{r.run();}catch(Throwable e){failure=e;}});
  if(failure!=null)throw new Exception(failure);
  waitForIdleSync();Thread.sleep(150);
 }
 View find(View v,String label){
  if(v instanceof TextView){TextView t=(TextView)v;if(label.equals(t.getText().toString())||label.equals(t.getHint()))return v;}
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View n=find(g.getChildAt(i),label);if(n!=null)return n;}}
  return null;
 }
 void tap(String s){
  View v=find(a.root,s);if(v==null)throw new AssertionError(s);
  while(v!=null&&!v.isClickable())v=(View)v.getParent();ok(v.performClick());
 }
 void swipeItem(JSONObject item,int direction){
  View v=a.body.findViewWithTag(item);ok(v!=null);
  long t=SystemClock.uptimeMillis();float x=v.getWidth()/2f,y=v.getHeight()/2f;
  for(int action:new int[]{0,2,1}){
   MotionEvent e=MotionEvent.obtain(t,t+action*60,action,x+(action==0?0:direction*a.dp(86)),y,0);
   v.dispatchTouchEvent(e);e.recycle();
  }
 }
 void field(String h,String v){((EditText)find(a.root,h)).setText(v);}
 void enterPassword(String value){
  View dialog=a.modal.getWindow().getDecorView();
  ((EditText)find(dialog,"Пароль")).setText(value);
  a.modal.getButton(-1).performClick();
 }
 void done()throws Exception{for(int j=0;j<100;j++){Thread.sleep(100);waitForIdleSync();if(!a.busy)return;}throw new Exception("timeout");}
 void shot(String tag)throws Exception{
  ui(()->{int w=a.stage.getWidth(),h=a.stage.getHeight();ok(w>0&&h>0);
   Bitmap b=Bitmap.createBitmap(324,324*h/w,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.scale(324f/w,324f/w);a.stage.draw(c);
   ByteArrayOutputStream o=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,80,o);log("IMAGE"+tag+":"+a.b64(o.toByteArray())+"\n");});
 }
 void moveCorner(int point,float x,float y){
  CardCrop.Board board=a.crop.board;
  float sx=board.x(point),sy=board.y(point);
  long time=SystemClock.uptimeMillis();
  for(int action:new int[]{0,2,1}){
   MotionEvent event=MotionEvent.obtain(time,time+action*25,action,action==0?sx:board.rect.left+board.scale*x,action==0?sy:board.rect.top+board.scale*y,0);
   ok(board.onTouchEvent(event));event.recycle();
  }
 }
 void cropTest()throws Exception{
  float[] quad={200,165,1040,80,1150,770,75,710};
  ok(!CardCrop.valid(new float[]{0,0,100,100,0,100,100,0},100,100));
  Bitmap raw=Bitmap.createBitmap(1240,880,Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(raw);c.drawColor(0xff656875);
  Matrix tr=new Matrix();ok(tr.setPolyToPoly(CardCrop.bounds(960,605),0,quad,0,4));c.concat(tr);
  Paint paint=new Paint(3);paint.setColor(Color.WHITE);c.drawRect(0,0,960,605,paint);
  paint.setColor(0xff006A56);c.drawRect(0,0,960,164,paint);paint.setColor(Color.WHITE);paint.setTextSize(70);c.drawText("RS Cards",50,107,paint);
  Bitmap code=a.barcode(new JSONObject().put("format","CODE_128").put("data","123456789012"));
  c.drawBitmap(code,null,new Rect(60,210,900,500),paint);
  paint.setTextSize(40);paint.setColor(Color.BLACK);c.drawText("123456789012",335,552,paint);
  File f=new File(a.getCacheDir(),"crop-"+UUID.randomUUID()+".png");
  try{
   try(FileOutputStream file=new FileOutputStream(f)){raw.compress(Bitmap.CompressFormat.PNG,100,file);}
   ui(()->{a.homeTab(1);a.edit(null);a.photoSlot=1;a.onActivityResult(42,Activity.RESULT_OK,new Intent().setData(android.net.Uri.fromFile(f)));});done();
   ui(()->{ok(a.screen.equals("crop"));for(int i=0;i<8;i+=2)moveCorner(i,quad[i],quad[i+1]);tap("Пропорции карты");});
   shot("corners");
   ui(()->tap("Просмотр"));done();ok(a.crop.preview!=null&&!a.draft.has("front"));shot("rectified");
   CardCrop active=a.crop;float[] previous=active.corners.clone();
   byte[] salt=Core.random(16);String pin=a.b64(Core.derive("1357",salt));
   ui(()->{
    Main.put(a.db,"salt",a.b64(salt));Main.put(a.db,"pin",pin);
    a.resumeAction=active::show;a.lock();ok(a.locked);
   });
   ui(()->{((EditText)find(a.modal.getWindow().getDecorView(),"PIN-код")).setText("1357");a.modal.getButton(-1).performClick();});
   for(int i=0;i<80&&a.locked;i++){Thread.sleep(100);waitForIdleSync();}
   ui(()->{
    ok(!a.locked&&a.crop==active&&a.screen.equals("crop")&&a.crop.preview!=null&&Arrays.equals(previous,a.crop.corners));
    a.db.remove("pin");a.db.remove("salt");
   });
   log("PASS crop preview and corners survive PIN lock");
   ui(()->a.onBackPressed());ok(a.crop.preview==null&&a.crop.standard);
   ui(()->tap("Применить"));done();ok(a.screen.equals("edit")&&a.crop==null);
   String saved=a.draft.getString("front");Bitmap corrected=a.picture(saved);
   int w=corrected.getWidth(),h=corrected.getHeight();ok(Math.abs(w/(float)h-1.586f)<.01f);
   int[] px=new int[w*h];corrected.getPixels(px,0,w,0,0,w,h);
   ok(Core.decode(px,w,h).getText().equals("123456789012"));
   ui(()->tap("Лицевая сторона"));
   ui(()->{ListView menu=a.modal.getListView();menu.performItemClick(menu.getChildAt(2),2,2);});done();
   ui(()->tap("Обрезка"));ui(()->{moveCorner(0,100,120);ok(Math.abs(a.crop.corners[6]-100)<1&&Math.abs(a.crop.corners[3]-120)<1);a.crop.rotate();ok(a.crop.source.getWidth()==h);a.onBackPressed();});
   ok(saved.equals(a.draft.optString("front")));
   ui(()->{a.temp=f;a.photoSlot=2;a.onActivityResult(41,Activity.RESULT_OK,null);});done();ok(!f.exists());
   ui(()->{tap("Пропорции карты");ok(a.crop.standard);tap("Обрезка");ok(!a.crop.standard);});
   ui(()->{
    for(int j=0;j<4;j++)a.crop.rotate();
    ok(Arrays.equals(CardCrop.bounds(1240,880),a.crop.corners));
    moveCorner(0,120,100);moveCorner(4,720,510);tap("Применить");
   });done();
   Bitmap back=a.picture(a.draft.getString("back"));ok(back.getWidth()==600&&back.getHeight()==410&&saved.equals(a.draft.getString("front")));
   ui(()->{a.commit();ok(a.cards.optJSONObject(a.cards.length()-1).has("back"));});
   log("PASS gallery, camera result, perspective, decoded barcode, rotation, cancel, rectangular crop, both sides");
  }finally{f.delete();}
 }
 void failedWriteTest()throws Exception{
  AtomicFile original=a.disk;
  File obstacle=File.createTempFile("failed-write",".tmp",a.getCacheDir());
  try{
   ui(()->{
    a.disk=new AtomicFile(new File(obstacle,"wallet"));
    a.homeTab(1);int count=a.cards.length();
    a.edit(null);field("Номер или текст кода","973246810");a.commit();
    ok(a.cards.length()==count&&a.screen.equals("edit")&&a.draft.optString("data").equals("973246810"));
    a.leaveEditor();
    JSONObject existing=a.cards.optJSONObject(0);String name=existing.optString("name");
    a.edit(existing);field("Название магазина","Changed");a.commit();
    ok(a.cards.optJSONObject(0)==existing&&name.equals(existing.optString("name"))&&a.changed());
    a.leaveEditor();
    a.homeTab(4);a.addShop("Магнит");int n=a.coupons().length();
    a.newCoupon(null);field("Номер или текст кода","98761239");a.saveCoupon();
    ok(a.coupons().length()==n&&a.screen.equals("edit")&&a.draft!=null);
    a.leaveEditor();
   });
  }finally{a.disk=original;obstacle.delete();}
  log("PASS failed insert and edit preserve old cards, coupons and drafts");
 }
 public void onStart(){
  try{
   a=(Main)startActivitySync(new Intent(getTargetContext(),Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
   waitForIdleSync();ok(!a.locked);
   tmp=new File(a.getCacheDir(),"probe-"+UUID.randomUUID());
   ui(()->{a.disk=new AtomicFile(tmp);a.db=new JSONObject();a.cards=new JSONArray();Main.put(a.db,"cards",a.cards);a.homeTab(0);});
   shot("empty");
   ui(()->{ok(a.cachedIndex==39&&a.cachedWall!=null);a.homeTab(3);tap("Фон приложения");tap("Коллекция фонов");ok(a.root.findViewWithTag("pattern39").isSelected()&&a.root.findViewWithTag("pattern39").getContentDescription().toString().equals("Микс, Чёрный, шампань"));ok(a.root.findViewWithTag("pattern3")==null&&a.root.findViewWithTag("pattern45")==null);ok(find(a.root,"Созвездия")==null&&find(a.root,"Мягкие оттенки")==null);});
   shot("patterns");
   for(int i=9;i<45;i++){int n=i;ui(()->{ViewGroup tile=a.root.findViewWithTag("pattern"+n);ok(((ImageView)tile.getChildAt(0)).getDrawable()!=null);try(java.io.InputStream in=a.wallStream(n)){BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=4;Bitmap b=BitmapFactory.decodeStream(in,null,opts);ok(b!=null);b.recycle();}catch(Exception e){throw new AssertionError(e);}});}
   ui(()->{a.root.findViewWithTag("pattern12").performClick();ok(a.cachedIndex==12&&a.cachedWall!=null);tap("Применить");ok(a.db.optInt("wall")==18&&a.preview==null);tap("Фон приложения");tap("Коллекция фонов");ok(a.root.findViewWithTag("pattern12").isSelected());a.onBackPressed();ok(a.screen.equals("wall"));tap("Вернуть стандартный фон");tap("Применить");a.homeTab(0);ok(a.cachedIndex==39);});
   log("PASS 36 wallpapers, thumbnails, selection, back and reset");
   ok(a.getAssets().list("thumbs").length==36);
   for(int i=0;i<54;i++){
    JSONObject old=new JSONObject().put("wall",6+i).put("shade",55).put("wallPhoto","unused");
    Main.normalizeWall(old);
    ok(old.optInt("wall",Main.DEFAULT_WALL)==(i>=9&&i<45?6+i:45)&&old.optInt("shade")==55&&!old.has("wallPhoto"));
   }
   ok(Main.prefix("12345🐈7",6).equals("12345🐈"));
   log("PASS migration of 54 previous IDs and Unicode prefixes");
   ui(()->tap("Добавить карту"));shot("edit");
   ui(()->{ok(find(a.root,"Сохранить карту").getParent()==find(a.root,"Новая карта").getParent());a.onBackPressed();ok(a.screen.equals("tab"));a.edit(null);field("Номер или текст кода","001234789");tap("Сохранить карту");ok(a.cards.optJSONObject(0).optString("name").equals("001234"));});
   ui(()->{a.open(a.cards.optJSONObject(0));tap("✎");ok(a.screen.equals("detail"));ok(find(a.root,"✎").performLongClick());ok(a.screen.equals("edit"));a.onBackPressed();ok(a.screen.equals("detail"));});
   ui(()->{find(a.root,"✎").performLongClick();field("Название магазина","Other");a.onBackPressed();ok(a.modal.isShowing());a.modal.dismiss();field("Название магазина","001234");a.onBackPressed();ok(a.screen.equals("detail"));a.cards.remove(0);a.homeTab(0);a.edit(null);});
   log("PASS header save, automatic naming, guarded edit, unchanged and changed back");

   ui(()->{field("Название магазина","Magnum");field("Номер или текст кода","001234567890");tap("В избранное");tap("Сохранить карту");ok(a.cards.length()==1);});
   JSONObject first=a.cards.optJSONObject(0);ok(first.optBoolean("star"));shot("home");
   byte[] stored=a.disk.readFully();ok(!new String(stored,"UTF-8").contains("Magnum"));
   JSONObject read=new JSONObject(new String(Core.crypt(a.key,stored,false),"UTF-8"));
   ok(read.getJSONArray("cards").getJSONObject(0).getString("data").equals("001234567890"));
   log("PASS form, favorites, encrypted save/read with Android Keystore");
   ui(()->{a.edit(null);field("Название магазина","Small");field("Номер или текст кода","001234567890");a.commit();ok(a.cards.length()==1);});
   File input=new File(a.getCacheDir(),"scan-"+UUID.randomUUID());
   try(FileOutputStream out=new FileOutputStream(input)){a.barcode(first).compress(Bitmap.CompressFormat.PNG,100,out);}
   ui(()->{Main.put(a.draft,"data","");a.loadPhoto(null,0,input);});done();ok(a.draft.optString("data").equals("001234567890"));
   ui(()->{Main.put(a.draft,"data","RS-QR-TEST");Main.put(a.draft,"format","QR_CODE");a.commit();ok(a.cards.length()==2);tap("Карты");});
   shot("cards");
   ui(()->{field("Поиск карт","small");ok(a.list(0,false).size()==1);field("Поиск карт","");a.swap(first,a.cards.optJSONObject(1));ok(a.cards.optJSONObject(1)==first);ok(a.list(1,false).get(0)==first);tap("Избранное");ok(a.list(0,true).size()==1);});
   shot("fav");
   log("PASS duplicate prevention, image import, QR card, search, manual order, sorting, favorites");
   ui(()->{a.open(first);ok(a.getWindow().getAttributes().screenBrightness==1);ok((a.getWindow().getAttributes().flags&128)!=0);});shot("detail");
   ui(()->{tap("Во весь экран");ok(a.immersive);a.onBackPressed();ok(!a.immersive);a.onBackPressed();ok(a.getWindow().getAttributes().screenBrightness==-1);tap("Настройки");});
   shot("settings");
   ui(()->{tap("Макс. яркость");tap("Не гасить экран");a.open(first);ok(a.getWindow().getAttributes().screenBrightness==-1);ok((a.getWindow().getAttributes().flags&128)==0);ok(first.optJSONArray("history").length()==2);a.homeTab(3);tap("Фон приложения");});
   shot("wall");
   for(int i=0;i<=5;i++){int j=i;ui(()->{Main.put(a.draft,"wall",j);if(j==5)Main.put(a.draft,"wallPhoto",a.jpg(a.barcode(first)));Main.put(a.draft,"blur",15);a.wallpaper();});}
   ui(()->{tap("Применить");ok(a.db.optInt("wall")==5);Main.put(a.db,"theme",1);a.homeTab(0);ok(!a.dark);});shot("light");
   log("PASS fullscreen, history, brightness, keep awake, themes, wallpaper, blur");
   String[] data={"Карта № 123","001234567890","4006381333931","96385074","ABC123","12345678","036000291452","04252614","RS01234","RS01234","RS01234","ABC123","123456"};
   for(int i=0;i<data.length;i++){
    JSONObject ob=new JSONObject().put("format",Core.types[i]).put("data",data[i]);Bitmap b=a.barcode(ob);ok(b!=null);
    int w=b.getWidth()+80,h=b.getHeight()+80;int[] p=new int[w*h];Arrays.fill(p,-1);b.getPixels(p,40*w+40,w,0,0,w-80,h-80);
    String got=Core.decode(p,w,h).getText();ok(got.equals(data[i]));
   }
   log("PASS 13 barcode formats Android");
   byte[] backup=Core.backup("testpass123",a.db.toString().getBytes("UTF-8"),true);
   ok(new JSONObject(new String(Core.backup("testpass123",backup,false),"UTF-8")).getJSONArray("cards").length()==2);
   try{Core.backup("incorrect",backup,false);throw new AssertionError();}catch(java.security.GeneralSecurityException expected){}
   log("PASS backup encrypt, restore, wrong password");
   File shortFile=new File(a.getCacheDir(),"short-"+UUID.randomUUID()+".rsc");
   Intent resultFile=new Intent().setData(android.net.Uri.fromFile(shortFile));
   ActivityResult picked=new ActivityResult(Activity.RESULT_OK,resultFile);
   IntentFilter outputFile=new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
   outputFile.addDataType("application/octet-stream");outputFile.addCategory(Intent.CATEGORY_OPENABLE);
   ActivityMonitor create=addMonitor(outputFile,picked,true);
   try{
    ui(()->a.backup(true));ui(()->enterPassword("123"));ok(create.getHits()==0&&!a.modal.isShowing());
    ui(()->a.backup(true));ui(()->enterPassword("1234"));ui(()->enterPassword("1234"));done();
    ok(create.getHits()==1&&shortFile.length()>64&&a.pendingPass.isEmpty());
   }finally{removeMonitor(create);}
   IntentFilter openFile=new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
   openFile.addDataType("*/*");openFile.addCategory(Intent.CATEGORY_OPENABLE);
   ActivityMonitor openBackup=addMonitor(openFile,picked,true);
   try{
    ui(()->a.backup(false));ok(openBackup.getHits()==1&&a.modal.isShowing());
    ui(()->enterPassword("4321"));done();ok(a.modal.isShowing()&&a.cards.length()==2);
    ui(()->enterPassword("1234"));done();ok(openBackup.getHits()==1&&a.modal.isShowing());
    ui(()->{ok(!a.modal.getButton(-1).isEnabled());a.modal.getButton(-2).performClick();});
    ok(a.cards.length()==2);
   }finally{removeMonitor(openBackup);shortFile.delete();}
   log("PASS 3 rejected, 4 accepted, file first, password retry, cancel restore");
   JSONArray batch=new JSONArray();
   for(String n:new String[]{"0012 3456-7890","1234567890","1234-567890"}){
    batch.put(new JSONObject().put("name","Test import").put("format","CODE_128").put("id",UUID.randomUUID().toString()).put("data",n));
   }
   JSONObject sampleCopy=new JSONObject().put("cards",batch).put("theme",2);
   ok(Main.additions(a.cards,batch).length()==1);
   ok(!Main.cardNumber("AB-12").equals(Main.cardNumber("AB12")));
   ok(Main.additions(new JSONArray(),new JSONArray().put(new JSONObject().put("id","a").put("front","pic")).put(new JSONObject().put("id","b").put("front","pic"))).length()==1);
   String before=a.db.toString();
   ui(()->{a.restoreOptions(sampleCopy);a.modal.getButton(-1).performClick();});
   ok(a.cards.length()==3&&a.db.optInt("theme")==1&&Main.additions(a.cards,batch).length()==0);
   ok(new JSONObject(new String(Core.crypt(a.key,a.disk.readFully(),false),"UTF-8")).getJSONArray("cards").length()==3);
   ui(()->{a.cards.remove(2);ok(before.equals(a.db.toString()));a.save();});
   log("PASS merge by number, formatting, leading zeros, repeated import, photos, local settings");
   byte[] salt=Core.random(16);Main.put(a.db,"salt",a.b64(salt));Main.put(a.db,"pin",a.b64(Core.derive("1357",salt)));
   ui(()->{a.lock();ok(a.locked);});
   for(String pass:new String[]{"9999","1357"}){
    ui(()->{if(!a.modal.isShowing())a.unlock();((EditText)find(a.modal.getWindow().getDecorView(),"PIN-код")).setText(pass);a.modal.getButton(-1).performClick();});for(int i=0;i<80;i++){Thread.sleep(100);waitForIdleSync();if(!a.locked||pass.equals("9999")&&a.db.optInt("tries")==1)break;}ok(a.locked==pass.equals("9999"));if(a.locked)ok(a.db.optInt("tries")==1);
   }
   ok(!new JSONObject(new String(Core.crypt(a.key,a.disk.readFully(),false),"UTF-8")).has("tries"));
   log("PASS PIN incorrect, correct and persistent reset");
   ui(()->{a.edit(first);field("Название магазина","Test");a.commit();ok(a.cards.length()==2);a.edit(a.find(first.optString("id")));tap("Удалить карту");a.modal.getButton(-1).performClick();});waitForIdleSync();ok(a.cards.length()==1);
   log("PASS edit delete");
   File f=new File(a.getCacheDir(),"test-"+UUID.randomUUID()+".rsc");
   android.net.Uri uri=android.net.Uri.fromFile(f);
   try{
    ui(()->a.transfer(uri,true,"testpass123"));done();ok(f.length()>64);
    ui(()->{a.cards.remove(0);a.transfer(uri,false,"testpass123");});done();
    ui(()->{ok(a.modal.isShowing());a.modal.getButton(-3).performClick();});ok(a.cards.length()==0);
    ui(()->a.modal.getButton(-1).performClick());ok(a.cards.length()==1);log("PASS file export and replacement with confirmation");
   }finally{f.delete();}
   JSONObject scan=new JSONObject().put("format","CODE_128").put("data","009876543210");
   Bitmap bmp=a.barcode(scan);int ww=bmp.getWidth(),hh=bmp.getHeight();byte[] raw=new byte[ww*hh];
   for(int y=0;y<hh;y++)for(int x=0;x<ww;x++)raw[(ww-1-x)*hh+y]=(byte)bmp.getPixel(x,y);
   com.google.zxing.Result result=Core.frame(raw,hh,ww,90);ok("009876543210".equals(result.getText()));
   ui(()->{a.edit(null);a.page("scan","Сканирование",null,null);a.scanned(result);ok(a.screen.equals("edit")&&a.draft.optString("data").equals("009876543210"));});
   IntentFilter filter=new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType("image/*");
   ActivityMonitor gallery=addMonitor(filter,new ActivityResult(Activity.RESULT_CANCELED,null),true);
   ui(()->a.pick(0));ok(gallery.getHits()==1);removeMonitor(gallery);
   log("PASS synthetic camera frame, automatic return and gallery cancellation");
   ui(()->{a.homeTab(1);tap("☷");ok(!a.grid);a.open(a.cards.optJSONObject(0));});shot("qr");
   ui(()->{a.homeTab(0);tap("Купоны");tap("Добавить магазин");((EditText)find(a.modal.getWindow().getDecorView(),"Название магазина")).setText("Магнит");a.modal.getButton(-1).performClick();});
   ui(()->{tap("Добавить купон");ok(a.tab==4);});
   Bitmap receipt=Bitmap.createBitmap(1100,1150,Bitmap.Config.ARGB_8888);
   Canvas rc=new Canvas(receipt);rc.drawColor(Color.WHITE);
   Paint paint=new Paint(3);paint.setColor(Color.BLACK);paint.setTextSize(64);paint.setTypeface(Typeface.MONOSPACE);
   rc.drawText("МАГНИТ",90,100,paint);rc.drawText("СКИДКА 20% НА КОФЕ",90,220,paint);rc.drawText("ДО 31.12.2026",90,330,paint);
   rc.drawBitmap(bmp,70,410,null);
   rc.drawText("0098 7654 3210",240,835,paint);
   rc.drawText("КОФЕ В ПОДАРОК",140,945,paint);
   rc.drawText("СКИДКА 50%",140,1055,paint);
   ok(Receipt.caption("0098 7654 3210\nБонус\nЛишнее","009876543210").equals("Бонус"));
   ok(Receipt.caption("009876543211\nЛишнее","009876543210").equals("009876543211"));
   ok(Receipt.caption("009876543210","009876543210").isEmpty());
   Bitmap stacked=Bitmap.createBitmap(1100,1580,Bitmap.Config.ARGB_8888);
   Canvas multi=new Canvas(stacked);multi.drawColor(Color.WHITE);
   multi.drawBitmap(bmp,70,0,null);multi.drawText("ЧАЙ В ПОДАРОК",140,435,paint);
   multi.drawText("СКИДКА 90%",100,550,paint);
   Bitmap second=a.barcode(new JSONObject().put("format","CODE_128").put("data","456789012345"));
   multi.drawBitmap(second,70,700,null);multi.drawText("МОЛОКО",150,1140,paint);
   int[] pp=new int[1100*1580];stacked.getPixels(pp,0,1100,0,0,1100,1580);
   com.google.zxing.Result lower=Receipt.barcode(stacked);
   ok(lower.getText().equals("456789012345"));
   String lowerLabel=Receipt.label(a,stacked,lower);
   com.google.zxing.Result upper=Core.decode(java.util.Arrays.copyOf(pp,1100*600),1100,600);
   String upperLabel=Receipt.label(a,stacked,upper);
   log("Two barcodes: "+upperLabel+" / "+lowerLabel);
   ok(upperLabel.equals("ЧАЙ В ПОДАРОК")&&lowerLabel.equals("МОЛОКО"));
   File sample=new File(a.getCacheDir(),"coupon-"+UUID.randomUUID());
   try(FileOutputStream file=new FileOutputStream(sample)){receipt.compress(Bitmap.CompressFormat.PNG,100,file);}
   ui(()->a.loadPhoto(null,5,sample));done();
   String label=a.draft.optString("name");log("OCR "+label+" "+a.draft.optString("data"));
   ok(label.equals("КОФЕ В ПОДАРОК")&&a.draft.optString("data").equals("009876543210"));shot("couponedit");
   ui(()->{tap("Сохранить");ok(a.coupons().length()==1);tap("Добавить купон");field("Подпись к купону","Чай в подарок");field("Номер или текст кода","004512345678");tap("Сохранить");});
   JSONObject c1=a.coupons().optJSONObject(0),c2=a.coupons().optJSONObject(1);
   ui(()->{a.newCoupon(null);Main.put(a.draft,"front",a.jpg(receipt));a.saveCoupon();ok(a.coupons().length()==3);a.couponDetail(c1);tap("Использован");});
   ui(()->{ok(a.orderedCoupons(true).get(0)==c1);a.couponDetail(c2);tap("Использован");ok(a.orderedCoupons(true).get(0)==c2);ok(a.orderedCoupons(false).size()==1);ok(a.when(c2).length()>12);});shot("used");
   ui(()->{a.couponDetail(c1);tap("Вернуть в активные");ok(a.orderedCoupons(false).size()==2);a.changeStatus(c1);a.homeTab(4);a.addShop("Другой магазин");ok(a.coupons().length()==0);a.homeTab(4);});shot("shops");
   JSONObject state=new JSONObject(new String(Core.crypt(a.key,a.disk.readFully(),false),"UTF-8"));
   ok(state.getJSONArray("shops").getJSONObject(0).getJSONArray("items").getJSONObject(0).getLong("usedAt")==c1.getLong("usedAt"));
   byte[] cp=Core.backup("testpass123",state.toString().getBytes("UTF-8"),true);
   JSONObject restored=new JSONObject(new String(Core.backup("testpass123",cp,false),"UTF-8"));
   ui(()->{a.db=restored;a.cards=restored.optJSONArray("cards");a.homeTab(4);a.addShop("магнит");ok(a.shops().length()==2);ok(a.orderedCoupons(true).get(0).optString("name").equals(label));});
   log("PASS coupon photo, OCR, shops, timestamps, order, undo, encrypted reload and backup");
   JSONObject newest=a.orderedCoupons(true).get(0);
   ui(()->{a.usedList=true;a.shopPage();});
   ui(()->{swipeItem(newest,1);ok(newest.has("usedAt"));ok(a.revealed!=null);});
   shot("undo");
   ui(()->{swipeItem(newest,-1);ok(a.revealed==null);ok(newest.has("usedAt"));});
   ui(()->{swipeItem(newest,1);ok(a.revealed!=null);((ViewGroup)a.revealed.getParent()).getChildAt(0).performClick();ok(!newest.has("usedAt"));a.changeStatus(newest);a.homeTab(4);});
   ui(()->{swipeItem(newest,-1);ok(a.revealed!=null&&a.coupons().length()==3);});
   shot("delete");
   ui(()->{((ViewGroup)a.revealed.getParent()).getChildAt(1).performClick();ok(a.modal.isShowing());a.modal.getButton(-2).performClick();});
   ui(()->{ok(a.coupons().length()==3);swipeItem(newest,-1);((ViewGroup)a.revealed.getParent()).getChildAt(1).performClick();a.modal.getButton(-1).performClick();});
   ui(()->{ok(a.coupons().length()==2);ok(a.orderedCoupons(true).size()==1&&a.orderedCoupons(false).size()==1);});
   log("PASS swipe shows buttons only, close, return, delete cancel/confirm");
   ui(()->{a.db.remove("pin");a.homeTab(3);tap("Синхронизация");ok(a.screen.equals("sync"));
    BluetoothSync bt=a.sync;
    bt.result(BluetoothSync.VISIBLE,0);ok(bt.worker==null);
    if(bt.results!=null){
     bt.found("00:11:22:33:44:55","Test",()->{});
     int count=bt.results.getChildCount();
     bt.found("00:11:22:33:44:55","Test",()->{});
     ok(count>0&&bt.results.getChildCount()==count);
     bt.action(BluetoothSync.SEARCH);
     ok(bt.receiver!=null);log("Bluetooth discovery started; duplicate filtered");
    }
    a.onBackPressed();ok(bt.receiver==null);ok(a.sync==null&&a.screen.equals("tab"));});
   log("PASS Bluetooth setup and cancel");
   ExchangeTest.test(a);
   log("PASS one-way sender avoids writes, 120 cards, ambiguous match, invalid photo rollback");
   log("PASS paired streams: 30+25=35, repeat, images, coupon switch, PIN, conflicts, abort");
   cropTest();
   failedWriteTest();
   log("ALL PASS");
  }catch(Throwable e){log(android.util.Log.getStackTraceString(e));}
  finally{if(a!=null){runOnMainSync(()->{a.finish();});if(tmp!=null)tmp.delete();}finish(0,new Bundle());}
 }
}
