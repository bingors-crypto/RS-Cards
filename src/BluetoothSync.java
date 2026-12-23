// Copyright (c) Bingo R.S. | SPDX-License-Identifier: MIT
package kz.rs.cards;

import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import org.json.*;
import static kz.rs.cards.Main.*;

final class BluetoothSync implements Sync.Client {
 static final UUID SERVICE=UUID.fromString("93cb0233-5fc0-48f4-a694-139bb6fb07a6");
 static final int REQUEST=94;
 final Main a;
 final BluetoothAdapter adapter;
 final Handler handler=new Handler(Looper.getMainLooper());
 volatile BluetoothSocket socket;
 volatile BluetoothServerSocket server;
 volatile Thread worker;
 volatile boolean cancelled,saved;
 boolean coupons;
 String peer="";
 TextView statusMessage;
 BluetoothSync(Main owner){
  a=owner;
  BluetoothManager m=a.getSystemService(BluetoothManager.class);adapter=m==null?null:m.getAdapter();
 }
 boolean active(){return !cancelled&&a.sync==this&&!a.isDestroyed()&&!a.isFinishing();}
 void page(){
  statusMessage=null;
  a.page("sync","Синхронизация",null,null);
 }
 void button(String text,Runnable r){
  a.gap(a.body,10);a.add(a.body,a.button(text,r),F,W);
 }
 static final int ENABLE=95,VISIBLE=96,SEARCH=97;
 static final String CONNECT=android.Manifest.permission.BLUETOOTH_CONNECT,
  SCAN=android.Manifest.permission.BLUETOOTH_SCAN,ADVERTISE=android.Manifest.permission.BLUETOOTH_ADVERTISE;
 boolean verifying;
 int pending;
 Runnable deferred;
 String waiting;
 BroadcastReceiver receiver;
 LinearLayout results;
 TextView hint;
 final Set<String> seen=new HashSet<>();
 final Runnable timeout=this::stopSearch;
 boolean granted(String p){return a.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
 String required(int action){
  if(Build.VERSION.SDK_INT<31)return action==SEARCH?android.Manifest.permission.ACCESS_FINE_LOCATION:null;
  if(!granted(CONNECT))return CONNECT;
  return action==SEARCH?SCAN:action==VISIBLE?ADVERTISE:null;
 }
 void action(int id){
  if(!active()||worker!=null)return;
  stopSearch();
  String p=required(id);
  if(p!=null&&!granted(p)){
   pending=id;
   a.requestPermissions(p.equals(CONNECT)?new String[]{CONNECT,SCAN,ADVERTISE}:new String[]{p},REQUEST);
   return;
  }
  try{
   if(id==ENABLE)a.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),ENABLE);
   else if(id==VISIBLE)a.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
     .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120),VISIBLE);
   else if(id==SEARCH){if(results!=null)search();}
   else setup();
  }catch(RuntimeException ex){stopSearch();a.msg("Не удалось запустить Bluetooth. Проверьте разрешения.");}
 }
 void permissionsResult(){
  if(a.locked){deferred=this::permissionsResult;return;}
  int id=pending;pending=0;
  String p=required(id);
  setup();
  if(p!=null&&!granted(p)){a.msg("Доступ не предоставлен. Проверьте разрешения RS Cards.");return;}
  if(id!=0)action(id);
 }
 void result(int req,int res){
  if(a.locked){deferred=()->result(req,res);return;}
  setup();
  if(req==VISIBLE&&res>0&&results!=null)start(null);
  else if(req==VISIBLE)a.msg("Видимость отменена");
 }
 void resume(){
  if(!active())return;
  Runnable r=deferred;deferred=null;statusMessage=null;
  if(r!=null)r.run();
  else if(worker!=null)status(waiting);
  else setup();
 }
 void setup(){
  if(!active())return;
  stopSearch();results=null;page();
  a.title(a.body,"По Bluetooth");
  if(adapter==null){a.note(a.body,"На устройстве нет Bluetooth.");return;}
  if(Build.VERSION.SDK_INT>=31&&!granted(CONNECT)){
   a.note(a.body,"Разрешите доступ к устройствам поблизости, чтобы подключить второй телефон.");
   button("Разрешить доступ",()->action(0));return;
  }
  try{
   if(!adapter.isEnabled()){
    button("Включить Bluetooth",()->action(ENABLE));return;
   }
   a.note(a.body,"Откройте синхронизацию на обоих телефонах. Подтвердите запросы Android и сверьте коды RS Cards.");
   a.title(a.body,"1. На первом телефоне");
   button("Стать видимым",()->action(VISIBLE));
   a.title(a.body,"2. На втором телефоне");
   button("Найти телефон",()->action(SEARCH));
   hint=a.text(Build.VERSION.SDK_INT<31?"Для поиска Android 11 требует доступ к местоположению.":"Выберите первый телефон в результатах поиска.",14,a.ink,false);
   a.add(a.body,hint,F,W);
   results=a.group(a.body);seen.clear();
   a.title(a.body,"Уже сопряжены");
   a.add(a.body,a.link("Ждать подключения без видимости",()->start(null)),F,W);
   LinearLayout g=a.group(a.body);
   for(BluetoothDevice d:adapter.getBondedDevices()){
    if(d.getType()==BluetoothDevice.DEVICE_TYPE_LE)continue;
    String address=d.getAddress();
    a.row(g,"⇄",name(d),address.substring(address.length()-5),()->start(d));
   }
   a.toggle(a.group(a.body),"◇","Включить купоны",coupons,v->coupons=v);
   a.note(a.body,"Купоны передаются, если включены на обоих телефонах. Для защищённых карт нужен PIN на каждом устройстве. Удаления, настройки и история просмотров не переносятся.");
  }catch(SecurityException ex){a.note(a.body,"Проверьте разрешение на доступ к устройствам поблизости.");}
 }
 String name(BluetoothDevice d){String s=d.getName();return s==null?"Устройство Bluetooth":s;}
 void found(String address,String label,Runnable select){
  if(seen.add(address))a.row(results,"⇄",label,address.substring(address.length()-5),select);
 }
 void search(){
  results.removeAllViews();seen.clear();
  BroadcastReceiver listener=new BroadcastReceiver(){
   public void onReceive(Context c,Intent i){
    if(receiver!=this||!active())return;
    try{
     if(BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(i.getAction())){
      if(!adapter.isDiscovering())stopSearch();
      return;
     }
     if(!BluetoothDevice.ACTION_FOUND.equals(i.getAction()))return;
     Object extra=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE); if(!(extra instanceof BluetoothDevice))return; BluetoothDevice d=(BluetoothDevice)extra;
     if(d.getType()==BluetoothDevice.DEVICE_TYPE_LE)return;
     BluetoothClass type=d.getBluetoothClass();
     if(type!=null&&type.getMajorDeviceClass()!=BluetoothClass.Device.Major.PHONE&&
        type.getMajorDeviceClass()!=BluetoothClass.Device.Major.UNCATEGORIZED)return;
     found(d.getAddress(),name(d),()->start(d));
    }catch(SecurityException ex){stopSearch();}
   }
  };
  IntentFilter f=new IntentFilter(BluetoothDevice.ACTION_FOUND);
  f.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
  if(Build.VERSION.SDK_INT>=33)a.registerReceiver(listener,f,Context.RECEIVER_EXPORTED);
  else a.registerReceiver(listener,f);
  receiver=listener;
  hint.setText("Ищем телефоны рядом…");
  if(!adapter.startDiscovery()){
   stopSearch();hint.setText("Поиск не запустился. Проверьте Bluetooth и повторите поиск.");return;
  }
  handler.postDelayed(timeout,30000);
 }
 void stopSearch(){
  if(receiver==null)return;
  handler.removeCallbacks(timeout);
  a.unregisterReceiver(receiver);receiver=null;
  try{if(adapter.isDiscovering())adapter.cancelDiscovery();}catch(SecurityException ignored){}
  hint.setText(seen.isEmpty()?"Телефон не найден. Нажмите «Стать видимым» на первом телефоне и повторите поиск.":"Выберите первый телефон.");
 }
 void cancel(){
  stopSearch();cancelled=true;handler.removeCallbacksAndMessages(null);
  if(worker!=null)worker.interrupt();
  if(server!=null||socket!=null)new Thread(this::close,"RS close").start();
 }
 void close(){
  try{if(server!=null)server.close();}catch(IOException ignored){}
  try{if(socket!=null)socket.close();}catch(IOException ignored){}
 }
 void status(String message){
  if(statusMessage!=null){statusMessage.setText(message);return;}
  page();a.title(a.body,peer.isEmpty()?"Bluetooth":peer);
  statusMessage=a.add(a.body,a.text(message,15,a.ink,false),F,W);
  statusMessage.setBackground(a.round(a.panel,12));a.pad(statusMessage,14,14);
  a.add(a.body,a.link("Отменить обмен",a::onBackPressed),F,W);
 }
 public void progress(String s){handler.post(()->{if(active())status(s);});}
 void finish(String s){
  if(!active())return;
  a.sync=null;cancel();if(a.locked)a.resumeAction=null;else a.homeTab(3);a.msg(s);
 }
 void start(BluetoothDevice device){
  if(!active()||worker!=null)return;
  stopSearch();
  boolean host=device==null;
  waiting=host?"Ожидаем подключение. На втором телефоне нажмите «Найти телефон» или выберите этот телефон среди сопряжённых.":"Подключаемся… Подтвердите запрос на сопряжение на обоих телефонах, если он появится.";
  if(host)try{
   String local=adapter.getName();
   if(local!=null&&!local.isEmpty())waiting="Этот телефон — "+local+".\n"+waiting;
  }catch(SecurityException ignored){}
  status(waiting);
  a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  handler.postDelayed(()->finish(saved?"Данные сохранены здесь. Проверьте второй телефон.":"Время ожидания истекло. Повторите подключение."),600000);
  worker=new Thread(()->{
   String result="Синхронизация завершена";
   try{
    if(host){
     server=adapter.listenUsingRfcommWithServiceRecord("RS Cards",SERVICE);
     if(cancelled)return;
     socket=server.accept(120000);server.close();
    }else{
     socket=device.createRfcommSocketToServiceRecord(SERVICE);
     if(cancelled)return;
     if(Build.VERSION.SDK_INT<31||granted(SCAN))adapter.cancelDiscovery();
     socket.connect();
    }
    if(cancelled)return;
    BluetoothDevice remote=socket.getRemoteDevice();
    Sync.check(remote.getBondState()==BluetoothDevice.BOND_BONDED);
    peer=name(remote);
    new Sync(socket.getInputStream(),socket.getOutputStream(),host,this).run(a.db,coupons);
   }catch(Exception|OutOfMemoryError ex){
    result=saved?"Сохранено на этом телефоне. Проверьте второй и повторите обмен при необходимости.":"Обмен прерван. Проверьте Bluetooth, сопряжение и версию RS Cards на обоих телефонах.";
   }finally{close();}
   String message=result;
   handler.post(()->finish(message));
  },"RS Bluetooth");
  worker.start();
 }
 interface Step{void show(Runnable next);}
 void await(Step step)throws Exception{
  CountDownLatch gate=new CountDownLatch(1);
  Runnable show=()->{
   if(!active())return;
   verifying=true;
   step.show(()->{
    if(active()&&gate.getCount()>0){status("Ожидаем второй телефон…");gate.countDown();}
   });
  };
  handler.post(()->{if(a.locked||a.away)deferred=show;else show.run();});
  gate.await();Sync.check(!cancelled);
 }
 public void verify(String code,boolean include)throws Exception{
  await(next->{
   page();a.title(a.body,peer);
   a.note(a.body,"Сравните коды на двух экранах. Если они совпадают, подтвердите обмен на обоих телефонах.");
   TextView t=a.text(code.substring(0,3)+" "+code.substring(3),40,a.accent,true);
   t.setGravity(Gravity.CENTER);t.setBackground(a.round(a.panel,18));a.add(a.body,t,F,a.dp(94));
   a.note(a.body,(include?"Карты и купоны. ":"Только карты. ")+"После подтверждения телефоны обменяются названиями и признаками совпадения записей. Фотографии и полные коды передадутся после проверки списка.");
   button("Коды совпадают",next);a.add(a.body,a.link("Отменить",a::onBackPressed),F,W);
  });
 }
 public void review(Sync.Plan plan,boolean host)throws Exception{
  await(next->{
   page();a.title(a.body,"Проверка обмена");a.note(a.body,plan.summary(host));
   if(plan.changes.isEmpty())a.note(a.body,"Нет новых записей для обмена.");
   boolean first=true;
   for(Sync.Change c:plan.changes)if(c.conflict()){
    if(first){
     a.title(a.body,"Разные версии");first=false;
     a.note(a.body,host?"Выберите общую версию для обоих телефонов. Пропущенные записи останутся как есть.":"Первый телефон предложил следующие версии. Вы можете принять обмен или отменить его.");
    }
    LinearLayout group=a.group(a.body);
    String left="Первый · "+c.a.label(),right="Второй · "+c.b.label();
    a.note(group,left+"\n"+right+"\n"+c.differences());
    String[] choices={"Пропустить","Первый","Второй"};
    if(host){
     TextView pick=a.link("Пропустить  ▾",()->{});
     a.click(pick,()->a.choose("Оставить на обоих телефонах",new String[]{"Пропустить",left,right},i->{c.source=i;pick.setText(choices[i]+"  ▾");}));
     a.add(group,pick,F,W);
    }else a.note(group,c.source==0?"Пропущено":"Оставить версию · "+choices[c.source]);
    a.gap(a.body,8);
   }
   for(int source=1;source<=2;source++){
    boolean header=false;
    for(Sync.Change c:plan.changes)if(!c.conflict()&&c.source==source){
     if(!header){a.title(a.body,source==(host?1:2)?"Отправить":"Получить");header=true;}
     a.note(a.body,c.source().label());
    }
   }
   button(host?"Подтвердить выбор":"Синхронизировать",next);
   a.add(a.body,a.link("Отменить",a::onBackPressed),F,W);
  });
 }
 public boolean commit(JSONObject next)throws Exception{
  CountDownLatch done=new CountDownLatch(1);
  handler.post(()->{
   if(active()&&a.persist(next)){
    a.db=next;a.cards=next.optJSONArray("cards");a.index=0;a.query="";a.shop=null;saved=true;
   }
   done.countDown();
  });
  done.await();return saved;
 }
}
